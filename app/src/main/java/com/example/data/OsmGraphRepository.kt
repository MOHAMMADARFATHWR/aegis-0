package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.hal.GeoMath
import com.example.hal.LatLonBounds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

data class OfflineGraphStats(
    val sectorCount: Int = 0,
    val totalNodes: Int = 0,
    val totalEdges: Int = 0,
    val totalBytes: Long = 0L,
    val isDownloading: Boolean = false,
    val lastSyncMessage: String? = null,
)

/**
 * Manages local persistent OpenStreetMap pedestrian road/trail graphs (`routing/osm_*.json`)
 * fetched without API keys from Overpass during pre-caching or connected fallback, and executes
 * all [OsmAStarRouter] shortest-path routing locally for full offline capability.
 */
class OsmGraphRepository private constructor(
    context: Context,
    private val provisioningRepo: ProvisioningRepository = ProvisioningRepository(context),
) {
    private val appContext = context.applicationContext
    private val ioMutex = Mutex()
    private val cachedGraphs = mutableMapOf<String, OsmRoadGraph>()

    private val _graphStatsFlow = MutableStateFlow(OfflineGraphStats())
    val graphStatsFlow: StateFlow<OfflineGraphStats> = _graphStatsFlow.asStateFlow()

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .build()
    }

    private fun routingDir(): File {
        return File(provisioningRepo.baseAssetDir(), "routing").apply { mkdirs() }
    }

    suspend fun refreshStats() = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            loadAllCachedLocked()
        }
    }

    suspend fun downloadAndCacheArea(
        centerLat: Double,
        centerLon: Double,
        radiusKm: Double,
    ): Result<OsmRoadGraph> = withContext(Dispatchers.IO) {
        val clampedRadiusM = radiusKm.coerceIn(1.0, 12.0) * 1000.0
        val bounds = GeoMath.boundingBox(centerLat, centerLon, clampedRadiusM)
        val fileName = String.format(
            Locale.US,
            "osm_area_%.3f_%.3f_%.0fkm.json",
            centerLat,
            centerLon,
            radiusKm.coerceIn(1.0, 12.0),
        )
        downloadAndCacheBounds(bounds, fileName)
    }

    suspend fun downloadAndCacheBounds(
        bounds: LatLonBounds,
        fileName: String? = null,
    ): Result<OsmRoadGraph> = withContext(Dispatchers.IO) {
        if (!isNetworkConnected()) {
            return@withContext Result.failure(IllegalStateException("Offline: connect briefly to download OSM road graph."))
        }

        _graphStatsFlow.update { it.copy(isDownloading = true, lastSyncMessage = "Fetching OSM walking network…") }
        val targetName = fileName ?: String.format(
            Locale.US,
            "osm_corridor_%.3f_%.3f.json",
            (bounds.minLat + bounds.maxLat) / 2.0,
            (bounds.minLon + bounds.maxLon) / 2.0,
        )

        val result = fetchOverpassGraph(bounds)
        result.fold(
            onSuccess = { graph ->
                if (graph.nodeCount == 0 || graph.edgeCount == 0) {
                    _graphStatsFlow.update {
                        it.copy(
                            isDownloading = false,
                            lastSyncMessage = "No walkable OSM roads found inside selected box.",
                        )
                    }
                    return@withContext Result.failure(IllegalStateException("No walkable OSM roads in area"))
                }
                ioMutex.withLock {
                    val file = File(routingDir(), targetName)
                    val part = File(routingDir(), "$targetName.part")
                    part.writeText(graph.toStorageJson(), Charsets.UTF_8)
                    if (file.exists()) file.delete()
                    check(part.renameTo(file)) { "Failed to persist OSM routing graph" }
                    cachedGraphs[file.name] = graph
                    emitStatsLocked(isDownloading = false, message = "Cached ${graph.nodeCount} OSM junctions offline")
                }
                Result.success(graph)
            },
            onFailure = { err ->
                _graphStatsFlow.update {
                    it.copy(
                        isDownloading = false,
                        lastSyncMessage = "OSM road sync failed: ${err.message ?: "network error"}",
                    )
                }
                Result.failure(err)
            },
        )
    }

    suspend fun calculateWalkingRoute(
        startLat: Double,
        startLon: Double,
        endLat: Double,
        endLon: Double,
        walkingSpeedMps: Float = 1.35f,
        allowOnlineFallback: Boolean = true,
    ): OsmRouteResult = withContext(Dispatchers.IO) {
        val offlineMerged = ioMutex.withLock {
            if (cachedGraphs.isEmpty()) {
                loadAllCachedLocked()
            }
            selectCoveringGraphsLocked(startLat, startLon, endLat, endLon)
        }

        if (offlineMerged.nodeCount > 0) {
            val offlineResult = OsmAStarRouter.findWalkingPath(
                graph = offlineMerged,
                startLat = startLat,
                startLon = startLon,
                endLat = endLat,
                endLon = endLon,
                walkingSpeedMps = walkingSpeedMps,
                usedOfflineCache = true,
            )
            if (offlineResult is OsmRouteResult.Success) {
                return@withContext offlineResult
            }
        }

        // Fallback if offline cache misses the endpoints and device is currently connected
        if (allowOnlineFallback && isNetworkConnected()) {
            val corridorBounds = buildCorridorBounds(startLat, startLon, endLat, endLon)
            val downloadRes = downloadAndCacheBounds(corridorBounds)
            if (downloadRes.isSuccess) {
                val updatedMerged = ioMutex.withLock {
                    selectCoveringGraphsLocked(startLat, startLon, endLat, endLon)
                }
                val afterDownload = OsmAStarRouter.findWalkingPath(
                    graph = updatedMerged,
                    startLat = startLat,
                    startLon = startLon,
                    endLat = endLat,
                    endLon = endLon,
                    walkingSpeedMps = walkingSpeedMps,
                    usedOfflineCache = false,
                )
                return@withContext afterDownload
            }
        }

        if (offlineMerged.nodeCount == 0) {
            OsmRouteResult.NoCoveringGraph(
                "No offline OSM road graph cached for this corridor. Connect briefly and tap Pre-Cache Area (or Cache Roads).",
            )
        } else {
            OsmRouteResult.NoPathFound(
                "No walkable OSM path found between points inside cached offline roads.",
            )
        }
    }

    private fun selectCoveringGraphsLocked(
        startLat: Double,
        startLon: Double,
        endLat: Double,
        endLon: Double,
    ): OsmRoadGraph {
        if (cachedGraphs.isEmpty()) return OsmRoadGraph(emptyMap(), emptyMap())
        val minLat = min(startLat, endLat) - 0.02
        val maxLat = max(startLat, endLat) + 0.02
        val minLon = min(startLon, endLon) - 0.02
        val maxLon = max(startLon, endLon) + 0.02

        val matching = cachedGraphs.values.filter { g ->
            val b = g.bounds ?: return@filter true
            b.maxLat >= minLat && b.minLat <= maxLat && b.maxLon >= minLon && b.minLon <= maxLon
        }
        return OsmRoadGraph.merge(matching)
    }

    private fun loadAllCachedLocked() {
        val dir = runCatching { routingDir() }.getOrNull() ?: return
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty()
        files.forEach { file ->
            if (!cachedGraphs.containsKey(file.name)) {
                val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
                val parsed = raw?.let { OsmRoadGraph.fromStorageJson(it) }
                if (parsed != null) {
                    cachedGraphs[file.name] = parsed
                }
            }
        }
        emitStatsLocked(isDownloading = _graphStatsFlow.value.isDownloading, message = _graphStatsFlow.value.lastSyncMessage)
    }

    private fun emitStatsLocked(isDownloading: Boolean, message: String?) {
        val dir = runCatching { routingDir() }.getOrNull()
        val diskBytes = dir?.listFiles { f -> f.isFile && f.name.endsWith(".json") }?.sumOf { it.length() } ?: 0L
        _graphStatsFlow.value = OfflineGraphStats(
            sectorCount = cachedGraphs.size,
            totalNodes = cachedGraphs.values.sumOf { it.nodeCount },
            totalEdges = cachedGraphs.values.sumOf { it.edgeCount },
            totalBytes = diskBytes,
            isDownloading = isDownloading,
            lastSyncMessage = message,
        )
    }

    private fun fetchOverpassGraph(bounds: LatLonBounds): Result<OsmRoadGraph> {
        val query = buildOverpassQuery(bounds)
        val encoded = "data=${URLEncoder.encode(query, "UTF-8")}"
        val body = encoded.toRequestBody("application/x-www-form-urlencoded".toMediaType())
        val userAgent = runCatching { OsmTileHttpConfig.buildUserAgent() }.getOrDefault("AEGIS-0-TacticalNav/1.0")

        var lastError: Throwable? = null
        for (endpoint in OVERPASS_ENDPOINTS) {
            val attempt = runCatching {
                val request = Request.Builder()
                    .url(endpoint)
                    .header("User-Agent", userAgent)
                    .post(body)
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("HTTP ${response.code} from Overpass")
                    }
                    val payload = response.body?.string() ?: error("Empty Overpass response")
                    OsmOverpassParser.parseOverpassJson(payload, bounds)
                }
            }
            if (attempt.isSuccess) return attempt
            lastError = attempt.exceptionOrNull()
        }
        return Result.failure(lastError ?: IllegalStateException("Overpass query failed"))
    }

    private fun isNetworkConnected(): Boolean {
        return runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && (
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                )
        }.getOrDefault(false)
    }

    companion object {
        private val OVERPASS_ENDPOINTS = listOf(
            "https://overpass-api.de/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
        )

        fun buildOverpassQuery(bounds: LatLonBounds): String {
            val s = String.format(Locale.US, "%.6f", bounds.minLat)
            val w = String.format(Locale.US, "%.6f", bounds.minLon)
            val n = String.format(Locale.US, "%.6f", bounds.maxLat)
            val e = String.format(Locale.US, "%.6f", bounds.maxLon)
            return """
                [out:json][timeout:25];
                (
                  way["highway"~"^(footway|pedestrian|path|steps|track|living_street|residential|service|unclassified|tertiary|tertiary_link|secondary|secondary_link|primary|primary_link|cycleway)$"]["access"!~"^(no|private)$"]["foot"!="no"]($s,$w,$n,$e);
                );
                (._;>;);
                out body;
            """.trimIndent()
        }

        fun buildCorridorBounds(
            startLat: Double,
            startLon: Double,
            endLat: Double,
            endLon: Double,
            paddingMeters: Double = 1500.0,
        ): LatLonBounds {
            val midLat = (startLat + endLat) / 2.0
            val spanMeters = GeoMath.haversineDistanceMeters(startLat, startLon, endLat, endLon)
            val effectiveRadius = ((spanMeters / 2.0) + paddingMeters).coerceIn(1_200.0, 12_000.0)
            return GeoMath.boundingBox(midLat, (startLon + endLon) / 2.0, effectiveRadius)
        }

        @Volatile
        private var instance: OsmGraphRepository? = null

        fun getInstance(context: Context): OsmGraphRepository {
            return instance ?: synchronized(this) {
                instance ?: OsmGraphRepository(context.applicationContext).also { instance = it }
            }
        }
    }
}
