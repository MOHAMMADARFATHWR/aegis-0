package com.example.ui.components

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.NearbyPoiResult
import com.example.data.OsmTileHttpConfig
import com.example.data.RouteCoord
import com.example.data.db.TrackPointEntity
import com.example.data.db.WaypointEntity
import com.example.mesh.FieldHazardReport
import com.example.ui.screens.ActiveNavigationTarget
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconSize
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class MapOverlayHexColors(
    val userFillHex: String,
    val userHaloHex: String,
    val waypointFillHex: String,
    val poiFillHex: String,
    val trackLineHex: String,
    val targetLineHex: String,
    val targetFillHex: String,
    val routeLineHex: String,
    val routeEndpointHex: String,
)

/**
 * Pure-Kotlin GeoJSON overlay builders & Night-Red palette selector for MapLibre.
 * Kept free of GL/Context dependencies for fast JVM verification.
 */
object OfflineMapGeoJsonBuilder {
    const val SRC_USER = "aegis_user_src"
    const val LAYER_USER = "aegis_user_layer"
    const val SRC_USER_HEADING_CONE = "aegis_user_heading_cone_src"
    const val LAYER_USER_HEADING_CONE = "aegis_user_heading_cone_layer"
    const val SRC_USER_HEADING_RAY = "aegis_user_heading_ray_src"
    const val LAYER_USER_HEADING_RAY = "aegis_user_heading_ray_layer"
    const val SRC_WAYPOINTS = "aegis_wp_src"
    const val LAYER_WAYPOINTS = "aegis_wp_layer"
    const val SRC_POIS = "aegis_poi_src"
    const val LAYER_POIS = "aegis_poi_layer"
    const val SRC_TRACK = "aegis_track_src"
    const val LAYER_TRACK = "aegis_track_layer"
    const val SRC_WALKING_ROUTE = "aegis_walking_route_src"
    const val LAYER_WALKING_ROUTE = "aegis_walking_route_layer"
    const val SRC_ROUTE_ENDPOINTS = "aegis_route_endpoints_src"
    const val LAYER_ROUTE_ENDPOINTS = "aegis_route_endpoints_layer"
    const val SRC_TARGET = "aegis_target_src"
    const val LAYER_TARGET = "aegis_target_layer"
    const val SRC_TARGET_LINE = "aegis_target_line_src"
    const val LAYER_TARGET_LINE = "aegis_target_line_layer"
    const val SRC_HAZARDS = "aegis_hazards_src"
    const val LAYER_HAZARDS = "aegis_hazards_layer"

    fun overlayColors(nightRedMode: Boolean): MapOverlayHexColors {
        return if (nightRedMode) {
            MapOverlayHexColors(
                userFillHex = "#EF9A9A",
                userHaloHex = "#7F1D1D",
                waypointFillHex = "#D32F2F",
                poiFillHex = "#B71C1C",
                trackLineHex = "#D32F2F",
                targetLineHex = "#EF9A9A",
                targetFillHex = "#EF9A9A",
                routeLineHex = "#EF5350",
                routeEndpointHex = "#FFCDD2",
            )
        } else {
            MapOverlayHexColors(
                userFillHex = "#10B981",
                userHaloHex = "#050708",
                waypointFillHex = "#F59E0B",
                poiFillHex = "#38BDF8",
                trackLineHex = "#F59E0B",
                targetLineHex = "#EF4444",
                targetFillHex = "#EF4444",
                routeLineHex = "#38BDF8",
                routeEndpointHex = "#22D3EE",
            )
        }
    }

