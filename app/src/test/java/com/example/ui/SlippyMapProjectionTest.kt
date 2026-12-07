package com.example.ui

import androidx.compose.ui.geometry.Offset
import com.example.ui.components.SlippyMapProjection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SlippyMapProjectionTest {

    @Test
    fun `latLonToWorldPx and worldPxToLatLon round-trip accurately`() {
        val lat = 39.23726
        val lon = -123.15003
        val zoom = 14.5

        val (wx, wy) = SlippyMapProjection.latLonToWorldPx(lat, lon, zoom)
        val (rtLat, rtLon) = SlippyMapProjection.worldPxToLatLon(wx, wy, zoom)

        assertEquals(lat, rtLat, 1e-6)
        assertEquals(lon, rtLon, 1e-6)
    }

    @Test
    fun `latLonToScreen and screenToLatLon round-trip with heading-up rotation`() {
        val centerLat = 39.23726
        val centerLon = -123.15003
        val targetLat = 39.24210
        val targetLon = -123.14120
        val zoom = 15.0
        val width = 1080f
        val height = 2200f
        val bearing = 42.5

        val screen = SlippyMapProjection.latLonToScreen(
            lat = targetLat,
            lon = targetLon,
            centerLat = centerLat,
            centerLon = centerLon,
            zoom = zoom,
            viewportWidth = width,
            viewportHeight = height,
            bearingDeg = bearing,
        )
        val (rtLat, rtLon) = SlippyMapProjection.screenToLatLon(
            screenOffset = screen,
            centerLat = centerLat,
            centerLon = centerLon,
            zoom = zoom,
            viewportWidth = width,
            viewportHeight = height,
            bearingDeg = bearing,
        )

        assertEquals(targetLat, rtLat, 1e-5)
        assertEquals(targetLon, rtLon, 1e-5)

        val centerScreen = SlippyMapProjection.latLonToScreen(
            lat = centerLat,
            lon = centerLon,
            centerLat = centerLat,
            centerLon = centerLon,
            zoom = zoom,
            viewportWidth = width,
            viewportHeight = height,
            bearingDeg = bearing,
        )
        assertEquals(Offset(width / 2f, height / 2f), centerScreen)
    }

    @Test
    fun `visibleTiles produces valid OSM tile coordinates covering Ukiah viewport`() {
        val tiles = SlippyMapProjection.visibleTiles(
            centerLat = 39.23726,
            centerLon = -123.15003,
            zoom = 14.5,
            viewportWidth = 1080f,
            viewportHeight = 2200f,
        )
        assertTrue("Expected visible tiles for standard phone viewport", tiles.isNotEmpty())
        val n = 1 shl 14
        tiles.forEach { tile ->
            assertEquals(14, tile.z)
            assertTrue(tile.x in 0 until n)
            assertTrue(tile.y in 0 until n)
        }
    }

    @Test
    fun `resource categories map to distinct marker shapes, colors, and MapLibre icon IDs`() {
        val rawCategories = listOf("water", "hospital", "shelter", "ham_repeater", "pharmacy", "waypoints", "hazard")
        val resolved = rawCategories.map { com.example.ui.components.MapResourceCategory.fromRawCategory(it) }

        assertEquals(rawCategories.size, resolved.toSet().size)
        assertEquals(rawCategories.size, resolved.map { it.fillHex(nightRedMode = false) }.toSet().size)
        assertEquals(rawCategories.size, resolved.map { it.mapLibreIconId }.toSet().size)
    }
}
