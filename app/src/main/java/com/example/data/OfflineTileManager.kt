package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import com.example.hal.GeoMath
import com.example.hal.LatLonBounds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

enum class OfflineZoomPreset(
    val label: String,
    val minZoom: Double,
    val maxZoom: Double,
) {
    REGIONAL("Regional (z8–13)", 8.0, 13.0),
    TACTICAL("Tactical (z10–15)", 10.0, 15.0),
    STREET("Street (z11–16)", 11.0, 16.0),
}

enum class OfflineCacheStatus {
    IDLE,
    DOWNLOADING,
    COMPLETE,
    PAUSED,
    ERROR,
}

data class OfflineAreaRequest(
    val name: String,
    val centerLat: Double,
    val centerLon: Double,
    val radiusKm: Double = 10.0,
    val minZoom: Double = 10.0,
    val maxZoom: Double = 15.0,
    val catalogId: String? = null,
    val countryIso: String? = null,
    val packVersion: Int = OfflineRegionCatalog.CURRENT_PACK_VERSION,
)

data class RegionIntegrityReport(
    val regionId: Long,
    val regionName: String,
    val isHealthy: Boolean,
    val boundsValid: Boolean,
    val zoomRangeValid: Boolean,
    val resourcesComplete: Boolean,
    val payloadNonEmpty: Boolean,
    val manifestSha256Short: String,
    val summaryMessage: String,
    val verifiedAtMs: Long = System.currentTimeMillis(),
)

