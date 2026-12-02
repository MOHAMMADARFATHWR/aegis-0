package com.example.hal

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class DeadReckoningFix(
    val latitude: Double,
    val longitude: Double,
    val stepCountSinceFix: Int,
    val distanceDrMeters: Double,
    val estimatedErrorMeters: Double,
)

/**
 * Pure-Kotlin Dead Reckoning Stride Integrator (§6.7).
 * Estimates position displacement along fused compass heading when GNSS is lost,
 * explicitly reporting growing error (~7.5% of DR distance).
 */
class DeadReckoningIntegrator(
    private val strideMeters: Double = 0.72,
) {
    private var anchorLat: Double? = null
    private var anchorLon: Double? = null
    private var stepsSinceAnchor: Int = 0
    private var distDrMeters: Double = 0.0

    @Synchronized
    fun anchorOnGnssFix(lat: Double, lon: Double) {
        anchorLat = lat
        anchorLon = lon
        stepsSinceAnchor = 0
        distDrMeters = 0.0
    }

    @Synchronized
    fun advanceOneStep(headingDeg: Double, overrideStrideMeters: Double = strideMeters): DeadReckoningFix? {
        val lat0 = anchorLat ?: return null
        val lon0 = anchorLon ?: return null
        val stepM = overrideStrideMeters.coerceIn(0.4, 1.3)
        val (nextLat, nextLon) = projectPoint(lat0, lon0, headingDeg, stepM)
        anchorLat = nextLat
        anchorLon = nextLon
        stepsSinceAnchor++
        distDrMeters += stepM
        val errorM = (distDrMeters * 0.075).coerceAtLeast(3.0)
        return DeadReckoningFix(
            latitude = nextLat,
            longitude = nextLon,
            stepCountSinceFix = stepsSinceAnchor,
            distanceDrMeters = distDrMeters,
            estimatedErrorMeters = errorM,
        )
    }

    companion object {
        private const val EARTH_RADIUS_M = 6_371_000.0

        fun projectPoint(
            latDeg: Double,
            lonDeg: Double,
            bearingDeg: Double,
            distanceMeters: Double,
        ): Pair<Double, Double> {
            val angDist = distanceMeters / EARTH_RADIUS_M
            val bearingRad = Math.toRadians(bearingDeg)
            val lat1 = Math.toRadians(latDeg)
            val lon1 = Math.toRadians(lonDeg)

            val lat2 = asin(
                sin(lat1) * cos(angDist) + cos(lat1) * sin(angDist) * cos(bearingRad),
            )
            val lon2 = lon1 + atan2(
                sin(bearingRad) * sin(angDist) * cos(lat1),
                cos(angDist) - sin(lat1) * sin(lat2),
            )
            return Math.toDegrees(lat2) to Math.toDegrees(lon2)
        }
    }
}

class StepHal(private val context: Context) {
    fun observeSteps(): Flow<HalResult<Int>> = callbackFlow {
        val granted = runCatching {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACTIVITY_RECOGNITION,
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        if (!granted) {
            trySend(
                HalResult.PermissionDenied(
                    permission = Manifest.permission.ACTIVITY_RECOGNITION,
                    fix = "Grant Physical Activity permission to enable Dead Reckoning.",
                ),
            )
            close()
            return@callbackFlow
        }

        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val stepSensor = sm?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        if (sm == null || stepSensor == null) {
            trySend(HalResult.Unavailable("TYPE_STEP_DETECTOR sensor unavailable on device"))
            close()
            return@callbackFlow
        }

        var sessionSteps = 0
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.sensor.type == Sensor.TYPE_STEP_DETECTOR) {
                    sessionSteps += event.values.size.coerceAtLeast(1)
                    trySend(HalResult.Ok(sessionSteps))
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        sm.registerListener(listener, stepSensor, SensorManager.SENSOR_DELAY_NORMAL)
        awaitClose { sm.unregisterListener(listener) }
    }
}
