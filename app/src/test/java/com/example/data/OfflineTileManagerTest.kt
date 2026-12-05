package com.example.data

import com.example.hal.LatLonBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineTileManagerTest {

    @Test
    fun `computeBounds creates symmetric box clamped to Mercator bounds`() {
        val bounds = OfflineTileEstimator.computeBounds(
            centerLat = 39.23726,
            centerLon = -123.15003,
            radiusKm = 10.0,
        )
        assertTrue(bounds.maxLat > 39.23726)
        assertTrue(bounds.minLat < 39.23726)
        assertTrue(bounds.maxLon > -123.15003)
        assertTrue(bounds.minLon < -123.15003)

        val polar = OfflineTileEstimator.computeBounds(89.0, 0.0, 50.0)
        assertTrue(polar.maxLat <= 85.05112878)
    }

    @Test
    fun `estimateTileCount scales monotonically and fits regional and tactical limits`() {
        val bounds5km = OfflineTileEstimator.computeBounds(37.4220, -122.0841, 5.0)
        val bounds10km = OfflineTileEstimator.computeBounds(37.4220, -122.0841, 10.0)

        val tactical5 = OfflineTileEstimator.estimateTileCount(bounds5km, 10, 15)
        val tactical10 = OfflineTileEstimator.estimateTileCount(bounds10km, 10, 15)
        val street10 = OfflineTileEstimator.estimateTileCount(bounds10km, 11, 16)

        assertTrue("Expected non-zero tile estimate", tactical5 > 0L)
        assertTrue("Expected 10km radius to require >= tiles than 5km", tactical10 >= tactical5)
        assertTrue("Expected street zoom to require more tiles than tactical", street10 > tactical10)
        assertTrue(
            "Expected tactical 10km ($tactical10) to stay well below MAX_ESTIMATED_TILES",
            tactical10 <= OfflineTileEstimator.MAX_ESTIMATED_TILES,
        )
        assertEquals(tactical10 * 22_000L, OfflineTileEstimator.estimateBytes(tactical10))
    }

    @Test
    fun `encodeMetadata and decodeMetadata round trip fields`() {
        val request = OfflineAreaRequest(
            name = "Ukiah Ridge (10km)",
            centerLat = 39.23726,
            centerLon = -123.15003,
            radiusKm = 10.0,
            minZoom = 10.0,
            maxZoom = 15.0,
        )
        val encoded = OfflineTileEstimator.encodeMetadata(request, createdAtMs = 1_700_000_000_000L)
        val decoded = OfflineTileEstimator.decodeMetadata(encoded)

        assertEquals("Ukiah Ridge (10km)", decoded.name)
        assertEquals(39.23726, decoded.centerLat, 0.0001)
        assertEquals(-123.15003, decoded.centerLon, 0.0001)
        assertEquals(10.0, decoded.radiusKm, 0.0001)
        assertEquals(1_700_000_000_000L, decoded.createdAtMs)
    }

    @Test
    fun `decodeMetadata falls back gracefully when payload is invalid`() {
        val fallback = LatLonBounds(minLat = 10.0, maxLat = 12.0, minLon = 20.0, maxLon = 22.0)
        val decoded = OfflineTileEstimator.decodeMetadata("not-json".toByteArray(), fallback)

        assertEquals("Cached Region", decoded.name)
        assertEquals(11.0, decoded.centerLat, 0.0001)
        assertEquals(21.0, decoded.centerLon, 0.0001)
    }

    @Test
    fun `OfflineRegionSummary computes progress and usability accurately`() {
        val queued = OfflineRegionSummary(
            regionId = 1L,
            name = "Queued",
            centerLat = 0.0,
            centerLon = 0.0,
            radiusKm = 5.0,
            boundsNorth = 0.1,
            boundsSouth = -0.1,
            boundsEast = 0.1,
            boundsWest = -0.1,
            minZoom = 10.0,
            maxZoom = 15.0,
            completedResources = 0L,
            requiredResources = 100L,
            status = OfflineCacheStatus.IDLE,
        )
        assertEquals(0f, queued.progress, 0.0001f)
        assertFalse(queued.isUsableOffline)

        val partial = queued.copy(completedResources = 40L, status = OfflineCacheStatus.PAUSED)
        assertEquals(0.4f, partial.progress, 0.0001f)
        assertTrue(partial.isUsableOffline)

        val complete = queued.copy(completedResources = 100L, status = OfflineCacheStatus.COMPLETE)
        assertEquals(1f, complete.progress, 0.0001f)
        assertTrue(complete.isUsableOffline)
    }

    @Test
    fun `cached dark and night-red styles share identical API-free OpenStreetMap tile URL`() {
        val assetDir = listOf(
            java.io.File("src/main/assets"),
            java.io.File("app/src/main/assets"),
        ).first { it.exists() }

        val darkJson = org.json.JSONObject(java.io.File(assetDir, OfflineTileManager.CACHED_STYLE_DARK_ASSET).readText())
        val nightRedJson = org.json.JSONObject(java.io.File(assetDir, OfflineTileManager.CACHED_STYLE_NIGHT_RED_ASSET).readText())

        val darkTiles = darkJson.getJSONObject("sources")
            .getJSONObject("aegis_cached_raster")
            .getJSONArray("tiles")
        val redTiles = nightRedJson.getJSONObject("sources")
            .getJSONObject("aegis_cached_raster")
            .getJSONArray("tiles")

        assertEquals(1, darkTiles.length())
        assertEquals(OsmTileHttpConfig.OSM_TILE_URL, darkTiles.getString(0))
        assertEquals(darkTiles.toString(), redTiles.toString())
        assertFalse(darkTiles.getString(0).contains("key=", ignoreCase = true))
        assertFalse(darkTiles.getString(0).contains("token=", ignoreCase = true))

        val ua = OsmTileHttpConfig.buildUserAgent(appId = "com.example", versionName = "1.0")
        assertTrue(ua.contains("AEGIS-0-TacticalNav"))
        assertTrue(ua.contains("OpenStreetMap"))
    }

    @Test
    fun `OfflineRegionCatalog search and nearestTo discover country packs within tile limits`() {
        assertTrue(OfflineRegionCatalog.allPacks.isNotEmpty())
        OfflineRegionCatalog.allPacks.forEach { pack ->
            assertTrue(
                "Pack ${pack.id} estimatedTiles (${pack.estimatedTiles}) must be within MAX_ESTIMATED_TILES",
                pack.estimatedTiles in 1L..OfflineTileEstimator.MAX_ESTIMATED_TILES,
            )
            assertTrue(pack.estimatedBytes > 0L)
        }

        val indiaPacks = OfflineRegionCatalog.search(query = "India")
        assertTrue(indiaPacks.any { it.id == "in_ka_bengaluru" })
        assertTrue(indiaPacks.all { it.countryIso == "IN" })

        val europePacks = OfflineRegionCatalog.search(continent = RegionContinent.EUROPE)
        assertTrue(europePacks.any { it.id == "de_be_berlin" })
        assertTrue(europePacks.all { it.continent == RegionContinent.EUROPE })

        val nearestToBengaluru = OfflineRegionCatalog.nearestTo(12.9750, 77.5900)
        assertEquals("in_ka_bengaluru", nearestToBengaluru?.first?.id)
        assertTrue((nearestToBengaluru?.second ?: 999.0) < 5.0)
    }

    @Test
    fun `encodeMetadata and decodeMetadata preserve catalogId countryIso and packVersion`() {
        val pack = OfflineRegionCatalog.byId("in_ka_bengaluru")!!
        val req = pack.toAreaRequest().copy(packVersion = 202611)
        val encoded = OfflineTileEstimator.encodeMetadata(req, createdAtMs = 1_730_000_000_000L)
        val decoded = OfflineTileEstimator.decodeMetadata(encoded)

        assertEquals(pack.displayTitle, decoded.name)
        assertEquals("in_ka_bengaluru", decoded.catalogId)
        assertEquals("IN", decoded.countryIso)
        assertEquals(202611, decoded.packVersion)
    }

    @Test
    fun `verifyIntegrity validates completed pack and detects zero-byte corruption`() {
        val healthySummary = OfflineRegionSummary(
            regionId = 42L,
            name = "India — Bengaluru & Karnataka Core",
            centerLat = 12.9716,
            centerLon = 77.5946,
            radiusKm = 16.0,
            boundsNorth = 13.115,
            boundsSouth = 12.827,
            boundsEast = 77.742,
            boundsWest = 77.447,
            minZoom = 10.0,
            maxZoom = 15.0,
            completedResources = 640L,
            requiredResources = 640L,
            completedBytes = 14_080_000L,
            status = OfflineCacheStatus.COMPLETE,
            catalogId = "in_ka_bengaluru",
            countryIso = "IN",
            packVersion = OfflineRegionCatalog.CURRENT_PACK_VERSION,
        )

        val healthyReport = OfflineTileEstimator.verifyIntegrity(healthySummary)
        assertTrue(healthyReport.isHealthy)
        assertTrue(healthyReport.boundsValid)
        assertTrue(healthyReport.zoomRangeValid)
        assertTrue(healthyReport.resourcesComplete)
        assertTrue(healthyReport.payloadNonEmpty)
        assertEquals(8, healthyReport.manifestSha256Short.length)
        assertTrue(healthyReport.summaryMessage.startsWith("Pack verified:"))

        val corruptedZeroBytes = healthySummary.copy(completedBytes = 0L, completedResources = 0L)
        val failedReport = OfflineTileEstimator.verifyIntegrity(corruptedZeroBytes)
        assertFalse(failedReport.isHealthy)
        assertFalse(failedReport.payloadNonEmpty)
        assertTrue(failedReport.summaryMessage.contains("Integrity failed"))
    }

    @Test
    fun `OfflineRegionSummary detects updateAvailable for outdated packVersion or stale timestamp`() {
        val upToDate = OfflineRegionSummary(
            regionId = 7L,
            name = "Germany — Berlin & Brandenburg Core",
            centerLat = 52.52,
            centerLon = 13.405,
            radiusKm = 14.0,
            boundsNorth = 52.65,
            boundsSouth = 52.39,
            boundsEast = 13.61,
            boundsWest = 13.20,
            minZoom = 10.0,
            maxZoom = 15.0,
            completedResources = 500L,
            requiredResources = 500L,
            completedBytes = 11_000_000L,
            status = OfflineCacheStatus.COMPLETE,
            createdAtMs = System.currentTimeMillis(),
            packVersion = OfflineRegionCatalog.CURRENT_PACK_VERSION,
        )
        assertFalse(upToDate.updateAvailable)

        val olderVersion = upToDate.copy(packVersion = OfflineRegionCatalog.CURRENT_PACK_VERSION - 1)
        assertTrue(olderVersion.updateAvailable)

        val olderThan30Days = upToDate.copy(
            createdAtMs = System.currentTimeMillis() - OfflineTileEstimator.PACK_STALE_THRESHOLD_MS - 60_000L,
        )
        assertTrue(olderThan30Days.updateAvailable)
    }
}