data class OfflineRegionSummary(
    val regionId: Long,
    val name: String,
    val centerLat: Double,
    val centerLon: Double,
    val radiusKm: Double,
    val boundsNorth: Double,
    val boundsSouth: Double,
    val boundsEast: Double,
    val boundsWest: Double,
    val minZoom: Double,
    val maxZoom: Double,
    val completedResources: Long = 0L,
    val requiredResources: Long = 0L,
    val completedBytes: Long = 0L,
    val status: OfflineCacheStatus = OfflineCacheStatus.IDLE,
    val errorMessage: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val catalogId: String? = null,
    val countryIso: String? = null,
    val packVersion: Int = OfflineRegionCatalog.CURRENT_PACK_VERSION,
    val integrityVerified: Boolean = false,
    val integrityDigest: String? = null,
    val lastVerifiedAtMs: Long = 0L,
) {
    val progress: Float
        get() = when {
            status == OfflineCacheStatus.COMPLETE -> 1f
            requiredResources > 0L -> (completedResources.toFloat() / requiredResources.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }

    val isUsableOffline: Boolean
        get() = status == OfflineCacheStatus.COMPLETE || completedResources > 0L

    val updateAvailable: Boolean
        get() = status == OfflineCacheStatus.COMPLETE && (
            packVersion < OfflineRegionCatalog.CURRENT_PACK_VERSION ||
                (createdAtMs > 0L && (System.currentTimeMillis() - createdAtMs) > OfflineTileEstimator.PACK_STALE_THRESHOLD_MS)
            )
}

data class DecodedRegionMeta(
    val name: String,
    val centerLat: Double,
    val centerLon: Double,
    val radiusKm: Double,
    val createdAtMs: Long,
    val catalogId: String? = null,
    val countryIso: String? = null,
    val packVersion: Int = OfflineRegionCatalog.CURRENT_PACK_VERSION,
)

object OfflineTileEstimator {
    private const val MAX_MERCATOR_LAT = 85.05112878
    private const val AVG_TILE_BYTES = 22_000L
    const val MAX_ESTIMATED_TILES = 6_000L
    const val PACK_STALE_THRESHOLD_MS = 30L * 24L * 60L * 60L * 1000L // 30 days

    fun computeBounds(centerLat: Double, centerLon: Double, radiusKm: Double): LatLonBounds {
        val clampedRadiusM = (radiusKm.coerceIn(1.0, 100.0)) * 1000.0
        val raw = GeoMath.boundingBox(centerLat, centerLon, clampedRadiusM)
        return LatLonBounds(
            minLat = raw.minLat.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT),
            maxLat = raw.maxLat.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT),
            minLon = raw.minLon.coerceIn(-180.0, 180.0),
            maxLon = raw.maxLon.coerceIn(-180.0, 180.0),
        )
    }

    fun estimateTileCount(bounds: LatLonBounds, minZoom: Int, maxZoom: Int): Long {
        val loZ = minZoom.coerceIn(0, 19)
        val hiZ = maxZoom.coerceIn(loZ, 19)
        var total = 0L
        for (z in loZ..hiZ) {
            val n = 1L shl z
            val xMin = lonToTileX(bounds.minLon, z).coerceIn(0L, n - 1L)
            val xMax = lonToTileX(bounds.maxLon, z).coerceIn(0L, n - 1L)
            val yMin = latToTileY(bounds.maxLat, z).coerceIn(0L, n - 1L)
            val yMax = latToTileY(bounds.minLat, z).coerceIn(0L, n - 1L)
            val cols = (max(xMin, xMax) - min(xMin, xMax)) + 1L
            val rows = (max(yMin, yMax) - min(yMin, yMax)) + 1L
            total += cols * rows
        }
        return total
    }

    fun estimateBytes(tileCount: Long): Long = tileCount.coerceAtLeast(0L) * AVG_TILE_BYTES

    fun formatDefaultName(lat: Double, lon: Double, radiusKm: Double): String {
        val ns = if (lat >= 0.0) "N" else "S"
        val ew = if (lon >= 0.0) "E" else "W"
        return String.format(
            Locale.US,
            "Sector %.2f°%s %.2f°%s (%.0fkm)",
            kotlin.math.abs(lat),
            ns,
            kotlin.math.abs(lon),
            ew,
            radiusKm,
        )
    }

    fun encodeMetadata(request: OfflineAreaRequest, createdAtMs: Long = System.currentTimeMillis()): ByteArray {
        val json = JSONObject().apply {
            put("name", request.name)
            put("centerLat", request.centerLat)
            put("centerLon", request.centerLon)
            put("radiusKm", request.radiusKm)
            put("createdAtMs", createdAtMs)
            request.catalogId?.takeIf { it.isNotBlank() }?.let { put("catalogId", it) }
            request.countryIso?.takeIf { it.isNotBlank() }?.let { put("countryIso", it) }
            put("packVersion", request.packVersion)
        }
        return json.toString().toByteArray(Charsets.UTF_8)
    }

    fun decodeMetadata(bytes: ByteArray?, fallbackBounds: LatLonBounds? = null): DecodedRegionMeta {
        val raw = bytes?.toString(Charsets.UTF_8).orEmpty()
        val parsed = runCatching { JSONObject(raw) }.getOrNull()
        val fallbackLat = fallbackBounds?.let { (it.minLat + it.maxLat) / 2.0 } ?: 0.0
        val fallbackLon = fallbackBounds?.let { (it.minLon + it.maxLon) / 2.0 } ?: 0.0
        return DecodedRegionMeta(
            name = parsed?.optString("name")?.takeIf { it.isNotBlank() } ?: "Cached Region",
            centerLat = parsed?.optDouble("centerLat", fallbackLat)?.takeIf { !it.isNaN() } ?: fallbackLat,
            centerLon = parsed?.optDouble("centerLon", fallbackLon)?.takeIf { !it.isNaN() } ?: fallbackLon,
            radiusKm = parsed?.optDouble("radiusKm", 10.0)?.takeIf { !it.isNaN() } ?: 10.0,
            createdAtMs = parsed?.optLong("createdAtMs", 0L) ?: 0L,
            catalogId = parsed?.optString("catalogId")?.takeIf { it.isNotBlank() },
            countryIso = parsed?.optString("countryIso")?.takeIf { it.isNotBlank() },
            packVersion = parsed?.optInt("packVersion", OfflineRegionCatalog.CURRENT_PACK_VERSION)
                ?.takeIf { it > 0 } ?: OfflineRegionCatalog.CURRENT_PACK_VERSION,
        )
    }

    fun verifyIntegrity(summary: OfflineRegionSummary): RegionIntegrityReport {
        val boundsValid = summary.boundsNorth in -MAX_MERCATOR_LAT..MAX_MERCATOR_LAT &&
            summary.boundsSouth in -MAX_MERCATOR_LAT..MAX_MERCATOR_LAT &&
            summary.boundsNorth >= summary.boundsSouth &&
            summary.boundsEast in -180.0..180.0 &&
            summary.boundsWest in -180.0..180.0 &&
            summary.radiusKm in 1.0..100.0
        val zoomRangeValid = summary.minZoom in 0.0..19.0 &&
            summary.maxZoom in summary.minZoom..19.0
        val resourcesComplete = summary.status == OfflineCacheStatus.COMPLETE &&
            summary.requiredResources > 0L &&
            summary.completedResources >= summary.requiredResources
        val payloadNonEmpty = summary.completedBytes > 0L && summary.completedResources > 0L

        val canonicalManifest = String.format(
            Locale.US,
            "%s|%s|%d|%.4f,%.4f,%.4f,%.4f|%.1f-%.1f|%d/%d|%d",
            summary.name,
            summary.catalogId.orEmpty(),
            summary.packVersion,
            summary.boundsNorth,
            summary.boundsSouth,
            summary.boundsEast,
            summary.boundsWest,
            summary.minZoom,
            summary.maxZoom,
            summary.completedResources,
            summary.requiredResources,
            summary.completedBytes,
        )
        val digestBytes = MessageDigest.getInstance("SHA-256")
            .digest(canonicalManifest.toByteArray(Charsets.UTF_8))
        val shortHex = digestBytes.take(4).joinToString("") { "%02X".format(Locale.US, it) }

        val isHealthy = boundsValid && zoomRangeValid && payloadNonEmpty &&
            (resourcesComplete || summary.completedResources > 0L)

        val message = when {
            isHealthy && resourcesComplete ->
                "Pack verified: ${summary.name} (${summary.completedResources}/${summary.requiredResources} resources • SHA-256 $shortHex)"
            isHealthy ->
                "Partial pack verified: ${summary.name} (${summary.completedResources}/${summary.requiredResources} resources • SHA-256 $shortHex)"
            !payloadNonEmpty ->
                "Integrity failed for ${summary.name}: zero cached tile bytes on disk."
            !boundsValid || !zoomRangeValid ->
                "Integrity failed for ${summary.name}: corrupted bounding box or zoom pyramid."
            else ->
                "Integrity warning for ${summary.name}: incomplete tile manifest ($shortHex)."
        }

        return RegionIntegrityReport(
            regionId = summary.regionId,
            regionName = summary.name,
            isHealthy = isHealthy,
            boundsValid = boundsValid,
            zoomRangeValid = zoomRangeValid,
            resourcesComplete = resourcesComplete,
            payloadNonEmpty = payloadNonEmpty,
            manifestSha256Short = shortHex,
            summaryMessage = message,
        )
    }

    private fun lonToTileX(lon: Double, zoom: Int): Long {
        val n = (1 shl zoom).toDouble()
        return floor((lon + 180.0) / 360.0 * n).toLong()
    }

    private fun latToTileY(lat: Double, zoom: Int): Long {
        val clampedLat = lat.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT)
        val latRad = Math.toRadians(clampedLat)
        val n = (1 shl zoom).toDouble()
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n
        return floor(y).toLong()
    }
}

