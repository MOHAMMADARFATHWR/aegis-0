package com.example.hal

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.abs

data class BaroReading(
    val pressureHpa: Float,
    val relativeAltitudeMeters: Float,
    val trend3hHpa: Float?,
    val stormDropWarning: Boolean,
)

/**
 * Pure-Kotlin barometric tendency analyzer with spike/elevator outlier rejection (§6.11).
 */
class BaroTrendAnalyzer(
    private val windowMs: Long = 3L * 60L * 60L * 1000L,
    private val maxPlausibleRateHpaPerMin: Float = 2.5f,
    private val stormDropThresholdHpa: Float = -3.0f,
) {
    private data class Sample(val timeMs: Long, val hpa: Float)

    private val samples = ArrayDeque<Sample>()
    private var smoothedHpa: Float? = null

    fun addSample(pressureHpa: Float, timestampMs: Long = System.currentTimeMillis()): BaroReading {
        val prev = samples.lastOrNull()
        val isOutlier = if (prev != null) {
            val dtMin = ((timestampMs - prev.timeMs).coerceAtLeast(1L)) / 60_000f
            val rate = abs(pressureHpa - prev.hpa) / dtMin.coerceAtLeast(0.05f)
            dtMin < 10f && rate > maxPlausibleRateHpaPerMin
        } else {
            false
        }

        if (!isOutlier) {
            val ema = smoothedHpa?.let { it + 0.25f * (pressureHpa - it) } ?: pressureHpa
            smoothedHpa = ema
            samples.addLast(Sample(timestampMs, ema))
            while (samples.isNotEmpty() && (timestampMs - samples.first().timeMs) > windowMs) {
                samples.removeFirst()
            }
        }

        val current = smoothedHpa ?: pressureHpa
        val oldest = samples.firstOrNull()
        val trend3h = if (oldest != null && (timestampMs - oldest.timeMs) >= 15L * 60L * 1000L) {
            current - oldest.hpa
        } else {
            null
        }
        val stormWarning = trend3h != null && trend3h <= stormDropThresholdHpa
        // Standard ICAO barometric altitude formula matching SensorManager.getAltitude(1013.25f, p)
        val relAlt = 44330.0f * (1.0f - Math.pow((current / 1013.25).coerceAtLeast(0.01), 0.190294957).toFloat())

        return BaroReading(
            pressureHpa = current,
            relativeAltitudeMeters = relAlt,
            trend3hHpa = trend3h,
            stormDropWarning = stormWarning,
        )
    }
}

class BaroHal(private val context: Context) {
    fun observeBarometer(): Flow<HalResult<BaroReading>> = callbackFlow {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val baro = sm?.getDefaultSensor(Sensor.TYPE_PRESSURE)
        if (sm == null || baro == null) {
            trySend(HalResult.Unavailable("TYPE_PRESSURE barometer absent on this device"))
            close()
            return@callbackFlow
        }

        val analyzer = BaroTrendAnalyzer()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.sensor.type != Sensor.TYPE_PRESSURE) return
                val hpa = event.values.firstOrNull() ?: return
                trySend(HalResult.Ok(analyzer.addSample(hpa)))
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        sm.registerListener(listener, baro, SensorManager.SENSOR_DELAY_NORMAL)
        awaitClose { sm.unregisterListener(listener) }
    }
}