    fun buildUserGeoJson(lat: Double?, lon: Double?): String {
        val features = JSONArray()
        if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) {
            features.put(pointFeature(lon, lat))
        }
        return featureCollection(features)
    }

    fun buildUserHeadingConeGeoJson(
        lat: Double?,
        lon: Double?,
        headingDeg: Double?,
        radiusMeters: Double = 110.0,
        halfAngleDeg: Double = 24.0,
    ): String {
        val features = JSONArray()
        if (lat != null && lon != null && headingDeg != null &&
            lat in -90.0..90.0 && lon in -180.0..180.0 &&
            !headingDeg.isNaN()
        ) {
            val ring = JSONArray()
            ring.put(JSONArray().put(lon).put(lat))
            val steps = 6
            for (i in 0..steps) {
                val angle = headingDeg - halfAngleDeg + (2.0 * halfAngleDeg * i / steps)
                val (pLat, pLon) = projectPoint(lat, lon, angle, radiusMeters)
                ring.put(JSONArray().put(pLon).put(pLat))
            }
            ring.put(JSONArray().put(lon).put(lat))
            features.put(polygonFeature(ring))
        }
        return featureCollection(features)
    }

    fun buildUserHeadingRayGeoJson(
        lat: Double?,
        lon: Double?,
        headingDeg: Double?,
        lengthMeters: Double = 120.0,
    ): String {
        val features = JSONArray()
        if (lat != null && lon != null && headingDeg != null &&
            lat in -90.0..90.0 && lon in -180.0..180.0 &&
            !headingDeg.isNaN()
        ) {
            val (tipLat, tipLon) = projectPoint(lat, lon, headingDeg, lengthMeters)
            val coords = JSONArray()
                .put(JSONArray().put(lon).put(lat))
                .put(JSONArray().put(tipLon).put(tipLat))
            features.put(lineStringFeature(coords))
        }
        return featureCollection(features)
    }

    private fun projectPoint(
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

    fun buildWaypointsGeoJson(waypoints: List<WaypointEntity>): String {
        val features = JSONArray()
        waypoints.forEach { wp ->
            if (wp.lat in -90.0..90.0 && wp.lon in -180.0..180.0) {
                features.put(
                    pointFeature(wp.lon, wp.lat).apply {
                        put(
                            "properties",
                            JSONObject()
                                .put("name", wp.name)
                                .put("iconId", MapResourceCategory.WAYPOINT.mapLibreIconId),
                        )
                    },
                )
            }
        }
        return featureCollection(features)
    }

    fun buildPoisGeoJson(pois: List<NearbyPoiResult>): String {
        val features = JSONArray()
        pois.forEach { poi ->
            if (poi.lat in -90.0..90.0 && poi.lon in -180.0..180.0) {
                val category = MapResourceCategory.fromRawCategory(poi.category)
                features.put(
                    pointFeature(poi.lon, poi.lat).apply {
                        put(
                            "properties",
                            JSONObject()
                                .put("name", poi.name)
                                .put("category", poi.category)
                                .put("iconId", category.mapLibreIconId),
                        )
                    },
                )
            }
        }
        return featureCollection(features)
    }

    fun buildTrackGeoJson(trackPoints: List<TrackPointEntity>): String {
        val features = JSONArray()
        val valid = trackPoints
            .sortedBy { it.seq }
            .filter { it.lat in -90.0..90.0 && it.lon in -180.0..180.0 }
        if (valid.size >= 2) {
            val coords = JSONArray()
            valid.forEach { pt -> coords.put(JSONArray().put(pt.lon).put(pt.lat)) }
            features.put(lineStringFeature(coords))
        }
        return featureCollection(features)
    }

    fun buildTargetPointGeoJson(target: ActiveNavigationTarget?): String {
        val features = JSONArray()
        if (target != null && target.lat in -90.0..90.0 && target.lon in -180.0..180.0) {
            features.put(
                pointFeature(target.lon, target.lat).apply {
                    put("properties", JSONObject().put("label", target.label))
                },
            )
        }
        return featureCollection(features)
    }

    fun buildHazardsGeoJson(reports: List<FieldHazardReport>): String {
        val features = JSONArray()
        reports.forEach { report ->
            val lat = report.latitude ?: return@forEach
            val lon = report.longitude ?: return@forEach
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return@forEach
            features.put(pointFeature(lon, lat).apply {
                put(
                    "properties",
                    JSONObject()
                        .put("kind", report.kind.wire)
                        .put("severity", report.severity.wire)
                        .put("iconId", MapResourceCategory.HAZARD.mapLibreIconId),
                )
            })
        }
        return featureCollection(features)
    }

    fun buildTargetLineGeoJson(
        userLat: Double?,
        userLon: Double?,
        target: ActiveNavigationTarget?,
    ): String {
        val features = JSONArray()
        if (userLat != null && userLon != null && target != null &&
            userLat in -90.0..90.0 && userLon in -180.0..180.0 &&
            target.lat in -90.0..90.0 && target.lon in -180.0..180.0
        ) {
            val coords = JSONArray()
                .put(JSONArray().put(userLon).put(userLat))
                .put(JSONArray().put(target.lon).put(target.lat))
            features.put(lineStringFeature(coords))
        }
        return featureCollection(features)
    }

    fun buildWalkingRouteGeoJson(points: List<RouteCoord>): String {
        val features = JSONArray()
        val valid = points.filter { it.lat in -90.0..90.0 && it.lon in -180.0..180.0 }
        if (valid.size >= 2) {
            val coords = JSONArray()
            valid.forEach { pt -> coords.put(JSONArray().put(pt.lon).put(pt.lat)) }
            features.put(lineStringFeature(coords))
        }
        return featureCollection(features)
    }

    fun buildRouteEndpointsGeoJson(
        start: RouteCoord?,
        end: RouteCoord?,
    ): String {
        val features = JSONArray()
        if (start != null && start.lat in -90.0..90.0 && start.lon in -180.0..180.0) {
            features.put(
                pointFeature(start.lon, start.lat).apply {
                    put("properties", JSONObject().put("role", "start").put("label", start.label ?: "A"))
                },
            )
        }
        if (end != null && end.lat in -90.0..90.0 && end.lon in -180.0..180.0) {
            features.put(
                pointFeature(end.lon, end.lat).apply {
                    put("properties", JSONObject().put("role", "end").put("label", end.label ?: "B"))
                },
            )
        }
        return featureCollection(features)
    }

    private fun pointFeature(lon: Double, lat: Double): JSONObject {
        return JSONObject().apply {
            put("type", "Feature")
            put(
                "geometry",
                JSONObject().apply {
                    put("type", "Point")
                    put("coordinates", JSONArray().put(lon).put(lat))
                },
            )
        }
    }

    private fun lineStringFeature(coords: JSONArray): JSONObject {
        return JSONObject().apply {
            put("type", "Feature")
            put(
                "geometry",
                JSONObject().apply {
                    put("type", "LineString")
                    put("coordinates", coords)
                },
            )
        }
    }

    private fun polygonFeature(ring: JSONArray): JSONObject {
        return JSONObject().apply {
            put("type", "Feature")
            put(
                "geometry",
                JSONObject().apply {
                    put("type", "Polygon")
                    put("coordinates", JSONArray().put(ring))
                },
            )
        }
    }

    private fun featureCollection(features: JSONArray): String {
        return JSONObject().apply {
            put("type", "FeatureCollection")
            put("features", features)
        }.toString()
    }
}

