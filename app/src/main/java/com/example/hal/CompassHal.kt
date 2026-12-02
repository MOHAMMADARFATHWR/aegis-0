package com.example.hal

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class CompassReading(
    val trueDeg: Double,
    val magDeg: Double,
    val cardinal: String,
    val accuracy: Int,
    val calibrationNeeded: Boolean,
    val declinationDeg: Float,
    val declinationUnknown: Boolean,
)

/**
 * Circular-mean low-pass filter on unit vector (sin, cos) to prevent 359° -> 0° wrap glitches (§7.2).
 */
class CircularAngleFilter(private val alpha: Double = 0.15) {
    private var initialized = false
    private var sinSum = 0.0
    private var cosSum = 0.0

    fun update(rawDegrees: Double): Double {
        val rad = Math.toRadians(rawDegrees)
        val s = sin(rad)
        val c = cos(rad)
        if (!initialized) {
            sinSum = s
            cosSum = c
            initialized = true
        } else {
            sinSum += alpha * (s - sinSum)
            cosSum += alpha * (c - cosSum)
        }
        val filteredRad = atan2(sinSum, cosSum)
        return (Math.toDegrees(filteredRad) + 360.0) % 360.0
    }

    fun reset() {
        initialized = false
        sinSum = 0.0
        cosSum = 0.0
    }
}

class CompassHal(
    private val context: Context,
    private val locationProvider: () -> Triple<Double, Double, Double>? = { null },
) {
    @Volatile
    private var lastValidLocation: Triple<Double, Double, Double>? = null

    fun observeHeading(): Flow<HalResult<CompassReading>> = callbackFlow {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (sensorManager == null || rotationSensor == null) {
            trySend(HalResult.Unavailable("TYPE_ROTATION_VECTOR sensor unavailable"))
            close()
            return@callbackFlow
        }

        val filter = CircularAngleFilter(alpha = 0.15)
        val rotationMatrix = FloatArray(9)
        val remappedMatrix = FloatArray(9)
        val orientationAngles = FloatArray(3)
        var currentAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_HIGH

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.sensor.type != Sensor.TYPE_ROTATION_VECTOR) return
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)

                val displayRotation = runCatching {
                    @Suppress("DEPRECATION")
                    (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
                        ?.defaultDisplay?.rotation ?: Surface.ROTATION_0
                }.getOrDefault(Surface.ROTATION_0)

                when (displayRotation) {
                    Surface.ROTATION_90 -> SensorManager.remapCoordinateSystem(
                        rotationMatrix,
                        SensorManager.AXIS_Y,
                        SensorManager.AXIS_MINUS_X,
                        remappedMatrix,
                    )
                    Surface.ROTATION_180 -> SensorManager.remapCoordinateSystem(
                        rotationMatrix,
                        SensorManager.AXIS_MINUS_X,
                        SensorManager.AXIS_MINUS_Y,
                        remappedMatrix,
                    )
                    Surface.ROTATION_270 -> SensorManager.remapCoordinateSystem(
                        rotationMatrix,
                        SensorManager.AXIS_MINUS_Y,
                        SensorManager.AXIS_X,
                        remappedMatrix,
                    )
                    else -> System.arraycopy(rotationMatrix, 0, remappedMatrix, 0, 9)
                }

                SensorManager.getOrientation(remappedMatrix, orientationAngles)
                val rawMagDeg = (Math.toDegrees(orientationAngles[0].toDouble()) + 360.0) % 360.0
                val smoothMagDeg = filter.update(rawMagDeg)

                val liveLoc = locationProvider()
                if (liveLoc != null) {
                    lastValidLocation = liveLoc
                }
                val locForDeclination = liveLoc ?: lastValidLocation
                val (declinationDeg, declinationUnknown) = if (locForDeclination != null) {
                    val geo = GeomagneticField(
                        locForDeclination.first.toFloat(),
                        locForDeclination.second.toFloat(),
                        locForDeclination.third.toFloat(),
                        System.currentTimeMillis(),
                    )
                    geo.declination to false
                } else {
                    0f to true
                }

                val trueDeg = (smoothMagDeg + declinationDeg + 360.0) % 360.0
                trySend(
                    HalResult.Ok(
                        CompassReading(
                            trueDeg = trueDeg,
                            magDeg = smoothMagDeg,
                            cardinal = GeoMath.cardinalDirection(trueDeg),
                            accuracy = currentAccuracy,
                            calibrationNeeded = currentAccuracy < SensorManager.SENSOR_STATUS_ACCURACY_HIGH,
                            declinationDeg = declinationDeg,
                            declinationUnknown = declinationUnknown,
                        ),
                    ),
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                currentAccuracy = accuracy
            }
        }

        sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        awaitClose { sensorManager.unregisterListener(listener) }
    }
}
