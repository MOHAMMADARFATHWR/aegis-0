package com.example.ui.components

import com.example.data.NearbyPoiResult
import com.example.data.RouteCoord
import com.example.data.db.TrackPointEntity
import com.example.data.db.WaypointEntity
import com.example.ui.screens.ActiveNavigationTarget
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineMapGeoJsonBuilderTest {

    @Test
    fun `buildUserGeoJson filters null and out-of-range coordinates`() {
        val empty = JSONObject(OfflineMapGeoJsonBuilder.buildUserGeoJson(null, null))
        assertEquals("FeatureCollection", empty.getString("type"))
        assertEquals(0, empty.getJSONArray("features").length())

        val invalid = JSONObject(OfflineMapGeoJsonBuilder.buildUserGeoJson(95.0, 77.59))
        assertEquals(0, invalid.getJSONArray("features").length())

        val valid = JSONObject(OfflineMapGeoJsonBuilder.buildUserGeoJson(12.9716, 77.5946))
        val features = valid.getJSONArray("features")
        assertEquals(1, features.length())
        val coords = features.getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates")
        assertEquals(77.5946, coords.getDouble(0), 1e-6)
        assertEquals(12.9716, coords.getDouble(1), 1e-6)
    }

    @Test
    fun `buildWaypointsPoisTrackAndTargetGeoJson produce valid GeoJSON overlays`() {
        val wps = listOf(
            WaypointEntity(id = 1L, name = "Spring", lat = 12.971, lon = 77.594),
            WaypointEntity(id = 2L, name = "Invalid", lat = -120.0, lon = 10.0),
        )
        val wpJson = JSONObject(OfflineMapGeoJsonBuilder.buildWaypointsGeoJson(wps))
        assertEquals(1, wpJson.getJSONArray("features").length())
        assertEquals(
            "Spring",
            wpJson.getJSONArray("features").getJSONObject(0).getJSONObject("properties").getString("name"),
        )

        val pois = listOf(
            NearbyPoiResult(10L, "City Hospital", "hospital", 420.0, 90.0, "E", 12.972, 77.599),
        )
        val poiJson = JSONObject(OfflineMapGeoJsonBuilder.buildPoisGeoJson(pois))
        assertEquals(1, poiJson.getJSONArray("features").length())

        val track = listOf(
            TrackPointEntity(id = 2L, trackId = "t", seq = 2, lat = 12.972, lon = 77.596, altM = 900.0, bearingDeg = 45.0),
            TrackPointEntity(id = 1L, trackId = "t", seq = 1, lat = 12.971, lon = 77.594, altM = 895.0, bearingDeg = 40.0),
        )
        val trackJson = JSONObject(OfflineMapGeoJsonBuilder.buildTrackGeoJson(track))
        val lineCoords = trackJson.getJSONArray("features").getJSONObject(0)
            .getJSONObject("geometry").getJSONArray("coordinates")
        assertEquals(2, lineCoords.length())
        // Sorted by seq ascending: seq 1 comes first
        assertEquals(77.594, lineCoords.getJSONArray(0).getDouble(0), 1e-6)

        val target = ActiveNavigationTarget("City Hospital", 12.972, 77.599)
        val targetLine = JSONObject(OfflineMapGeoJsonBuilder.buildTargetLineGeoJson(12.9716, 77.5946, target))
        assertEquals(1, targetLine.getJSONArray("features").length())
    }

    @Test
    fun `overlayColors switches to strictly red-spectrum palette in Night-Red mode`() {
        val dark = OfflineMapGeoJsonBuilder.overlayColors(nightRedMode = false)
        assertEquals("#10B981", dark.userFillHex)

        val nightRed = OfflineMapGeoJsonBuilder.overlayColors(nightRedMode = true)
        assertEquals("#EF9A9A", nightRed.userFillHex)
        assertTrue(nightRed.waypointFillHex.startsWith("#"))
        assertTrue(nightRed.trackLineHex != dark.trackLineHex)
    }

    @Test
    fun `OfflineMapCameraPolicy tracks new GPS coordinates in real time and respects manual pan pause`() {
        // Initial fix animates camera
        assertTrue(
            OfflineMapCameraPolicy.shouldAnimateCamera(
                followUserLocation = true,
                hasCenteredOnFix = false,
                recenterRequested = false,
                lastTrackedCoords = null,
                userLat = 12.9716,
                userLon = 77.5946,
            ),
        )

        // Identical coordinates do not spam animateCamera
        assertFalse(
            OfflineMapCameraPolicy.shouldAnimateCamera(
                followUserLocation = true,
                hasCenteredOnFix = true,
                recenterRequested = false,
                lastTrackedCoords = 12.9716 to 77.5946,
                userLat = 12.9716,
                userLon = 77.5946,
            ),
        )

        // Updated live GPS coordinate updates camera when followUserLocation is true
        assertTrue(
            OfflineMapCameraPolicy.shouldAnimateCamera(
                followUserLocation = true,
                hasCenteredOnFix = true,
                recenterRequested = false,
                lastTrackedCoords = 12.9716 to 77.5946,
                userLat = 12.9720,
                userLon = 77.5950,
            ),
        )

        // After manual pan (followUserLocation = false), new coords do not override user pan unless recentered
        assertFalse(
            OfflineMapCameraPolicy.shouldAnimateCamera(
                followUserLocation = false,
                hasCenteredOnFix = true,
                recenterRequested = false,
                lastTrackedCoords = 12.9716 to 77.5946,
                userLat = 12.9720,
                userLon = 77.5950,
            ),
        )
        assertTrue(
            OfflineMapCameraPolicy.shouldAnimateCamera(
                followUserLocation = false,
                hasCenteredOnFix = true,
                recenterRequested = true,
                lastTrackedCoords = 12.9720 to 77.5950,
                userLat = 12.9720,
                userLon = 77.5950,
            ),
        )

        // Zoom resolution preserves high zoom during continuous tracking and boosts low zoom to default
        assertEquals(17.5, OfflineMapCameraPolicy.resolveTrackingZoom(17.5, isRecenterOrInitial = false), 1e-6)
        assertEquals(15.0, OfflineMapCameraPolicy.resolveTrackingZoom(8.0, isRecenterOrInitial = false), 1e-6)
        assertEquals(15.0, OfflineMapCameraPolicy.resolveTrackingZoom(11.0, isRecenterOrInitial = true), 1e-6)
    }

    @Test
    fun `buildUserHeadingConeGeoJson and buildUserHeadingRayGeoJson project orientation from user fix`() {
        val missing = JSONObject(OfflineMapGeoJsonBuilder.buildUserHeadingConeGeoJson(null, null, 90.0))
        assertEquals(0, missing.getJSONArray("features").length())

        val noHeading = JSONObject(OfflineMapGeoJsonBuilder.buildUserHeadingRayGeoJson(12.9716, 77.5946, null))
        assertEquals(0, noHeading.getJSONArray("features").length())

        val coneJson = JSONObject(OfflineMapGeoJsonBuilder.buildUserHeadingConeGeoJson(12.9716, 77.5946, 0.0))
        val coneFeatures = coneJson.getJSONArray("features")
        assertEquals(1, coneFeatures.length())
        assertEquals("Polygon", coneFeatures.getJSONObject(0).getJSONObject("geometry").getString("type"))

        val eastRay = JSONObject(OfflineMapGeoJsonBuilder.buildUserHeadingRayGeoJson(12.9716, 77.5946, 90.0))
        val rayCoords = eastRay.getJSONArray("features").getJSONObject(0)
            .getJSONObject("geometry").getJSONArray("coordinates")
        assertEquals(2, rayCoords.length())
        // Pointing East (90°): tip longitude must be greater than start longitude
        assertTrue(rayCoords.getJSONArray(1).getDouble(0) > 77.5946)
    }

    @Test
    fun `OfflineMapCameraPolicy shouldRotateCameraBearing honors deadband and resets to North`() {
        // Small delta within deadband does not animate camera
        assertEquals(
            null,
            OfflineMapCameraPolicy.shouldRotateCameraBearing(
                rotateMapWithHeading = true,
                currentCameraBearing = 90.0,
                userHeadingDeg = 91.5,
            ),
        )
        // Larger heading change triggers rotation
        assertEquals(
            135.0,
            OfflineMapCameraPolicy.shouldRotateCameraBearing(
                rotateMapWithHeading = true,
                currentCameraBearing = 90.0,
                userHeadingDeg = 135.0,
            )!!,
            0.001,
        )
        // Switching back to North-Up resets non-zero bearing to 0.0
        assertEquals(
            0.0,
            OfflineMapCameraPolicy.shouldRotateCameraBearing(
                rotateMapWithHeading = false,
                currentCameraBearing = 135.0,
                userHeadingDeg = 135.0,
            )!!,
            0.001,
        )
    }

    @Test
    fun `buildWalkingRouteGeoJson and buildRouteEndpointsGeoJson produce valid features`() {
        val emptyRoute = JSONObject(OfflineMapGeoJsonBuilder.buildWalkingRouteGeoJson(emptyList()))
        assertEquals(0, emptyRoute.getJSONArray("features").length())

        val pts = listOf(
            RouteCoord(37.4200, -122.0860, "Start"),
            RouteCoord(37.4215, -122.0850, "Junction"),
            RouteCoord(37.4220, -122.0830, "End"),
        )
        val routeJson = JSONObject(OfflineMapGeoJsonBuilder.buildWalkingRouteGeoJson(pts))
        val routeFeatures = routeJson.getJSONArray("features")
        assertEquals(1, routeFeatures.length())
        assertEquals("LineString", routeFeatures.getJSONObject(0).getJSONObject("geometry").getString("type"))
        assertEquals(3, routeFeatures.getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates").length())

        val endpointsJson = JSONObject(
            OfflineMapGeoJsonBuilder.buildRouteEndpointsGeoJson(pts.first(), pts.last()),
        )
        val epFeatures = endpointsJson.getJSONArray("features")
        assertEquals(2, epFeatures.length())
        assertEquals("start", epFeatures.getJSONObject(0).getJSONObject("properties").getString("role"))
        assertEquals("end", epFeatures.getJSONObject(1).getJSONObject("properties").getString("role"))

        val dark = OfflineMapGeoJsonBuilder.overlayColors(nightRedMode = false)
        val nightRed = OfflineMapGeoJsonBuilder.overlayColors(nightRedMode = true)
        assertTrue(dark.routeLineHex != nightRed.routeLineHex)
    }
}