object OfflineMapCameraPolicy {
    const val DEFAULT_TRACKING_ZOOM = 15.0
    const val MIN_CONTINUOUS_FOLLOW_ZOOM = 12.0

    fun shouldAnimateCamera(
        followUserLocation: Boolean,
        hasCenteredOnFix: Boolean,
        recenterRequested: Boolean,
        lastTrackedCoords: Pair<Double, Double>?,
        userLat: Double?,
        userLon: Double?,
    ): Boolean {
        if (userLat == null || userLon == null) return false
        if (userLat !in -90.0..90.0 || userLon !in -180.0..180.0) return false
        if (recenterRequested) return true
        if (!hasCenteredOnFix) return true
        if (!followUserLocation) return false
        return lastTrackedCoords == null ||
            lastTrackedCoords.first != userLat ||
            lastTrackedCoords.second != userLon
    }

    fun resolveTrackingZoom(
        currentZoom: Double,
        isRecenterOrInitial: Boolean,
    ): Double {
        return if (isRecenterOrInitial) {
            currentZoom.coerceAtLeast(DEFAULT_TRACKING_ZOOM)
        } else if (currentZoom < MIN_CONTINUOUS_FOLLOW_ZOOM) {
            DEFAULT_TRACKING_ZOOM
        } else {
            currentZoom
        }
    }

    fun shouldRotateCameraBearing(
        rotateMapWithHeading: Boolean,
        currentCameraBearing: Double,
        userHeadingDeg: Double?,
    ): Double? {
        if (!rotateMapWithHeading) {
            return if (angularDelta(currentCameraBearing, 0.0) > 2.0) 0.0 else null
        }
        val target = userHeadingDeg ?: return null
        if (target.isNaN()) return null
        val normTarget = ((target % 360.0) + 360.0) % 360.0
        return if (angularDelta(currentCameraBearing, normTarget) > 2.5) normTarget else null
    }

    private fun angularDelta(aDeg: Double, bDeg: Double): Double {
        return kotlin.math.abs(((aDeg - bDeg + 540.0) % 360.0) - 180.0)
    }
}

