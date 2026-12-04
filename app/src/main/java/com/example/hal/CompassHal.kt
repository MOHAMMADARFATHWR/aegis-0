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
import kotlin.math.sqrt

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
 * Circular-mean low-pass filter on unit vector (sin, cos) to prevent 359° -> 0° wrap glitches.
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

/**
 * Pure-Kotlin tilt-compensated orientation math matching Android's
 * [SensorManager.getRotationMatrix] + [SensorManager.getOrientation], so unit tests can
 * verify dual accelerometer + magnetometer math directly on the JVM.
 */
object CompassOrientationMath {
    private const val FREE_FALL_G_SQ_THRESHOLD = 0.1f * 9.81f * 9.81f

    fun lowPassFilter(input: FloatArray, output: FloatArray, alpha: Float = 0.18f) {
        val count = minOf(input.size, output.size)
        for (i in 0 until count) {
            output[i] = output[i] + alpha * (input[i] - output[i])
        }
    }

    /**
     * Computes the 3x3 world-from-device rotation matrix from gravity (accelerometer) and
     * geomagnetic (magnetometer) vectors, returning null if near free-fall or degenerate.
     */
    fun computeRotationMatrix(gravity: FloatArray, geomagnetic: FloatArray): FloatArray? {
        if (gravity.size < 3 || geomagnetic.size < 3) return null
        val ax = gravity[0]
        val ay = gravity[1]
        val az = gravity[2]

        val normSqA = ax * ax + ay * ay + az * az
        if (normSqA < FREE_FALL_G_SQ_THRESHOLD) return null

        val ex = geomagnetic[0]
        val ey = geomagnetic[1]
        val ez = geomagnetic[2]

        // H = geomagnetic x gravity (points East)
        var hx = ey * az - ez * ay
        var hy = ez * ax - ex * az
        var hz = ex * ay - ey * ax
        val normH = sqrt(hx * hx + hy * hy + hz * hz)
        if (normH < 0.1f) return null

        val invH = 1.0f / normH
        hx *= invH
        hy *= invH
        hz *= invH

        val invA = 1.0f / sqrt(normSqA)
        val nax = ax * invA
        val nay = ay * invA
        val naz = az * invA

        // M = A x H (points North)
        val mx = nay * hz - naz * hy
        val my = naz * hx - nax * hz
        val mz = nax * hy - nay * hx

        return floatArrayOf(
            hx, hy, hz,
            mx, my, mz,
            nax, nay, naz,
        )
    }

    fun remapForDisplayRotation(matrix: FloatArray, displayRotation: Int): FloatArray {
        val out = FloatArray(9)
        when (displayRotation) {
            Surface.ROTATION_90 -> remap(matrix, SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X, out)
            Surface.ROTATION_180 -> remap(matrix, SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y, out)
            Surface.ROTATION_270 -> remap(matrix, SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X, out)
            else -> System.arraycopy(matrix, 0, out, 0, 9)
        }
        return out
    }

    private fun remap(inR: FloatArray, xAxis: Int, yAxis: Int, outR: FloatArray) {
        // Derive Z = X x Y in standard 3x3 axis remapping
        val rx = axisVector(xAxis)
        val ry = axisVector(yAxis)
        val rz = floatArrayOf(
            rx[1] * ry[2] - rx[2] * ry[1],
            rx[2] * ry[0] - rx[0] * ry[2],
            rx[0] * ry[1] - rx[1] * ry[0],
        )
        for (row in 0 until 3) {
            val offset = row * 3
            for (col in 0 until 3) {
                val basis = when (col) {
                    0 -> rx
                    1 -> ry
                    else -> rz
                }
                outR[offset + col] =
                    inR[offset] * basis[0] + inR[offset + 1] * basis[1] + inR[offset + 2] * basis[2]
            }
        }
    }

    private fun axisVector(axis: Int): FloatArray = when (axis) {
        SensorManager.AXIS_X -> floatArrayOf(1f, 0f, 0f)
        SensorManager.AXIS_Y -> floatArrayOf(0f, 1f, 0f)
        SensorManager.AXIS_Z -> floatArrayOf(0f, 0f, 1f)
        SensorManager.AXIS_MINUS_X -> floatArrayOf(-1f, 0f, 0f)
        SensorManager.AXIS_MINUS_Y -> floatArrayOf(0f, -1f, 0f)
        SensorManager.AXIS_MINUS_Z -> floatArrayOf(0f, 0f, -1f)
        else -> floatArrayOf(1f, 0f, 0f)
    }