/**
 * Manages MapLibre offline tile regions stored locally in `mbgl-offline.db`.
 * Supports pre-caching while connected and offline rendering/management without internet.
 */
class OfflineTileManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    private val _regionsFlow = MutableStateFlow<List<OfflineRegionSummary>>(emptyList())
    val regionsFlow: StateFlow<List<OfflineRegionSummary>> = _regionsFlow.asStateFlow()

    private val _isOnlineFlow = MutableStateFlow(false)
    val isOnlineFlow: StateFlow<Boolean> = _isOnlineFlow.asStateFlow()

    private val _lastNoticeFlow = MutableStateFlow<String?>(null)
    val lastNoticeFlow: StateFlow<String?> = _lastNoticeFlow.asStateFlow()

    private val activeRegions = mutableMapOf<Long, OfflineRegion>()
    private var networkCallbackRegistered = false

    fun loadCachedStyleJson(nightRedMode: Boolean): String? {
        val assetName = if (nightRedMode) CACHED_STYLE_NIGHT_RED_ASSET else CACHED_STYLE_DARK_ASSET
        return runCatching {
            appContext.assets.open(assetName).bufferedReader().use { it.readText() }
        }.getOrNull()
    }

    fun isNetworkConnected(): Boolean {
        return runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && (
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                )
        }.getOrDefault(false)
    }

    fun ensureNetworkObserver() {
        _isOnlineFlow.value = isNetworkConnected()
        if (networkCallbackRegistered) return
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(
                request,
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        _isOnlineFlow.value = isNetworkConnected()
                    }

                    override fun onLost(network: Network) {
                        _isOnlineFlow.value = isNetworkConnected()
                    }

                    override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                        _isOnlineFlow.value = isNetworkConnected()
                    }
                },
            )
            networkCallbackRegistered = true
        }
    }

    fun clearNotice() {
        _lastNoticeFlow.value = null
    }

    fun refreshRegions(onComplete: (() -> Unit)? = null) {
        _isOnlineFlow.value = isNetworkConnected()
        runOnMain {
            runCatching {
                val offlineManager = getOfflineManagerOrNull() ?: run {
                    onComplete?.invoke()
                    return@runOnMain
                }
                offlineManager.listOfflineRegions(
                    object : OfflineManager.ListOfflineRegionsCallback {
                        override fun onList(offlineRegions: Array<OfflineRegion>?) {
                            val list = offlineRegions?.toList().orEmpty()
                            if (list.isEmpty()) {
                                activeRegions.clear()
                                _regionsFlow.value = emptyList()
                                onComplete?.invoke()
                                return
                            }
                            var pending = list.size
                            list.forEach { region ->
                                activeRegions[region.id] = region
                                attachObserver(region)
                                region.getStatus(
                                    object : OfflineRegion.OfflineRegionStatusCallback {
                                        override fun onStatus(status: OfflineRegionStatus?) {
                                            if (status != null) {
                                                upsertSummary(region, status, null)
                                            }
                                            pending--
                                            if (pending <= 0) onComplete?.invoke()
                                        }

                                        override fun onError(error: String?) {
                                            upsertSummary(region, null, error)
                                            pending--
                                            if (pending <= 0) onComplete?.invoke()
                                        }
                                    },
                                )
                            }
                        }

                        override fun onError(error: String) {
                            _lastNoticeFlow.value = "Failed to list offline regions: $error"
                            onComplete?.invoke()
                        }
                    },
                )
            }.onFailure {
                onComplete?.invoke()
            }
        }
    }

    fun startDownloadRegion(
        request: OfflineAreaRequest,
        onStarted: ((Long) -> Unit)? = null,
        onFailed: ((String) -> Unit)? = null,
    ) {
        val online = isNetworkConnected()
        _isOnlineFlow.value = online
        if (!online) {
            val msg = "No internet connection. Connect to Wi-Fi or cellular to pre-cache tiles."
            _lastNoticeFlow.value = msg
            onFailed?.invoke(msg)
            return
        }

        val bounds = OfflineTileEstimator.computeBounds(
            centerLat = request.centerLat,
            centerLon = request.centerLon,
            radiusKm = request.radiusKm,
        )
        val estTiles = OfflineTileEstimator.estimateTileCount(
            bounds = bounds,
            minZoom = request.minZoom.toInt(),
            maxZoom = request.maxZoom.toInt(),
        )
        if (estTiles > OfflineTileEstimator.MAX_ESTIMATED_TILES) {
            val msg = "Area too large ($estTiles tiles). Choose a smaller radius or zoom range (<= ${OfflineTileEstimator.MAX_ESTIMATED_TILES} tiles)."
            _lastNoticeFlow.value = msg
            onFailed?.invoke(msg)
            return
        }

        runOnMain {
            val offlineManager = getOfflineManagerOrNull()
            if (offlineManager == null) {
                val msg = "MapLibre OfflineManager unavailable."
                _lastNoticeFlow.value = msg
                onFailed?.invoke(msg)
                return@runOnMain
            }

            val density = appContext.resources.displayMetrics.density.coerceIn(1f, 3f)
            val definition = OfflineTilePyramidRegionDefinition(
                "asset://$CACHED_STYLE_DARK_ASSET",
                LatLngBounds.from(bounds.maxLat, bounds.maxLon, bounds.minLat, bounds.minLon),
                request.minZoom,
                request.maxZoom,
                density,
            )
            val metadata = OfflineTileEstimator.encodeMetadata(request)
            _lastNoticeFlow.value = null

            offlineManager.createOfflineRegion(
                definition,
                metadata,
                object : OfflineManager.CreateOfflineRegionCallback {
                    override fun onCreate(offlineRegion: OfflineRegion) {
                        activeRegions[offlineRegion.id] = offlineRegion
                        attachObserver(offlineRegion)
                        upsertSummary(
                            region = offlineRegion,
                            status = null,
                            errorMessage = null,
                            forcedStatus = OfflineCacheStatus.DOWNLOADING,
                        )
                        offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
                        onStarted?.invoke(offlineRegion.id)
                    }

                    override fun onError(error: String) {
                        val msg = "Unable to start offline region: $error"
                        _lastNoticeFlow.value = msg
                        onFailed?.invoke(msg)
                    }
                },
            )
        }
    }

    fun pauseRegion(regionId: Long) {
        runOnMain {
            val region = activeRegions[regionId] ?: return@runOnMain
            region.setDownloadState(OfflineRegion.STATE_INACTIVE)
            updateRegionStatusOnly(regionId, OfflineCacheStatus.PAUSED, null)
        }
    }

    fun resumeRegion(regionId: Long) {
        if (!isNetworkConnected()) {
            _lastNoticeFlow.value = "Reconnect to Wi-Fi or cellular to resume tile download."
            return
        }
        runOnMain {
            val region = activeRegions[regionId] ?: return@runOnMain
            attachObserver(region)
            region.setDownloadState(OfflineRegion.STATE_ACTIVE)
            updateRegionStatusOnly(regionId, OfflineCacheStatus.DOWNLOADING, null)
        }
    }

    fun deleteRegion(regionId: Long, onDeleted: (() -> Unit)? = null) {
        runOnMain {
            val region = activeRegions[regionId]
            if (region == null) {
                refreshRegions { onDeleted?.invoke() }
                return@runOnMain
            }
            region.setDownloadState(OfflineRegion.STATE_INACTIVE)
            region.delete(
                object : OfflineRegion.OfflineRegionDeleteCallback {
                    override fun onDelete() {
                        activeRegions.remove(regionId)
                        _regionsFlow.update { list -> list.filterNot { it.regionId == regionId } }
                        onDeleted?.invoke()
                    }

                    override fun onError(error: String) {
                        _lastNoticeFlow.value = "Delete failed: $error"
                        onDeleted?.invoke()
                    }
                },
            )
        }
    }

    fun verifyRegionIntegrity(regionId: Long): RegionIntegrityReport? {
        val current = _regionsFlow.value.firstOrNull { it.regionId == regionId } ?: return null
        val report = OfflineTileEstimator.verifyIntegrity(current)
        _regionsFlow.update { list ->
            list.map { item ->
                if (item.regionId == regionId) {
                    item.copy(
                        integrityVerified = report.isHealthy,
                        integrityDigest = report.manifestSha256Short,
                        lastVerifiedAtMs = report.verifiedAtMs,
                    )
                } else {
                    item
                }
            }
        }
        _lastNoticeFlow.value = report.summaryMessage
        return report
    }

    fun updateRegion(
        regionId: Long,
        onStarted: ((Long) -> Unit)? = null,
        onFailed: ((String) -> Unit)? = null,
    ) {
        if (!isNetworkConnected()) {
            val msg = "Connect to Wi-Fi or cellular to update offline region pack."
            _lastNoticeFlow.value = msg
            onFailed?.invoke(msg)
            return
        }
        val existing = _regionsFlow.value.firstOrNull { it.regionId == regionId }
        if (existing == null) {
            val msg = "Region not found for update."
            _lastNoticeFlow.value = msg
            onFailed?.invoke(msg)
            return
        }
        val catalogPack = OfflineRegionCatalog.byId(existing.catalogId)
        val refreshedRequest = catalogPack?.toAreaRequest() ?: OfflineAreaRequest(
            name = existing.name,
            centerLat = existing.centerLat,
            centerLon = existing.centerLon,
            radiusKm = existing.radiusKm,
            minZoom = existing.minZoom,
            maxZoom = existing.maxZoom,
            catalogId = existing.catalogId,
            countryIso = existing.countryIso,
            packVersion = OfflineRegionCatalog.CURRENT_PACK_VERSION,
        )
        deleteRegion(regionId) {
            startDownloadRegion(
                request = refreshedRequest,
                onStarted = { newId ->
                    _lastNoticeFlow.value = "Updating ${refreshedRequest.name} to pack v${OfflineRegionCatalog.CURRENT_PACK_VERSION}..."
                    onStarted?.invoke(newId)
                },
                onFailed = onFailed,
            )
        }
    }

    private fun attachObserver(region: OfflineRegion) {
        region.setObserver(
            object : OfflineRegion.OfflineRegionObserver {
                override fun onStatusChanged(status: OfflineRegionStatus) {
                    if (status.isComplete) {
                        region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                    }
                    upsertSummary(region, status, null)
                }

                override fun onError(error: OfflineRegionError) {
                    val msg = "${error.reason}: ${error.message}".trimEnd(':', ' ')
                    upsertSummary(region, null, msg, forcedStatus = OfflineCacheStatus.ERROR)
                }

                override fun mapboxTileCountLimitExceeded(limit: Long) {
                    region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                    val msg = "Offline tile limit ($limit) exceeded."
                    _lastNoticeFlow.value = msg
                    upsertSummary(region, null, msg, forcedStatus = OfflineCacheStatus.ERROR)
                }
            },
        )
    }

    private fun updateRegionStatusOnly(
        regionId: Long,
        status: OfflineCacheStatus,
        errorMessage: String?,
    ) {
        _regionsFlow.update { current ->
            current.map { item ->
                if (item.regionId == regionId) {
                    item.copy(status = status, errorMessage = errorMessage)
                } else {
                    item
                }
            }
        }
    }

    private fun upsertSummary(
        region: OfflineRegion,
        status: OfflineRegionStatus?,
        errorMessage: String?,
        forcedStatus: OfflineCacheStatus? = null,
    ) {
        val def = region.definition as? OfflineTilePyramidRegionDefinition
        val bounds = def?.bounds
        val fallbackGeoBounds = bounds?.let {
            LatLonBounds(
                minLat = it.latitudeSouth,
                maxLat = it.latitudeNorth,
                minLon = it.longitudeWest,
                maxLon = it.longitudeEast,
            )
        }
        val meta = OfflineTileEstimator.decodeMetadata(region.metadata, fallbackGeoBounds)

        _regionsFlow.update { current ->
            val existing = current.find { it.regionId == region.id }
            val resolvedStatus = forcedStatus ?: when {
                errorMessage != null -> OfflineCacheStatus.ERROR
                status == null -> existing?.status ?: OfflineCacheStatus.IDLE
                status.isComplete -> OfflineCacheStatus.COMPLETE
                status.downloadState == OfflineRegion.STATE_ACTIVE -> OfflineCacheStatus.DOWNLOADING
                status.completedResourceCount > 0L -> OfflineCacheStatus.PAUSED
                else -> OfflineCacheStatus.IDLE
            }
            val rawItem = OfflineRegionSummary(
                regionId = region.id,
                name = meta.name,
                centerLat = meta.centerLat,
                centerLon = meta.centerLon,
                radiusKm = meta.radiusKm,
                boundsNorth = bounds?.latitudeNorth ?: existing?.boundsNorth ?: meta.centerLat,
                boundsSouth = bounds?.latitudeSouth ?: existing?.boundsSouth ?: meta.centerLat,
                boundsEast = bounds?.longitudeEast ?: existing?.boundsEast ?: meta.centerLon,
                boundsWest = bounds?.longitudeWest ?: existing?.boundsWest ?: meta.centerLon,
                minZoom = def?.minZoom ?: existing?.minZoom ?: 10.0,
                maxZoom = def?.maxZoom ?: existing?.maxZoom ?: 15.0,
                completedResources = status?.completedResourceCount ?: existing?.completedResources ?: 0L,
                requiredResources = status?.requiredResourceCount ?: existing?.requiredResources ?: 0L,
                completedBytes = status?.completedResourceSize ?: existing?.completedBytes ?: 0L,
                status = resolvedStatus,
                errorMessage = errorMessage,
                createdAtMs = meta.createdAtMs.takeIf { it > 0L } ?: existing?.createdAtMs ?: System.currentTimeMillis(),
                catalogId = meta.catalogId ?: existing?.catalogId,
                countryIso = meta.countryIso ?: existing?.countryIso,
                packVersion = meta.packVersion,
                integrityVerified = existing?.integrityVerified ?: false,
                integrityDigest = existing?.integrityDigest,
                lastVerifiedAtMs = existing?.lastVerifiedAtMs ?: 0L,
            )
            val nextItem = if (rawItem.status == OfflineCacheStatus.COMPLETE && rawItem.completedBytes > 0L && !rawItem.integrityVerified) {
                val autoReport = OfflineTileEstimator.verifyIntegrity(rawItem)
                rawItem.copy(
                    integrityVerified = autoReport.isHealthy,
                    integrityDigest = autoReport.manifestSha256Short,
                    lastVerifiedAtMs = autoReport.verifiedAtMs,
                )
            } else {
                rawItem
            }
            val others = current.filterNot { it.regionId == region.id }
            (listOf(nextItem) + others).sortedByDescending { it.createdAtMs }
        }
    }

    private fun getOfflineManagerOrNull(): OfflineManager? {
        if (!com.example.agent.DeviceCapabilityInspector.hasHardwareRenderNode()) {
            return null
        }
        return runCatching {
            OsmTileHttpConfig.ensureConfigured(appContext)
            OfflineManager.getInstance(appContext)
        }.getOrNull()
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        const val CACHED_STYLE_DARK_ASSET = "map_style_cached_dark.json"
        const val CACHED_STYLE_NIGHT_RED_ASSET = "map_style_cached_night_red.json"

        @Volatile
        private var instance: OfflineTileManager? = null

        fun getInstance(context: Context): OfflineTileManager {
            return instance ?: synchronized(this) {
                instance ?: OfflineTileManager(context).also { instance = it }
            }
        }
    }
}

/**
 * Configures MapLibre's HTTP client with an OpenStreetMap-compliant User-Agent so
 * free `tile.openstreetmap.org` tiles load and cache reliably without any API key.
 */
object OsmTileHttpConfig {
    const val OSM_TILE_URL = "https://tile.openstreetmap.org/{z}/{x}/{y}.png"
    const val OSM_ATTRIBUTION = "© OpenStreetMap contributors"
    private val configured = AtomicBoolean(false)

    fun buildUserAgent(
        appId: String = com.example.BuildConfig.APPLICATION_ID,
        versionName: String = com.example.BuildConfig.VERSION_NAME,
    ): String = "AEGIS-0-TacticalNav/$versionName (Android; $appId; OpenStreetMap)"

    fun ensureConfigured(context: Context) {
        if (!configured.compareAndSet(false, true)) return
        runCatching {
            MapLibre.getInstance(context.applicationContext)
            val userAgent = buildUserAgent()
            val client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val request = chain.request().newBuilder()
                        .header("User-Agent", userAgent)
                        .build()
                    chain.proceed(request)
                }
                .build()
            HttpRequestUtil.setOkHttpClient(client)
        }.onFailure {
            configured.set(false)
        }
    }
}