/**
 * Lifecycle-managed MapLibre [MapView] Compose wrapper for local offline `.pmtiles` vector maps.
 *
 * - Strictly offline: loads local PMTiles URLs (`pmtiles://file:///...`) or cached tile areas via style JSON.
 * - Handles full Compose lifecycle + `ComponentCallbacks2.onLowMemory` + safe single-destroy cleanup.
 * - Tracks live GNSS coordinates in real time while [followUserLocation] is true, and pauses follow
 *   automatically when the user pans/drags manually (`REASON_API_GESTURE`).
 * - Renders live GNSS position, live accelerometer/magnetometer orientation beam, track breadcrumbs,
 *   R-Tree POIs, waypoints, and active target vector line.
 */
@Composable
fun OfflineVectorMapView(
    styleJson: String,
    nightRedMode: Boolean,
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
    onMapUnavailable: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    var mapInitError by remember { mutableStateOf<String?>(null) }

    val gles3Supported = remember(context) {
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val reqGlEs = am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
            reqGlEs == 0 || reqGlEs >= 0x30000
        }.getOrDefault(true)
    }

    val renderNodeAvailable = remember {
        com.example.agent.DeviceCapabilityInspector.hasHardwareRenderNode()
    }

    val mapLibreReady = remember(context, gles3Supported, renderNodeAvailable) {
        if (!gles3Supported || !renderNodeAvailable) {
            mapInitError = "Hardware GPU render node unavailable; switched to tactical compass grid."
            false
        } else {
            runCatching {
                OsmTileHttpConfig.ensureConfigured(context.applicationContext)
                MapLibre.getInstance(context.applicationContext)
                true
            }.onFailure { err ->
                mapInitError = err.message ?: "Offline map engine unavailable on this device."
            }.getOrDefault(false)
        }
    }

    val mapView = remember(mapLibreReady) {
        if (!mapLibreReady) {
            null
        } else {
            runCatching {
                // Use TextureView mode inside Compose AndroidView to prevent SurfaceView/EGL
                // window conflicts and rendernode crashes on software-GLES emulators.
                val options = MapLibreMapOptions.createFromAttributes(context).textureMode(true)
                MapView(context, options).apply { onCreate(null) }
            }.onFailure { err ->
                mapInitError = err.message ?: "Unable to initialize MapView surface."
            }.getOrNull()
        }
    }

    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyleJson by remember { mutableStateOf<String?>(null) }
    var mapLoadError by remember { mutableStateOf<String?>(null) }
    var hasCenteredOnFix by remember { mutableStateOf(false) }
    var lastTrackedLatLon by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var handledRecenterTrigger by remember { mutableIntStateOf(0) }
    var handledZoomSequence by remember { mutableIntStateOf(0) }
    var handledFocusSequence by remember { mutableIntStateOf(0) }

    val latestLongPress by rememberUpdatedState(onLongPressLatLon)
    val latestMapTap by rememberUpdatedState(onMapTapLatLon)
    val latestCameraCenter by rememberUpdatedState(onCameraCenterChanged)
    val latestFollowUser by rememberUpdatedState(followUserLocation)
    val latestOnFollowChanged by rememberUpdatedState(onFollowUserLocationChanged)
    val latestOnMapUnavailable by rememberUpdatedState(onMapUnavailable)

    if (mapView == null) {
        LaunchedEffect(Unit) {
            latestOnMapUnavailable()
        }
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colors.surfaceBase)
                .padding(24.dp)
                .testTag("offline_vector_map_view"),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .clip(AegisShapes.CardHero)
                    .background(colors.surfaceContainerLow)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.CardHero)
                    .padding(16.dp),
            ) {
                Text(
                    text = mapInitError ?: "Map renderer unavailable on this hardware. Compass, coordinates, and waypoints remain active.",
                    style = type.label,
                    color = colors.textSecondary,
                )
            }
        }
        return
    }

    DisposableEffect(lifecycleOwner, mapView, context) {
        var started = false
        var resumed = false
        var destroyed = false

        val lowMemCallback = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() {
                if (!destroyed) runCatching { mapView.onLowMemory() }
            }
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW && !destroyed) {
                    runCatching { mapView.onLowMemory() }
                }
            }
        }
        runCatching { context.applicationContext.registerComponentCallbacks(lowMemCallback) }

        fun moveToStarted() {
            if (!started && !destroyed) {
                runCatching { mapView.onStart() }
                started = true
            }
        }

        fun moveToResumed() {
            moveToStarted()
            if (!resumed && !destroyed) {
                runCatching { mapView.onResume() }
                resumed = true
            }
        }

        fun moveToPaused() {
            if (resumed && !destroyed) {
                runCatching { mapView.onPause() }
                resumed = false
            }
        }

        fun moveToStopped() {
            moveToPaused()
            if (started && !destroyed) {
                runCatching { mapView.onStop() }
                started = false
            }
        }

        when (lifecycleOwner.lifecycle.currentState) {
            Lifecycle.State.STARTED -> moveToStarted()
            Lifecycle.State.RESUMED -> moveToResumed()
            else -> Unit
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> moveToStarted()
                Lifecycle.Event.ON_RESUME -> moveToResumed()
                Lifecycle.Event.ON_PAUSE -> moveToPaused()
                Lifecycle.Event.ON_STOP -> moveToStopped()
                Lifecycle.Event.ON_DESTROY -> {
                    moveToStopped()
                    if (!destroyed) {
                        runCatching { mapView.onDestroy() }
                        destroyed = true
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { context.applicationContext.unregisterComponentCallbacks(lowMemCallback) }
            moveToStopped()
            if (!destroyed) {
                runCatching { mapView.onDestroy() }
                destroyed = true
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().testTag("offline_vector_map_view")) {
        AndroidView(
            factory = {
                mapView.apply {
                    runCatching {
                        addOnDidFailLoadingMapListener { reason ->
                            mapLoadError = reason.ifBlank { "Unable to load local PMTiles vector archive." }
                        }
                        getMapAsync { map ->
                            runCatching {
                                mapRef = map
                                map.uiSettings.apply {
                                    isCompassEnabled = false
                                    isLogoEnabled = false
                                    isAttributionEnabled = false
                                    isRotateGesturesEnabled = true
                                    isZoomGesturesEnabled = true
                                    isScrollGesturesEnabled = true
                                }
                                map.addOnCameraMoveStartedListener { reason ->
                                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE && latestFollowUser) {
                                        latestOnFollowChanged(false)
                                    }
                                }
                                map.addOnCameraIdleListener {
                                    map.cameraPosition.target?.let { target ->
                                        latestCameraCenter(target.latitude, target.longitude)
                                    }
                                }
                                map.addOnMapClickListener { latLng ->
                                    val handler = latestMapTap
                                    if (handler != null) {
                                        handler(latLng.latitude, latLng.longitude)
                                        true
                                    } else {
                                        false
                                    }
                                }
                                map.addOnMapLongClickListener { latLng ->
                                    latestLongPress(latLng.latitude, latLng.longitude)
                                    true
                                }
                                loadedStyleJson = styleJson
                                map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                                    mapLoadError = null
                                    runCatching {
                                        applyNavigationOverlays(
                                            style = style,
                                            nightRedMode = nightRedMode,
                                            userLat = userLat,
                                            userLon = userLon,
                                            userHeadingDeg = userHeadingDeg,
                                            waypoints = waypoints,
                                            trackPoints = trackPoints,
                                            nearbyPois = nearbyPois,
                                            fieldHazards = fieldHazards,
                                            activeTarget = activeTarget,
                                            walkingRoutePoints = walkingRoutePoints,
                                            routeStart = routeStart,
                                            routeEnd = routeEnd,
                                        )
                                    }
                                }
                                val initialLat = userLat ?: activeTarget?.lat ?: waypoints.firstOrNull()?.lat
                                val initialLon = userLon ?: activeTarget?.lon ?: waypoints.firstOrNull()?.lon
                                if (initialLat != null && initialLon != null) {
                                    if (userLat != null && userLon != null) {
                                        hasCenteredOnFix = true
                                        lastTrackedLatLon = userLat to userLon
                                    }
                                    val cameraBuilder = CameraPosition.Builder()
                                        .target(LatLng(initialLat, initialLon))
                                        .zoom(OfflineMapCameraPolicy.DEFAULT_TRACKING_ZOOM)
                                    if (rotateMapWithHeading && userHeadingDeg != null) {
                                        cameraBuilder.bearing(userHeadingDeg)
                                    }
                                    map.cameraPosition = cameraBuilder.build()
                                }
                            }.onFailure { err ->
                                mapLoadError = err.message ?: "Unable to configure offline map."
                            }
                        }
                    }.onFailure { err ->
                        mapLoadError = err.message ?: "Unable to bind offline map renderer."
                    }
                }
            },
            update = {
                val map = mapRef ?: return@AndroidView
                runCatching {
                    if (loadedStyleJson != styleJson) {
                        loadedStyleJson = styleJson
                        map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                            mapLoadError = null
                            runCatching {
                                applyNavigationOverlays(
                                    style = style,
                                    nightRedMode = nightRedMode,
                                    userLat = userLat,
                                    userLon = userLon,
                                    userHeadingDeg = userHeadingDeg,
                                    waypoints = waypoints,
                                    trackPoints = trackPoints,
                                    nearbyPois = nearbyPois,
                                    fieldHazards = fieldHazards,
                                    activeTarget = activeTarget,
                                    walkingRoutePoints = walkingRoutePoints,
                                    routeStart = routeStart,
                                    routeEnd = routeEnd,
                                )
                            }
                        }
                    } else {
                        map.getStyle { style ->
                            if (style.isFullyLoaded) {
                                runCatching {
                                    applyNavigationOverlays(
                                        style = style,
                                        nightRedMode = nightRedMode,
                                        userLat = userLat,
                                        userLon = userLon,
                                        userHeadingDeg = userHeadingDeg,
                                        waypoints = waypoints,
                                        trackPoints = trackPoints,
                                        nearbyPois = nearbyPois,
                                        fieldHazards = fieldHazards,
                                        activeTarget = activeTarget,
                                        walkingRoutePoints = walkingRoutePoints,
                                        routeStart = routeStart,
                                        routeEnd = routeEnd,
                                    )
                                }
                            }
                        }
                    }

                    val recenterRequested = recenterTrigger > handledRecenterTrigger
                    if (recenterRequested) {
                        handledRecenterTrigger = recenterTrigger
                    }

                    if (
                        userLat != null &&
                        userLon != null &&
                        OfflineMapCameraPolicy.shouldAnimateCamera(
                            followUserLocation = followUserLocation,
                            hasCenteredOnFix = hasCenteredOnFix,
                            recenterRequested = recenterRequested,
                            lastTrackedCoords = lastTrackedLatLon,
                            userLat = userLat,
                            userLon = userLon,
                        )
                    ) {
                        val isInitialOrRecenter = recenterRequested || !hasCenteredOnFix
                        hasCenteredOnFix = true
                        lastTrackedLatLon = userLat to userLon
                        val zoom = OfflineMapCameraPolicy.resolveTrackingZoom(
                            currentZoom = map.cameraPosition.zoom,
                            isRecenterOrInitial = isInitialOrRecenter,
                        )
                        map.animateCamera(
                            CameraUpdateFactory.newLatLngZoom(LatLng(userLat, userLon), zoom),
                            if (isInitialOrRecenter) 450 else 500,
                        )
                    }

                    if (zoomDeltaSequence > handledZoomSequence && zoomDeltaAmount != 0.0) {
                        handledZoomSequence = zoomDeltaSequence
                        val nextZoom = (map.cameraPosition.zoom + zoomDeltaAmount).coerceIn(2.0, 20.0)
                        map.animateCamera(CameraUpdateFactory.zoomTo(nextZoom))
                    }

                    if (focusTargetSequence > handledFocusSequence && focusLat != null && focusLon != null) {
                        handledFocusSequence = focusTargetSequence
                        map.animateCamera(
                            CameraUpdateFactory.newLatLngZoom(LatLng(focusLat, focusLon), 13.0),
                            550,
                        )
                    }

                    val nextBearing = OfflineMapCameraPolicy.shouldRotateCameraBearing(
                        rotateMapWithHeading = rotateMapWithHeading,
                        currentCameraBearing = map.cameraPosition.bearing,
                        userHeadingDeg = userHeadingDeg,
                    )
                    if (nextBearing != null) {
                        val rotatedPos = CameraPosition.Builder(map.cameraPosition)
                            .bearing(nextBearing)
                            .build()
                        map.animateCamera(CameraUpdateFactory.newCameraPosition(rotatedPos), 200)
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        mapLoadError?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 68.dp, start = 16.dp, end = 16.dp)
                    .clip(AegisShapes.Pill)
                    .background(colors.errorTint)
                    .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Pill)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("map_load_error_banner"),
            ) {
                Text(
                    text = "Offline map style notice: $msg",
                    style = type.log,
                    color = colors.error,
                )
            }
        }
    }
}