    fun computeAzimuthDegrees(rotationMatrix: FloatArray): Double {
        val rawRad = atan2(rotationMatrix[1].toDouble(), rotationMatrix[4].toDouble())
        return (Math.toDegrees(rawRad) + 360.0) % 360.0
    }

    fun computeOrientationAzimuth(
        accel: FloatArray,
        mag: FloatArray,
        displayRotation: Int = Surface.ROTATION_0,
    ): Double? {
        val rawMatrix = computeRotationMatrix(accel, mag) ?: return null
        val remapped = remapForDisplayRotation(rawMatrix, displayRotation)
        return computeAzimuthDegrees(remapped)
    }
}

/**
 * Stateful accumulator for dual accelerometer + magnetometer fusion, kept independent of
 * [SensorEvent] so it can be exercised directly in JVM tests as well as by [CompassHal].
 */
class AccelMagOrientationTracker(
    private val filterAlpha: Float = 0.18f,
    circularAlpha: Double = 0.18,
    private val displayRotationProvider: () -> Int = { Surface.ROTATION_0 },
    private val declinationProvider: () -> Pair<Float, Boolean> = { 0f to true },
) {
    private val accelValues = FloatArray(3)
    private val magValues = FloatArray(3)
    private var hasAccel = false
    private var hasMag = false

    private var accelAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_HIGH
    private var magAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_HIGH
    private val circularFilter = CircularAngleFilter(alpha = circularAlpha)

    fun onAccuracyUpdate(sensorType: Int, accuracy: Int) {
        when (sensorType) {
            Sensor.TYPE_ACCELEROMETER -> accelAccuracy = accuracy
            Sensor.TYPE_MAGNETIC_FIELD -> magAccuracy = accuracy
            Sensor.TYPE_ROTATION_VECTOR -> {
                accelAccuracy = accuracy
                magAccuracy = accuracy
            }
        }
    }

    fun onAccelerometerSample(values: FloatArray): CompassReading? {
        if (values.size < 3) return null
        if (!hasAccel) {
            System.arraycopy(values, 0, accelValues, 0, 3)
            hasAccel = true
        } else {
            CompassOrientationMath.lowPassFilter(values, accelValues, filterAlpha)
        }
        return recomputeReading()
    }

    fun onMagnetometerSample(values: FloatArray): CompassReading? {
        if (values.size < 3) return null
        if (!hasMag) {
            System.arraycopy(values, 0, magValues, 0, 3)
            hasMag = true
        } else {
            CompassOrientationMath.lowPassFilter(values, magValues, filterAlpha)
        }
        return recomputeReading()
    }

    /**
     * Used on Android devices when both `Sensor.TYPE_ACCELEROMETER` and `Sensor.TYPE_MAGNETIC_FIELD`
     * have reported readings, delegating matrix computation to Android's native
     * [SensorManager.getRotationMatrix] and [SensorManager.getOrientation] while falling back
     * seamlessly to [CompassOrientationMath] when running in unmocked JVM tests.
     */
    fun onAndroidSensorSample(sensorType: Int, values: FloatArray): CompassReading? {
        when (sensorType) {
            Sensor.TYPE_ACCELEROMETER -> {
                if (values.size < 3) return null
                if (!hasAccel) {
                    System.arraycopy(values, 0, accelValues, 0, 3)
                    hasAccel = true
                } else {
                    CompassOrientationMath.lowPassFilter(values, accelValues, filterAlpha)
                }
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                if (values.size < 3) return null
                if (!hasMag) {
                    System.arraycopy(values, 0, magValues, 0, 3)
                    hasMag = true
                } else {
                    CompassOrientationMath.lowPassFilter(values, magValues, filterAlpha)
                }
            }
            else -> return null
        }

        if (!hasAccel || !hasMag) return null
        val azimuth = computeUsingAndroidSensorManager(accelValues, magValues, displayRotationProvider())
            ?: CompassOrientationMath.computeOrientationAzimuth(accelValues, magValues, displayRotationProvider())
            ?: return null
        return buildReading(azimuth)
    }

    fun onRotationVectorDegrees(rawMagDeg: Double): CompassReading {
        return buildReading(rawMagDeg)
    }

    private fun recomputeReading(): CompassReading? {
        if (!hasAccel || !hasMag) return null
        val rawAzimuth = CompassOrientationMath.computeOrientationAzimuth(
            accel = accelValues,
            mag = magValues,
            displayRotation = displayRotationProvider(),
        ) ?: return null
        return buildReading(rawAzimuth)
    }

    private fun buildReading(rawMagDeg: Double): CompassReading {
        val smoothMagDeg = circularFilter.update(rawMagDeg)
        val (declinationDeg, declinationUnknown) = declinationProvider()
        val trueDeg = (smoothMagDeg + declinationDeg + 360.0) % 360.0
        val effectiveAccuracy = minOf(accelAccuracy, magAccuracy)
        return CompassReading(
            trueDeg = trueDeg,
            magDeg = smoothMagDeg,
            cardinal = GeoMath.cardinalDirection(trueDeg),
            accuracy = effectiveAccuracy,
            calibrationNeeded = magAccuracy < SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM,
            declinationDeg = declinationDeg,
            declinationUnknown = declinationUnknown,
        )
    }

    private fun computeUsingAndroidSensorManager(
        gravity: FloatArray,
        geomagnetic: FloatArray,
        displayRotation: Int,
    ): Double? {
        return runCatching {
            val rotationMatrix = FloatArray(9)
            val remappedMatrix = FloatArray(9)
            val orientationAngles = FloatArray(3)
            if (!SensorManager.getRotationMatrix(rotationMatrix, null, gravity, geomagnetic)) {
                return null
            }
            remapMatrixWithSensorManager(rotationMatrix, remappedMatrix, displayRotation)
            SensorManager.getOrientation(remappedMatrix, orientationAngles)
            (Math.toDegrees(orientationAngles[0].toDouble()) + 360.0) % 360.0
        }.getOrNull()
    }
}

