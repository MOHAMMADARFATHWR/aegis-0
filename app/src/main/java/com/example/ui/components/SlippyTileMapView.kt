package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.NearbyPoiResult
import com.example.data.OsmTileHttpConfig
import com.example.data.RouteCoord
import com.example.data.db.TrackPointEntity
import com.example.data.db.WaypointEntity
import com.example.mesh.FieldHazardReport
import com.example.ui.screens.ActiveNavigationTarget
import com.example.ui.theme.AegisTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Collections
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.tan

data class SlippyTileCoord(val z: Int, val x: Int, val y: Int) {
    val key: String get() = "$z/$x/$y"
}

/**
 * Pure-Kotlin Web Mercator (EPSG:3857) projection & slippy tile coordinate helpers.
 * Enables deterministic JVM verification without Android Bitmap or OpenGL dependencies.
 */
object SlippyMapProjection {
    const val TILE_SIZE_PX = 256.0
    const val MAX_LAT = 85.05112878
    const val MIN_ZOOM = 2.0
    const val MAX_ZOOM = 18.0

    fun clampLat(lat: Double): Double = lat.coerceIn(-MAX_LAT, MAX_LAT)

    fun wrapLon(lon: Double): Double {
        var wrapped = ((lon + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
        if (wrapped == -180.0 && lon > 0.0) wrapped = 180.0
        return wrapped
    }

    /** World pixel coordinates at fractional zoom level [zoom]. */
    fun latLonToWorldPx(lat: Double, lon: Double, zoom: Double): Pair<Double, Double> {
        val clampedLat = clampLat(lat)
        val scale = TILE_SIZE_PX * 2.0.pow(zoom)
        val x = (wrapLon(lon) + 180.0) / 360.0 * scale
        val latRad = Math.toRadians(clampedLat)
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * scale
        return x to y
    }

    /** Inverse Web Mercator from world pixel coordinates at [zoom] back to (lat, lon). */
    fun worldPxToLatLon(worldX: Double, worldY: Double, zoom: Double): Pair<Double, Double> {
        val scale = TILE_SIZE_PX * 2.0.pow(zoom)
        val lon = wrapLon((worldX / scale) * 360.0 - 180.0)
        val n = PI - 2.0 * PI * (worldY / scale)
        val lat = clampLat(Math.toDegrees(atan(sinh(n))))
        return lat to lon
    }

    /** Projects a geographic coordinate to screen-space offset, honoring map rotation around viewport center. */
    fun latLonToScreen(
        lat: Double,
        lon: Double,
        centerLat: Double,
        centerLon: Double,
        zoom: Double,
        viewportWidth: Float,
        viewportHeight: Float,
        bearingDeg: Double = 0.0,
    ): Offset {
        val (cx, cy) = latLonToWorldPx(centerLat, centerLon, zoom)
        val (px, py) = latLonToWorldPx(lat, lon, zoom)
        var dx = (px - cx).toFloat()
        var dy = (py - cy).toFloat()
        if (bearingDeg != 0.0) {
            val rad = Math.toRadians(-bearingDeg)
            val cosR = cos(rad).toFloat()
            val sinR = sin(rad).toFloat()
            val rx = dx * cosR - dy * sinR
            val ry = dx * sinR + dy * cosR
            dx = rx
            dy = ry
        }
        return Offset(viewportWidth / 2f + dx, viewportHeight / 2f + dy)
    }

    /** Inverse screen pixel to geographic (lat, lon), honoring map rotation around viewport center. */
    fun screenToLatLon(
        screenOffset: Offset,
        centerLat: Double,
        centerLon: Double,
        zoom: Double,
        viewportWidth: Float,
        viewportHeight: Float,
        bearingDeg: Double = 0.0,
    ): Pair<Double, Double> {
        val (cx, cy) = latLonToWorldPx(centerLat, centerLon, zoom)
        var dx = (screenOffset.x - viewportWidth / 2f).toDouble()
        var dy = (screenOffset.y - viewportHeight / 2f).toDouble()
        if (bearingDeg != 0.0) {
            val rad = Math.toRadians(bearingDeg)
            val cosR = cos(rad)
            val sinR = sin(rad)
            val rx = dx * cosR - dy * sinR
            val ry = dx * sinR + dy * cosR
            dx = rx
            dy = ry
        }
        return worldPxToLatLon(cx + dx, cy + dy, zoom)
    }

    /** Computes visible integer tile coordinates covering the viewport (with a 1-tile margin for rotation/panning). */
    fun visibleTiles(
        centerLat: Double,
        centerLon: Double,
        zoom: Double,
        viewportWidth: Float,
        viewportHeight: Float,
    ): List<SlippyTileCoord> {
        if (viewportWidth <= 0f || viewportHeight <= 0f) return emptyList()
        val tileZoom = floor(zoom).toInt().coerceIn(MIN_ZOOM.toInt(), MAX_ZOOM.toInt())
        val tileScaleFactor = 2.0.pow(zoom - tileZoom)
        val renderedTilePx = TILE_SIZE_PX * tileScaleFactor
        val (centerWorldX, centerWorldY) = latLonToWorldPx(centerLat, centerLon, tileZoom.toDouble())
        val halfW = (viewportWidth / 2.0) / tileScaleFactor
        val halfH = (viewportHeight / 2.0) / tileScaleFactor
        val maxIndex = (1 shl tileZoom) - 1

        val minTileX = floor((centerWorldX - halfW) / TILE_SIZE_PX).toInt() - 1
        val maxTileX = ceil((centerWorldX + halfW) / TILE_SIZE_PX).toInt() + 1
        val minTileY = (floor((centerWorldY - halfH) / TILE_SIZE_PX).toInt() - 1).coerceIn(0, maxIndex)
        val maxTileY = (ceil((centerWorldY + halfH) / TILE_SIZE_PX).toInt() + 1).coerceIn(0, maxIndex)

        if (renderedTilePx <= 0.0) return emptyList()
        val n = 1 shl tileZoom
        val result = ArrayList<SlippyTileCoord>(((maxTileX - minTileX + 1) * (maxTileY - minTileY + 1)).coerceIn(0, 128))
        for (ty in minTileY..maxTileY) {
            for (tx in minTileX..maxTileX) {
                val wrappedX = ((tx % n) + n) % n
                result.add(SlippyTileCoord(tileZoom, wrappedX, ty))
            }
        }
        return result
    }

    fun projectPoint(
        lat: Double,
        lon: Double,
        bearingDeg: Double,
        distanceMeters: Double,
    ): Pair<Double, Double> {
        val radBearing = Math.toRadians(((bearingDeg % 360.0) + 360.0) % 360.0)
        val angularDist = distanceMeters / 6_371_000.0
        val lat1 = Math.toRadians(lat)
        val lon1 = Math.toRadians(lon)
        val lat2 = asin(
            (sin(lat1) * cos(angularDist) + cos(lat1) * sin(angularDist) * cos(radBearing)).coerceIn(-1.0, 1.0),
        )
        val lon2 = lon1 + atan2(
            sin(radBearing) * sin(angularDist) * cos(lat1),
            cos(angularDist) - sin(lat1) * sin(lat2),
        )
        val degLat = Math.toDegrees(lat2).coerceIn(-89.9, 89.9)
        val degLon = ((Math.toDegrees(lon2) + 540.0) % 360.0) - 180.0
        return degLat to degLon
    }
}

/**
 * Thread-safe memory + disk cache for OpenStreetMap raster tiles (`tile.openstreetmap.org`).
 * Works offline once tiles are cached and requires zero OpenGL / Mesa EGL render nodes.
 */
object OsmSlippyTileCache {
    private val memoryCache = object : LruCache<String, Bitmap>(20 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    private val inFlight: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    private val httpClient: OkHttpClient by lazy {
        val userAgent = OsmTileHttpConfig.buildUserAgent()
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", userAgent)
                    .build()
                chain.proceed(req)
            }
            .build()
    }

    fun getMemoryTile(coord: SlippyTileCoord): Bitmap? = memoryCache.get(coord.key)

    private fun diskTileFile(context: Context, coord: SlippyTileCoord): File {
        val dir = File(context.cacheDir, "aegis_osm_tiles/${coord.z}/${coord.x}")
        return File(dir, "${coord.y}.png")
    }

    suspend fun loadOrFetchTile(
        context: Context,
        coord: SlippyTileCoord,
        allowNetwork: Boolean,
    ): Bitmap? {
        memoryCache.get(coord.key)?.let { return it }
        if (!inFlight.add(coord.key)) return null

        return try {
            withContext(Dispatchers.IO) {
                val file = diskTileFile(context, coord)
                if (file.exists() && file.length() > 0L) {
                    val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
                    if (decoded != null) {
                        memoryCache.put(coord.key, decoded)
                        return@withContext decoded
                    }
                }
                if (!allowNetwork) return@withContext null

                val url = "https://tile.openstreetmap.org/${coord.z}/${coord.x}/${coord.y}.png"
                val bytes = runCatching {
                    val req = Request.Builder().url(url).get().build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) resp.body?.bytes() else null
                    }
                }.getOrNull() ?: return@withContext null

                val bitmap = runCatching {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull() ?: return@withContext null

                runCatching {
                    file.parentFile?.mkdirs()
                    file.writeBytes(bytes)
                }
                memoryCache.put(coord.key, bitmap)
                bitmap
            }
        } finally {
            inFlight.remove(coord.key)
        }
    }
}

/**
 * Software-safe, 60fps Jetpack Compose interactive OpenStreetMap slippy tile map.
 *
 * Used automatically whenever MapLibre native GL is unavailable (such as software-GLES /
 * container emulators without `/dev/dri/renderD128`) so users ALWAYS get a real interactive map
 * with roads, landmarks, pinch-to-zoom, pan, waypoints, POIs, walking routes, and heading cone
 * instead of a compass-only fallback.
 */
@Composable
fun SlippyTileMapView(
    nightRedMode: Boolean,
    allowNetwork: Boolean,
    userLat: Double?,
    userLon: Double?,
    userHeadingDeg: Double? = null,
    rotateMapWithHeading: Boolean = false,
    waypoints: List<WaypointEntity>,
    trackPoints: List<TrackPointEntity>,
    nearbyPois: List<NearbyPoiResult> = emptyList(),
    fieldHazards: List<FieldHazardReport> = emptyList(),
    activeTarget: ActiveNavigationTarget? = null,
    walkingRoutePoints: List<RouteCoord> = emptyList(),
    routeStart: RouteCoord? = null,
    routeEnd: RouteCoord? = null,
    followUserLocation: Boolean = true,
    onFollowUserLocationChanged: (Boolean) -> Unit = {},
    recenterTrigger: Int = 0,
    zoomDeltaSequence: Int = 0,
    zoomDeltaAmount: Double = 0.0,
    focusTargetSequence: Int = 0,
    focusLat: Double? = null,
    focusLon: Double? = null,
    onCameraCenterChanged: (Double, Double) -> Unit = { _, _ -> },
    onMapTapLatLon: ((Double, Double) -> Unit)? = null,
    onLongPressLatLon: (Double, Double) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = AegisTheme.colors
    val scope = rememberCoroutineScope()

    val defaultLat = userLat ?: activeTarget?.lat ?: waypoints.firstOrNull()?.lat ?: 39.23726
    val defaultLon = userLon ?: activeTarget?.lon ?: waypoints.firstOrNull()?.lon ?: -123.15003

    var centerLat by remember { mutableDoubleStateOf(defaultLat) }
    var centerLon by remember { mutableDoubleStateOf(defaultLon) }
    var zoom by remember { mutableDoubleStateOf(14.5) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var tileRevision by remember { mutableIntStateOf(0) }
    var hasCenteredOnFix by remember { mutableStateOf(userLat != null && userLon != null) }
    var handledRecenter by remember { mutableIntStateOf(recenterTrigger) }
    var handledZoomSeq by remember { mutableIntStateOf(zoomDeltaSequence) }
    var handledFocusSeq by remember { mutableIntStateOf(focusTargetSequence) }

    val latestFollow by rememberUpdatedState(followUserLocation)
    val latestOnFollowChanged by rememberUpdatedState(onFollowUserLocationChanged)
    val latestOnCameraCenter by rememberUpdatedState(onCameraCenterChanged)
    val latestOnMapTap by rememberUpdatedState(onMapTapLatLon)
    val latestOnLongPress by rememberUpdatedState(onLongPressLatLon)

    val effectiveBearing = if (rotateMapWithHeading && userHeadingDeg != null && userHeadingDeg.isFinite()) {
        ((userHeadingDeg % 360.0) + 360.0) % 360.0
    } else {
        0.0
    }

    // Follow live GNSS updates or initial fix
    LaunchedEffect(userLat, userLon, followUserLocation) {
        if (userLat != null && userLon != null && userLat in -90.0..90.0 && userLon in -180.0..180.0) {
            if (!hasCenteredOnFix || followUserLocation) {
                hasCenteredOnFix = true
                centerLat = userLat
                centerLon = userLon
                latestOnCameraCenter(userLat, userLon)
            }
        }
    }

    // Recenter button trigger
    LaunchedEffect(recenterTrigger) {
        if (recenterTrigger > handledRecenter) {
            handledRecenter = recenterTrigger
            if (userLat != null && userLon != null) {
                centerLat = userLat
                centerLon = userLon
                if (zoom < 14.5) zoom = 15.0
                latestOnCameraCenter(userLat, userLon)
            }
        }
    }

    // Zoom +/- buttons from Tools drawer
    LaunchedEffect(zoomDeltaSequence) {
        if (zoomDeltaSequence > handledZoomSeq && zoomDeltaAmount != 0.0) {
            handledZoomSeq = zoomDeltaSequence
            zoom = (zoom + zoomDeltaAmount).coerceIn(SlippyMapProjection.MIN_ZOOM, SlippyMapProjection.MAX_ZOOM)
        }
    }

    // Focus cached region trigger
    LaunchedEffect(focusTargetSequence) {
        if (focusTargetSequence > handledFocusSeq && focusLat != null && focusLon != null) {
            handledFocusSeq = focusTargetSequence
            centerLat = focusLat
            centerLon = focusLon
            zoom = 13.0
            latestOnCameraCenter(focusLat, focusLon)
        }
    }

    val visibleTiles = remember(centerLat, centerLon, zoom, viewportSize) {
        SlippyMapProjection.visibleTiles(
            centerLat = centerLat,
            centerLon = centerLon,
            zoom = zoom,
            viewportWidth = viewportSize.width.toFloat(),
            viewportHeight = viewportSize.height.toFloat(),
        )
    }

    // Trigger asynchronous tile fetches for any uncached visible tiles
    LaunchedEffect(visibleTiles, allowNetwork) {
        visibleTiles.forEach { tile ->
            if (OsmSlippyTileCache.getMemoryTile(tile) == null) {
                scope.launch {
                    val loaded = OsmSlippyTileCache.loadOrFetchTile(context, tile, allowNetwork)
                    if (loaded != null) {
                        tileRevision++
                    }
                }
            }
        }
    }

    // Crisp natural OpenStreetMap cartography dimmed slightly for dark-HUD readability
    // (matching map_style_cached_dark.json), and inverted high-contrast dark Night-Red
    // cartography in Night-Red mode so land stays deep obsidian while roads, water,
    // contours, and labels glow clearly without red washout (luminance <= #EF9A9A).
    val tileColorFilter = remember(nightRedMode) {
        if (nightRedMode) {
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -0.50f, -0.40f, -0.14f, 0f, 264f,
                        -0.18f, -0.14f, -0.05f, 0f, 92f,
                        -0.18f, -0.14f, -0.05f, 0f, 92f,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ),
            )
        } else {
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        0.84f, 0f, 0f, 0f, -8f,
                        0f, 0.85f, 0f, 0f, -8f,
                        0f, 0f, 0.88f, 0f, -4f,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ),
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (nightRedMode) colors.surfaceBase else Color(0xFF0A1118))
            .onSizeChanged { viewportSize = it }
            // Pan & pinch-to-zoom handler
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var gestureMoved = false
                    do {
                        val event = awaitPointerEvent()
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        val pressedCount = event.changes.count { it.pressed }
                        if (zoomChange != 1f || (panChange != Offset.Zero && (pressedCount > 1 || panChange.getDistance() > 2.5f))) {
                            gestureMoved = true
                            if (latestFollow && panChange.getDistance() > 3f) {
                                latestOnFollowChanged(false)
                            }
                            if (zoomChange != 1f && zoomChange.isFinite() && zoomChange > 0f) {
                                val deltaZ = ln(zoomChange.toDouble()) / ln(2.0)
                                zoom = (zoom + deltaZ).coerceIn(SlippyMapProjection.MIN_ZOOM, SlippyMapProjection.MAX_ZOOM)
                            }
                            if (panChange != Offset.Zero) {
                                val (cx, cy) = SlippyMapProjection.latLonToWorldPx(centerLat, centerLon, zoom)
                                var dx = -panChange.x.toDouble()
                                var dy = -panChange.y.toDouble()
                                if (effectiveBearing != 0.0) {
                                    val rad = Math.toRadians(effectiveBearing)
                                    val cosR = cos(rad)
                                    val sinR = sin(rad)
                                    val rx = dx * cosR - dy * sinR
                                    val ry = dx * sinR + dy * cosR
                                    dx = rx
                                    dy = ry
                                }
                                val (nextLat, nextLon) = SlippyMapProjection.worldPxToLatLon(cx + dx, cy + dy, zoom)
                                centerLat = nextLat
                                centerLon = nextLon
                            }
                            event.changes.forEach { change ->
                                if (change.positionChanged()) change.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    if (gestureMoved) {
                        latestOnCameraCenter(centerLat, centerLon)
                    }
                }
            }
            // Tap, double-tap zoom, and long-press drop waypoint
            .pointerInput(centerLat, centerLon, zoom, effectiveBearing, viewportSize) {
                detectTapGestures(
                    onTap = { tapOffset ->
                        val handler = latestOnMapTap ?: return@detectTapGestures
                        if (viewportSize.width > 0 && viewportSize.height > 0) {
                            val (lat, lon) = SlippyMapProjection.screenToLatLon(
                                screenOffset = tapOffset,
                                centerLat = centerLat,
                                centerLon = centerLon,
                                zoom = zoom,
                                viewportWidth = viewportSize.width.toFloat(),
                                viewportHeight = viewportSize.height.toFloat(),
                                bearingDeg = effectiveBearing,
                            )
                            handler(lat, lon)
                        }
                    },
                    onDoubleTap = { tapOffset ->
                        if (viewportSize.width > 0 && viewportSize.height > 0) {
                            val (lat, lon) = SlippyMapProjection.screenToLatLon(
                                screenOffset = tapOffset,
                                centerLat = centerLat,
                                centerLon = centerLon,
                                zoom = zoom,
                                viewportWidth = viewportSize.width.toFloat(),
                                viewportHeight = viewportSize.height.toFloat(),
                                bearingDeg = effectiveBearing,
                            )
                            centerLat = lat
                            centerLon = lon
                            zoom = (zoom + 1.0).coerceIn(SlippyMapProjection.MIN_ZOOM, SlippyMapProjection.MAX_ZOOM)
                            latestOnFollowChanged(false)
                            latestOnCameraCenter(lat, lon)
                        }
                    },
                    onLongPress = { pressOffset ->
                        if (viewportSize.width > 0 && viewportSize.height > 0) {
                            val (lat, lon) = SlippyMapProjection.screenToLatLon(
                                screenOffset = pressOffset,
                                centerLat = centerLat,
                                centerLon = centerLon,
                                zoom = zoom,
                                viewportWidth = viewportSize.width.toFloat(),
                                viewportHeight = viewportSize.height.toFloat(),
                                bearingDeg = effectiveBearing,
                            )
                            latestOnLongPress(lat, lon)
                        }
                    },
                )
            }
            .testTag("slippy_tile_map_view"),
    ) {
        // Read tileRevision inside Canvas so recomposition redraws freshly fetched tiles
        val rev = tileRevision
        Canvas(modifier = Modifier.fillMaxSize()) {
            @Suppress("UNUSED_EXPRESSION")
            rev
            if (size.width <= 0f || size.height <= 0f) return@Canvas

            val w = size.width
            val h = size.height
            val cxScreen = w / 2f
            val cyScreen = h / 2f

            // Subtle dark cartographic grid underneath tiles while loading or offline
            val gridStep = 48.dp.toPx()
            val gridColor = colors.outlineSubtle.copy(alpha = 0.25f)
            var gx = 0f
            while (gx < w) {
                drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                gx += gridStep
            }
            var gy = 0f
            while (gy < h) {
                drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
                gy += gridStep
            }

            // 1. Draw OSM Raster Tiles (rotated if Heading-Up is active)
            val tileZoom = floor(zoom).toInt().coerceIn(SlippyMapProjection.MIN_ZOOM.toInt(), SlippyMapProjection.MAX_ZOOM.toInt())
            val scaleFactor = 2.0.pow(zoom - tileZoom)
            val tileDrawPx = (SlippyMapProjection.TILE_SIZE_PX * scaleFactor).roundToInt().coerceAtLeast(1)
            val (centerWorldX, centerWorldY) = SlippyMapProjection.latLonToWorldPx(centerLat, centerLon, tileZoom.toDouble())
            val n = 1 shl tileZoom
            val minTx = floor((centerWorldX - (w / 2.0) / scaleFactor) / SlippyMapProjection.TILE_SIZE_PX).toInt() - 1
            val maxTx = ceil((centerWorldX + (w / 2.0) / scaleFactor) / SlippyMapProjection.TILE_SIZE_PX).toInt() + 1
            val minTy = (floor((centerWorldY - (h / 2.0) / scaleFactor) / SlippyMapProjection.TILE_SIZE_PX).toInt() - 1)
                .coerceIn(0, n - 1)
            val maxTy = (ceil((centerWorldY + (h / 2.0) / scaleFactor) / SlippyMapProjection.TILE_SIZE_PX).toInt() + 1)
                .coerceIn(0, n - 1)

            rotate(degrees = -effectiveBearing.toFloat(), pivot = Offset(cxScreen, cyScreen)) {
                for (ty in minTy..maxTy) {
                    for (tx in minTx..maxTx) {
                        val wrappedX = ((tx % n) + n) % n
                        val bitmap = OsmSlippyTileCache.getMemoryTile(SlippyTileCoord(tileZoom, wrappedX, ty))
                        if (bitmap != null && !bitmap.isRecycled) {
                            val left = (cxScreen + (tx * SlippyMapProjection.TILE_SIZE_PX - centerWorldX) * scaleFactor).roundToInt()
                            val top = (cyScreen + (ty * SlippyMapProjection.TILE_SIZE_PX - centerWorldY) * scaleFactor).roundToInt()
                            drawImage(
                                image = bitmap.asImageBitmap(),
                                dstOffset = IntOffset(left, top),
                                dstSize = IntSize(tileDrawPx + 1, tileDrawPx + 1),
                                colorFilter = tileColorFilter,
                            )
                        }
                    }
                }
            }

            fun toScreen(lat: Double, lon: Double): Offset = SlippyMapProjection.latLonToScreen(
                lat = lat,
                lon = lon,
                centerLat = centerLat,
                centerLon = centerLon,
                zoom = zoom,
                viewportWidth = w,
                viewportHeight = h,
                bearingDeg = effectiveBearing,
            )

            // 2. Recorded GPS track polyline
            val sortedTrack = trackPoints.sortedBy { it.seq }
            if (sortedTrack.size >= 2) {
                val trackPath = Path()
                sortedTrack.forEachIndexed { idx, pt ->
                    val p = toScreen(pt.lat, pt.lon)
                    if (idx == 0) trackPath.moveTo(p.x, p.y) else trackPath.lineTo(p.x, p.y)
                }
                drawPath(
                    path = trackPath,
                    color = colors.primary,
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            // 3. Walking route polyline (A*)
            if (walkingRoutePoints.size >= 2) {
                val routePath = Path()
                walkingRoutePoints.forEachIndexed { idx, pt ->
                    val p = toScreen(pt.lat, pt.lon)
                    if (idx == 0) routePath.moveTo(p.x, p.y) else routePath.lineTo(p.x, p.y)
                }
                val routeColor = if (nightRedMode) Color(0xFFEF5350) else Color(0xFF38BDF8)
                drawPath(
                    path = routePath,
                    color = colors.surfaceBase.copy(alpha = 0.7f),
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawPath(
                    path = routePath,
                    color = routeColor,
                    style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            } else if (activeTarget != null && userLat != null && userLon != null) {
                // Dashed geodesic target bearing line when no walking route
                drawLine(
                    color = colors.error,
                    start = toScreen(userLat, userLon),
                    end = toScreen(activeTarget.lat, activeTarget.lon),
                    strokeWidth = 2.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)),
                )
            }

            // 4. Nearby POIs — distinct shape, color & glyph per resource category
            nearbyPois.forEach { poi ->
                val p = toScreen(poi.lat, poi.lon)
                if (p.x in -32f..(w + 32f) && p.y in -32f..(h + 32f)) {
                    drawMapResourceMarker(
                        center = p,
                        category = MapResourceCategory.fromRawCategory(poi.category),
                        nightRedMode = nightRedMode,
                    )
                }
            }

            // 5. Saved Waypoints — tactical amber map pin
            waypoints.forEach { wp ->
                val p = toScreen(wp.lat, wp.lon)
                if (p.x in -32f..(w + 32f) && p.y in -32f..(h + 32f)) {
                    drawMapResourceMarker(
                        center = p,
                        category = MapResourceCategory.WAYPOINT,
                        nightRedMode = nightRedMode,
                        scale = 1.05f,
                    )
                }
            }

            // 6. Field Hazard Reports — warning triangle with exclamation mark
            val hazardColor = MapResourceCategory.HAZARD.fillColor(nightRedMode)
            fieldHazards.forEach { hazard ->
                val lat = hazard.latitude ?: return@forEach
                val lon = hazard.longitude ?: return@forEach
                val p = toScreen(lat, lon)
                if (p.x in -36f..(w + 36f) && p.y in -36f..(h + 36f)) {
                    drawCircle(hazardColor.copy(alpha = 0.24f), radius = 16.dp.toPx(), center = p)
                    drawMapResourceMarker(
                        center = p,
                        category = MapResourceCategory.HAZARD,
                        nightRedMode = nightRedMode,
                        scale = 1.05f,
                    )
                }
            }

            // 7. Route Endpoints (A / B)
            val endpointColor = if (nightRedMode) Color(0xFFFFCDD2) else Color(0xFF22D3EE)
            listOfNotNull(routeStart, routeEnd).forEach { ep ->
                val p = toScreen(ep.lat, ep.lon)
                drawCircle(colors.surfaceBase, radius = 9.5.dp.toPx(), center = p)
                drawCircle(endpointColor, radius = 7.dp.toPx(), center = p)
            }

            // 8. Active Navigation Target Marker
            activeTarget?.let { target ->
                val p = toScreen(target.lat, target.lon)
                drawCircle(colors.error.copy(alpha = 0.25f), radius = 16.dp.toPx(), center = p)
                drawCircle(colors.surfaceBase, radius = 9.5.dp.toPx(), center = p)
                drawCircle(colors.error, radius = 7.dp.toPx(), center = p)
            }

            // 9. Live User Location Dot + Directional Heading Cone
            if (userLat != null && userLon != null) {
                val userDotColor = if (nightRedMode) Color(0xFFEF9A9A) else colors.secondary
                val userScreen = toScreen(userLat, userLon)
                if (userHeadingDeg != null && userHeadingDeg.isFinite()) {
                    val conePath = Path().apply {
                        moveTo(userScreen.x, userScreen.y)
                        val steps = 8
                        val halfAngle = 24.0
                        val radiusM = (120.0 * 2.0.pow((15.0 - zoom).coerceIn(-2.0, 5.0)))
                        for (i in 0..steps) {
                            val angle = userHeadingDeg - halfAngle + (2.0 * halfAngle * i / steps)
                            val (pLat, pLon) = SlippyMapProjection.projectPoint(userLat, userLon, angle, radiusM)
                            val pt = toScreen(pLat, pLon)
                            lineTo(pt.x, pt.y)
                        }
                        close()
                    }
                    drawPath(conePath, color = userDotColor.copy(alpha = 0.28f))
                    val (tipLat, tipLon) = SlippyMapProjection.projectPoint(
                        userLat,
                        userLon,
                        userHeadingDeg,
                        130.0 * 2.0.pow((15.0 - zoom).coerceIn(-2.0, 5.0)),
                    )
                    drawLine(
                        color = userDotColor.copy(alpha = 0.90f),
                        start = userScreen,
                        end = toScreen(tipLat, tipLon),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(userDotColor.copy(alpha = 0.28f), radius = 18.dp.toPx(), center = userScreen)
                drawCircle(colors.surfaceBase, radius = 9.5.dp.toPx(), center = userScreen)
                drawCircle(userDotColor, radius = 7.2.dp.toPx(), center = userScreen)
            }
        }
    }
}