private fun applyNavigationOverlays(
    style: Style,
    nightRedMode: Boolean,
    userLat: Double?,
    userLon: Double?,
    userHeadingDeg: Double?,
    waypoints: List<WaypointEntity>,
    trackPoints: List<TrackPointEntity>,
    nearbyPois: List<NearbyPoiResult>,
    fieldHazards: List<FieldHazardReport>,
    activeTarget: ActiveNavigationTarget?,
    walkingRoutePoints: List<RouteCoord>,
    routeStart: RouteCoord?,
    routeEnd: RouteCoord?,
) {
    val palette = OfflineMapGeoJsonBuilder.overlayColors(nightRedMode)

    // Register distinct per-category marker bitmaps into the active MapLibre style
    MapResourceCategory.entries.forEach { category ->
        runCatching {
            style.addImage(
                category.mapLibreIconId,
                MapLibreResourceBitmapFactory.createMarkerBitmap(category, nightRedMode),
            )
        }
    }

    upsertSymbolOverlay(
        style = style,
        sourceId = OfflineMapGeoJsonBuilder.SRC_HAZARDS,
        layerId = OfflineMapGeoJsonBuilder.LAYER_HAZARDS,
        geoJson = OfflineMapGeoJsonBuilder.buildHazardsGeoJson(fieldHazards),
        iconScale = 0.72f,
    )

    upsertLineOverlay(
        style = style,
        sourceId = OfflineMapGeoJsonBuilder.SRC_TRACK,
        layerId = OfflineMapGeoJsonBuilder.LAYER_TRACK,
        geoJson = OfflineMapGeoJsonBuilder.buildTrackGeoJson(trackPoints),
        colorHex = palette.trackLineHex,
        widthPx = 3f,
        dashed = false,
    )

    upsertLineOverlay(
        style = style,
        sourceId = OfflineMapGeoJsonBuilder.SRC_TARGET_LINE,
        layerId = OfflineMapGeoJsonBuilder.LAYER_TARGET_LINE,
        geoJson = if (walkingRoutePoints.size >= 2) {
            OfflineMapGeoJsonBuilder.buildWalkingRouteGeoJson(emptyList())
        } else {
            OfflineMapGeoJsonBuilder.buildTargetLineGeoJson(userLat, userLon, activeTarget)
        },
        colorHex = palette.targetLineHex,
        widthPx = 2.5f,
        dashed = true,
    )

    upsertSymbolOverlay(
        style = style,
        sourceId = OfflineMapGeoJsonBuilder.SRC_POIS,
        layerId = OfflineMapGeoJsonBuilder.LAYER_POIS,
        geoJson = OfflineMapGeoJsonBuilder.buildPoisGeoJson(nearbyPois),
        iconScale = 0.68f,
    )

    upsertSymbolOverlay(
        style = style,
        sourceId = OfflineMapGeoJsonBuilder.SRC_WAYPOINTS,
        layerId = OfflineMapGeoJsonBuilder.LAYER_WAYPOINTS,
        geoJson = OfflineMapGeoJsonBuilder.buildWaypointsGeoJson(waypoints),
        iconScale = 0.72f,
    )

    upsertLineOverlay(
        style = style,
        sourceId = OfflineMapGeoJsonBuilder.SRC_WALKING_ROUTE,
        layerId = OfflineMapGeoJsonBuilder.LAYER_WALKING_ROUTE,
        geoJson = OfflineMapGeoJsonBuilder.buildWalkingRouteGeoJson(walkingRoutePoints),
        colorHex = palette.routeLineHex,
        widthPx = 4.5f,
        dashed = false,
    )

    upsertCircleOverlay(
        style = style,
        sourceId = OfflineMapGeoJsonBuilder.SRC_ROUTE_ENDPOINTS,
        layerId = OfflineMapGeoJsonBuilder.LAYER_ROUTE_ENDPOINTS,
        geoJson = OfflineMapGeoJsonBuilder.buildRouteEndpointsGeoJson(routeStart, routeEnd),
        fillHex = palette.routeEndpointHex,
        radiusPx = 8f,
        strokeHex = palette.userHaloHex,
        strokeWidthPx = 2f,
    )

    upsertCircleOverlay(
        style = style,
        sourceId = OfflineMapGeoJsonBuilder.SRC_TARGET,
        layerId = OfflineMapGeoJsonBuilder.LAYER_TARGET,
        geoJson = OfflineMapGeoJsonBuilder.buildTargetPointGeoJson(activeTarget),
        fillHex = palette.targetFillHex,
        radiusPx = 8f,
        strokeHex = palette.userHaloHex,
        strokeWidthPx = 2f,
    )

    upsertFillOverlay(
        style = style,
        sourceId = OfflineMapGeoJsonBuilder.SRC_USER_HEADING_CONE,
        layerId = OfflineMapGeoJsonBuilder.LAYER_USER_HEADING_CONE,
        geoJson = OfflineMapGeoJsonBuilder.buildUserHeadingConeGeoJson(userLat, userLon, userHeadingDeg),
        fillHex = palette.userFillHex,
        opacity = 0.28f,
    )

    upsertLineOverlay(
        style = style,
        sourceId = OfflineMapGeoJsonBuilder.SRC_USER_HEADING_RAY,
        layerId = OfflineMapGeoJsonBuilder.LAYER_USER_HEADING_RAY,
        geoJson = OfflineMapGeoJsonBuilder.buildUserHeadingRayGeoJson(userLat, userLon, userHeadingDeg),
        colorHex = palette.userFillHex,
        widthPx = 2.5f,
        dashed = false,
    )

    upsertCircleOverlay(
        style = style,
        sourceId = OfflineMapGeoJsonBuilder.SRC_USER,
        layerId = OfflineMapGeoJsonBuilder.LAYER_USER,
        geoJson = OfflineMapGeoJsonBuilder.buildUserGeoJson(userLat, userLon),
        fillHex = palette.userFillHex,
        radiusPx = 7.5f,
        strokeHex = palette.userHaloHex,
        strokeWidthPx = 2f,
    )
}

