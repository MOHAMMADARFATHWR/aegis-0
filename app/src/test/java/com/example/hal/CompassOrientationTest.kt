package com.example.hal

import android.hardware.SensorManager
import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class CompassOrientationTest {

    @Test
    fun `CompassOrientationMath computes accurate cardinal bearings from flat accel and mag vectors`() {
        val flatAccel = floatArrayOf(0f, 0f, 9.81f)

        // Device +Y points Magnetic North -> mag vector = (0, +25, -40) uT
        val north = CompassOrientationMath.computeOrientationAzimuth(
            accel = flatAccel,
            mag = floatArrayOf(0f, 25f, -40f),
        )!!
        assertTrue("Expected ~0° North, got $north", GeoMath.circularAngleDeltaDegrees(north, 0.0) < 1.0)

        // Device rotated 90° CW (+Y points East, +X points South) -> world North (+Y_world) lies along -X_device
        val east = CompassOrientationMath.computeOrientationAzimuth(
            accel = flatAccel,
            mag = floatArrayOf(-25f, 0f, -40f),
        )!!
        assertEquals(90.0, east, 1.0)

        // Device facing South (+Y points South -> mag points -Y)
        val south = CompassOrientationMath.computeOrientationAzimuth(
            accel = flatAccel,
            mag = floatArrayOf(0f, -25f, -40f),
        )!!
        assertEquals(180.0, south, 1.0)

        // Device facing West (+Y points West -> mag points +X)
        val west = CompassOrientationMath.computeOrientationAzimuth(
            accel = flatAccel,
            mag = floatArrayOf(25f, 0f, -40f),
        )!!
        assertEquals(270.0, west, 1.0)
    }

    @Test
    fun `CompassOrientationMath compensates for device pitch tilt when pointed North`() {
        // Pitch device upward by 35 degrees around X axis while facing true/magnetic North
        val pitchRad = Math.toRadians(35.0)
        val g = 9.81
        val accelTilted = floatArrayOf(
            0f,
            (g * sin(pitchRad)).toFloat(),
            (g * cos(pitchRad)).toFloat(),
        )
        // World mag vector = (0, H=25, V=-40) rotated by inverse pitch (-35 deg around X)
        val h = 25.0
        val v = -40.0
        val magTilted = floatArrayOf(
            0f,
            (h * cos(pitchRad) + v * sin(pitchRad)).toFloat(),
            (-h * sin(pitchRad) + v * cos(pitchRad)).toFloat(),
        )

        val azimuth = CompassOrientationMath.computeOrientationAzimuth(accelTilted, magTilted)!!
        assertTrue("Tilted North azimuth expected near 0°, got $azimuth", GeoMath.circularAngleDeltaDegrees(azimuth, 0.0) < 1.5)
    }

    @Test
    fun `CompassOrientationMath remaps landscape rotation properly`() {
        val flatAccel = floatArrayOf(0f, 0f, 9.81f)
        val northMag = floatArrayOf(0f, 25f, -40f)

        val rot90 = CompassOrientationMath.computeOrientationAzimuth(
            accel = flatAccel,
            mag = northMag,
            displayRotation = Surface.ROTATION_90,
        )!!
        assertEquals(270.0, rot90, 1.0)
    }

    @Test
    fun `AccelMagOrientationTracker requires both sensors, applies declination, and detects low mag accuracy`() {
        val tracker = AccelMagOrientationTracker(
            filterAlpha = 1.0f,
            circularAlpha = 1.0,
            displayRotationProvider = { Surface.ROTATION_0 },
            declinationProvider = { 13.0f to false },
        )

        // Accel alone is insufficient until magnetometer reports
        assertNull(tracker.onAccelerometerSample(floatArrayOf(0f, 0f, 9.81f)))

        // Magnetometer arrives -> device pointing East (90° mag) + 13° decl = 103° true (ESE)
        val eastReading = tracker.onMagnetometerSample(floatArrayOf(-25f, 0f, -40f))
        assertNotNull(eastReading)
        assertEquals(90.0, eastReading!!.magDeg, 1.0)
        assertEquals(103.0, eastReading.trueDeg, 1.0)
        assertEquals("ESE", eastReading.cardinal)
        assertFalse(eastReading.calibrationNeeded)
        assertFalse(eastReading.declinationUnknown)

        // Low magnetometer accuracy triggers calibration prompt even if accel is HIGH
        tracker.onAccuracyUpdate(android.hardware.Sensor.TYPE_MAGNETIC_FIELD, SensorManager.SENSOR_STATUS_ACCURACY_LOW)
        val uncalReading = tracker.onMagnetometerSample(floatArrayOf(-25f, 0f, -40f))!!
        assertTrue(uncalReading.calibrationNeeded)
        assertEquals(SensorManager.SENSOR_STATUS_ACCURACY_LOW, uncalReading.accuracy)
    }
}