internal fun remapMatrixWithSensorManager(
    rotationMatrix: FloatArray,
    remappedMatrix: FloatArray,
    displayRotation: Int,
) {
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
}

class CompassHal(
    private val context: Context,
    private val locationProvider: () -> Triple<Double, Double, Double>? = { null },
) {
    @Volatile
    private var lastValidLocation: Triple<Double, Double, Double>? = null

    fun observeHeading(): Flow<HalResult<CompassReading>> = callbackFlow {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        if (sensorManager == null) {
            trySend(HalResult.Unavailable("SensorManager unavailable"))
            close()
            return@callbackFlow
        }

        val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        val useAccelMagFusion = accelerometer != null && magnetometer != null
        val rotationSensor = if (!useAccelMagFusion) {
            sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        } else {
            null
        }

        if (!useAccelMagFusion && rotationSensor == null) {
            trySend(HalResult.Unavailable("Magnetometer and accelerometer sensors unavailable"))
            close()
            return@callbackFlow
        }

        val tracker = AccelMagOrientationTracker(
            displayRotationProvider = { readDisplayRotation() },
            declinationProvider = { resolveDeclination() },
        )
        val rotMatrix = FloatArray(9)
        val remappedRotMatrix = FloatArray(9)
        val orientationAngles = FloatArray(3)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val reading = when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER,
                    Sensor.TYPE_MAGNETIC_FIELD,
                    -> tracker.onAndroidSensorSample(event.sensor.type, event.values)

                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                        remapMatrixWithSensorManager(rotMatrix, remappedRotMatrix, readDisplayRotation())
                        SensorManager.getOrientation(remappedRotMatrix, orientationAngles)
                        val rawMagDeg = (Math.toDegrees(orientationAngles[0].toDouble()) + 360.0) % 360.0
                        tracker.onRotationVectorDegrees(rawMagDeg)
                    }
                    else -> null
                }
                if (reading != null) {
                    trySend(HalResult.Ok(reading))
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                if (sensor != null) {
                    tracker.onAccuracyUpdate(sensor.type, accuracy)
                }
            }
        }

        if (useAccelMagFusion) {
            sensorManager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_UI)
            sensorManager.registerListener(listener, magnetometer, SensorManager.SENSOR_DELAY_UI)
        } else if (rotationSensor != null) {
            sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        }

        awaitClose { sensorManager.unregisterListener(listener) }
    }

    private fun readDisplayRotation(): Int {
        return runCatching {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
                ?.defaultDisplay?.rotation ?: Surface.ROTATION_0
        }.getOrDefault(Surface.ROTATION_0)
    }

    private fun resolveDeclination(): Pair<Float, Boolean> {
        val liveLoc = locationProvider()
        if (liveLoc != null) {
            lastValidLocation = liveLoc
        }
        val locForDeclination = liveLoc ?: lastValidLocation
        return if (locForDeclination != null) {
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
    }
}