private fun upsertFillOverlay(
    style: Style,
    sourceId: String,
    layerId: String,
    geoJson: String,
    fillHex: String,
    opacity: Float,
) {
    val existing = style.getSourceAs<GeoJsonSource>(sourceId)
    if (existing != null) {
        existing.setGeoJson(geoJson)
        (style.getLayer(layerId) as? FillLayer)?.setProperties(
            fillColor(fillHex),
            fillOpacity(opacity),
        )
    } else {
        style.addSource(GeoJsonSource(sourceId, geoJson))
        style.addLayer(
            FillLayer(layerId, sourceId).withProperties(
                fillColor(fillHex),
                fillOpacity(opacity),
            ),
        )
    }
}

private fun upsertSymbolOverlay(
    style: Style,
    sourceId: String,
    layerId: String,
    geoJson: String,
    iconScale: Float,
) {
    val existing = style.getSourceAs<GeoJsonSource>(sourceId)
    if (existing != null) {
        existing.setGeoJson(geoJson)
        (style.getLayer(layerId) as? SymbolLayer)?.setProperties(
            iconSize(iconScale),
        )
    } else {
        style.addSource(GeoJsonSource(sourceId, geoJson))
        style.addLayer(
            SymbolLayer(layerId, sourceId).withProperties(
                iconImage(Expression.get("iconId")),
                iconSize(iconScale),
                iconAllowOverlap(true),
                iconIgnorePlacement(true),
            ),
        )
    }
}

