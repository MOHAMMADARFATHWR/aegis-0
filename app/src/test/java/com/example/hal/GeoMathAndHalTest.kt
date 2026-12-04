package com.example.hal

import android.app.Application
import com.example.agent.ToolExecutionOutcome
import com.example.data.ProvisioningRepository
import com.example.ui.state.PowerProfile
import com.example.ui.state.TelemetrySnapshot
import com.google.android.gms.location.Priority
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GeoMathAndHalTest {

    @Test
    fun `CircularAngleFilter averages across 359 to 1 degree boundary without 180 jump`() {
        val filter = CircularAngleFilter(alpha = 0.25)
        val first = filter.update(359.0)
        assertEquals(359.0, first, 0.01)

        var current = first
        repeat(8) { idx ->
            val raw = if (idx % 2 == 0) 1.0 else 359.0
            current = filter.update(raw)
        }
        // Circular mean around 359..1 must stay near 0/360, never near 180
        val distToNorth = GeoMath.circularAngleDeltaDegrees(current, 0.0)
        assertTrue("Expected heading near north (0°/360°), got $current", distToNorth < 2.0)
    }

    @Test
    fun `GeoMath WGS84 geodesic distance and bearing match reference vectors`() {
        // Known reference: Bengaluru (12.9716, 77.5946) -> Mysore (~12.2958, 76.6394)
        val (distM, bearingDeg) = GeoMath.geodesicDistanceAndBearing(
            12.9716,
            77.5946,
            12.2958,
            76.6394,
        )
        // WGS84 geodesic is ~127.8 km, bearing ~234.2° (SW)
        assertEquals(127_800.0, distM, 1_500.0)
        assertEquals(234.2, bearingDeg, 1.5)
        assertEquals("SW", GeoMath.cardinalDirection(bearingDeg))

        // Identical coordinates -> 0.0 distance
        val (zeroDist, _) = GeoMath.geodesicDistanceAndBearing(45.0, -122.0, 45.0, -122.0)
        assertEquals(0.0, zeroDist, 1e-6)
    }

    @Test
    fun `GeoMath UTM and MGRS round-trip accurately including Norway 32V exception`() {
        val testPoints = listOf(
            37.7749 to -122.4194, // San Francisco (Northern / Western)
            12.9716 to 77.5946,   // Bengaluru (Northern / Eastern)
            -33.8688 to 151.2093, // Sydney (Southern / Eastern)
            60.3913 to 5.3221,    // Bergen, Norway -> 32V exception!
        )

        // Check Norway 32V zone exception explicitly
        assertEquals(32, GeoMath.utmZoneFor(60.3913, 5.3221))

        for ((lat, lon) in testPoints) {
            val utm = GeoMath.toUtm(lat, lon)
            val (rtLat, rtLon) = GeoMath.utmToLatLon(utm)
            assertEquals("UTM lat round-trip for $lat,$lon", lat, rtLat, 0.0005)
            assertEquals("UTM lon round-trip for $lat,$lon", lon, rtLon, 0.0005)

            val mgrs = GeoMath.toMgrs(lat, lon, precision = 5)
            val (mLat, mLon) = GeoMath.mgrsToLatLon(mgrs)
            assertEquals("MGRS lat round-trip ($mgrs) for $lat,$lon", lat, mLat, 0.0005)
            assertEquals("MGRS lon round-trip ($mgrs) for $lat,$lon", lon, mLon, 0.0005)
        }
    }

    @Test
    fun `GeoMath coordinate formatting covers DD DMS UTM and MGRS`() {
        val dd = GeoMath.formatCoordinate(12.9716, 77.5946, CoordinateFormat.DD)
        val dms = GeoMath.formatCoordinate(12.9716, 77.5946, CoordinateFormat.DMS)
        val utm = GeoMath.formatCoordinate(12.9716, 77.5946, CoordinateFormat.UTM)
        val mgrs = GeoMath.formatCoordinate(12.9716, 77.5946, CoordinateFormat.MGRS)

        assertTrue(dd.contains("12.97160°N"))
        assertTrue(dms.contains("12°58'"))
        assertTrue(utm.startsWith("43P "))
        assertTrue(mgrs.startsWith("43P "))
    }

    @Test
    fun `BaroTrendAnalyzer detects 3h storm drop and rejects elevator spike`() {
        val analyzer = BaroTrendAnalyzer()
        val t0 = 1_700_000_000_000L

        val initial = analyzer.addSample(1014.0f, t0)
        assertNull(initial.trend3hHpa)
        assertFalse(initial.stormDropWarning)

        // Elevator spike: +4 hPa in 30 seconds -> rejected as outlier
        val spike = analyzer.addSample(1018.0f, t0 + 30_000L)
        assertTrue("Elevator spike should be rejected", abs(spike.pressureHpa - 1014.0f) < 0.1f)

        // Gradual atmospheric pressure drop over 2 hours down to 1009.5 hPa (-4.5 hPa drop)
        var latest = spike
        for (step in 1..8) {
            val ts = t0 + step * 15L * 60L * 1000L
            val hpa = 1014.0f - step * 0.6f
            latest = analyzer.addSample(hpa, ts)
        }
        assertNotNull(latest.trend3hHpa)
        assertTrue("Expected negative 3h trend <= -3.0 hPa, got ${latest.trend3hHpa}", latest.trend3hHpa!! <= -3.0f)
        assertTrue(latest.stormDropWarning)
    }

    @Test
    fun `Phase3HardwareBridge reports honest no_fix when GNSS missing and permission denied cleanly`() = runTest {
        val app = Application()
        val bridge = Phase3HardwareBridge(
            context = app,
            provisioningRepo = ProvisioningRepository(app),
            isRfSilentProvider = { false },
            telemetryProvider = { TelemetrySnapshot() },
            gnssReadingProvider = { null },
            compassReadingProvider = { null },
            trueNorthProvider = { true },
            offlineMapRepoProvider = { null },
        )

        val telOutcome = bridge.getDeviceTelemetry()
        assertTrue(telOutcome is ToolExecutionOutcome.Failure)
        assertEquals("permission_denied", (telOutcome as ToolExecutionOutcome.Failure).code)

        val mapOutcome = bridge.queryOfflineMap("water", 5000, 5, null, null)
        assertTrue(mapOutcome is ToolExecutionOutcome.Failure)
        assertEquals("no_fix", (mapOutcome as ToolExecutionOutcome.Failure).code)

        val wpOutcome = bridge.recordWaypoint("Camp", null)
        assertTrue(wpOutcome is ToolExecutionOutcome.Failure)
        assertEquals("no_fix", (wpOutcome as ToolExecutionOutcome.Failure).code)
    }

    @Test
    fun `GnssHal buildLocationRequestConfig tunes Priority and interval for PowerProfile`() {
        val normal = GnssHal.buildLocationRequestConfig(PowerProfile.NORMAL)
        assertEquals(Priority.PRIORITY_HIGH_ACCURACY, normal.priority)
        assertEquals(1_000L, normal.intervalMs)
        assertEquals(500L, normal.minUpdateIntervalMs)

        val conserve = GnssHal.buildLocationRequestConfig(PowerProfile.CONSERVE)
        assertEquals(Priority.PRIORITY_BALANCED_POWER_ACCURACY, conserve.priority)
        assertEquals(5_000L, conserve.intervalMs)

        val survival = GnssHal.buildLocationRequestConfig(PowerProfile.SURVIVAL)
        assertEquals(Priority.PRIORITY_LOW_POWER, survival.priority)
        assertEquals(30_000L, survival.intervalMs)
    }

    @Test
    fun `GnssHal observeFusedLocation emits PermissionDenied when location permission is ungranted`() = runTest {
        val gnssHal = GnssHal(Application())
        val first = gnssHal.observeFusedLocation(PowerProfile.NORMAL).first()
        assertTrue(first is HalResult.PermissionDenied)
    }
}