private fun upsertCircleOverlay(
    style: Style,
    sourceId: String,
    layerId: String,
    geoJson: String,
    fillHex: String,
    radiusPx: Float,
    strokeHex: String,
    strokeWidthPx: Float,
) {
    val existing = style.getSourceAs<GeoJsonSource>(sourceId)
    if (existing != null) {
        existing.setGeoJson(geoJson)
        (style.getLayer(layerId) as? CircleLayer)?.setProperties(
            circleColor(fillHex),
            circleStrokeColor(strokeHex),
        )
    } else {
        style.addSource(GeoJsonSource(sourceId, geoJson))
        style.addLayer(
            CircleLayer(layerId, sourceId).withProperties(
                circleRadius(radiusPx),
                circleColor(fillHex),
                circleStrokeColor(strokeHex),
                circleStrokeWidth(strokeWidthPx),
            ),
        )
    }
}

private fun upsertLineOverlay(
    style: Style,
    sourceId: String,
    layerId: String,
    geoJson: String,
    colorHex: String,
    widthPx: Float,
    dashed: Boolean,
) {
    val existing = style.getSourceAs<GeoJsonSource>(sourceId)
    if (existing != null) {
        existing.setGeoJson(geoJson)
        (style.getLayer(layerId) as? LineLayer)?.setProperties(
            lineColor(colorHex),
        )
    } else {
        style.addSource(GeoJsonSource(sourceId, geoJson))
        val layer = if (dashed) {
            LineLayer(layerId, sourceId).withProperties(
                lineColor(colorHex),
                lineWidth(widthPx),
                lineDasharray(arrayOf(2f, 2f)),
            )
        } else {
            LineLayer(layerId, sourceId).withProperties(
                lineColor(colorHex),
                lineWidth(widthPx),
            )
        }
        style.addLayer(layer)
    }
}
