package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.NearbyPoiResult
import com.example.data.OfflineCacheStatus
import com.example.data.OfflineGraphStats
import com.example.data.OfflineRegionSummary
import com.example.data.OsmTileHttpConfig
import com.example.data.PmTilesValidation
import com.example.data.RouteCoord
import com.example.data.WalkingRoute
import com.example.data.db.TrackPointEntity
import com.example.data.db.WaypointEntity
import com.example.mesh.FieldHazardReport
import com.example.hal.CoordinateFormat
import com.example.hal.GeoMath
import com.example.ui.components.CompassRingOverlay
import com.example.ui.components.FloatingDockReservedHeight
import com.example.ui.components.OfflineVectorMapView
import com.example.ui.state.TelemetryMode
import com.example.ui.state.TelemetrySnapshot
import com.example.ui.theme.AegisMotion
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import com.example.ui.theme.AegisUnitFormat

data class ActiveNavigationTarget(
    val label: String,
    val lat: Double,
    val lon: Double,
    val isBacktrack: Boolean = false,
)

data class NavUiState(
    val telemetry: TelemetrySnapshot = TelemetrySnapshot(),
    val coordinateFormat: CoordinateFormat = CoordinateFormat.DD,
    val pmTilesValidation: PmTilesValidation = PmTilesValidation.Invalid("No PMTiles pack"),
    val styleJson: String? = null,
    val isRecordingTrack: Boolean = false,
    val isBacktracking: Boolean = false,
    val trackPoints: List<TrackPointEntity> = emptyList(),
    val waypoints: List<WaypointEntity> = emptyList(),
    val searchQuery: String = "",
    val selectedCategory: String? = null,
    val nearbyPois: List<NearbyPoiResult> = emptyList(),
    val activeTarget: ActiveNavigationTarget? = null,
    val compassDeclinationDeg: Float? = null,
    val compassDeclinationUnknown: Boolean = true,
    val trueNorth: Boolean = true,
    val walkingSpeedMps: Float = 1.3f,
    val isLoadingPois: Boolean = false,
    val poiErrorMessage: String? = null,
    val followUserLocation: Boolean = true,
    val cachedStyleJson: String? = null,
    val cachedRegions: List<OfflineRegionSummary> = emptyList(),
    val isMapNetworkOnline: Boolean = false,
    val tileCacheNotice: String? = null,
    val showOfflineTileManager: Boolean = false,
    val focusRegionSeq: Int = 0,
    val focusRegionLat: Double? = null,
    val focusRegionLon: Double? = null,
    val mapCenterLat: Double? = null,
    val mapCenterLon: Double? = null,
    val rotateMapWithHeading: Boolean = false,
    val routeStart: RouteCoord? = null,
    val routeEnd: RouteCoord? = null,
    val walkingRoute: WalkingRoute? = null,
    val isCalculatingRoute: Boolean = false,
    val routeStatusMessage: String? = null,
    val isPickRoutePointsMode: Boolean = false,
    val offlineGraphStats: OfflineGraphStats = OfflineGraphStats(),
    val fieldHazards: List<FieldHazardReport> = emptyList(),
)

private val NAV_CATEGORIES = listOf(
    null to "All",
    "water" to "Water",
    "hospital" to "Hospital",
    "shelter" to "Shelter",
    "ham_repeater" to "Ham RPT",
    "pharmacy" to "Pharmacy",
    "waypoints" to "Waypoints",
)

private val CUSTOM_POI_CATEGORIES = listOf(
    "water" to "Water",
    "hospital" to "Hospital",
    "shelter" to "Shelter",
    "ham_repeater" to "Ham RPT",
    "pharmacy" to "Pharmacy",
)

@Composable
fun NavScreen(
    navState: NavUiState,
    nightRedMode: Boolean,
    useImperialUnits: Boolean = false,
    dockVisible: Boolean,
    onBackToCommand: () -> Unit,
    onToggleTrueMagnetic: () -> Unit,
    onCycleCoordinateFormat: () -> Unit,
    onToggleTrackRecording: () -> Unit,
    onStartBacktrack: () -> Unit,
    onStopNavigation: () -> Unit,
    onSelectCategory: (String?) -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onNavigateToTarget: (ActiveNavigationTarget) -> Unit,
    onDropWaypoint: (name: String, note: String?, lat: Double, lon: Double) -> Unit,
    onOpenProvisioning: () -> Unit,
    onAddCustomPoi: (name: String, category: String, lat: Double, lon: Double, note: String?) -> Unit = { _, _, _, _, _ -> },
    onSetFollowUserLocation: (Boolean) -> Unit = {},
    onToggleMapHeadingUp: () -> Unit = {},
    onOpenOfflineTiles: () -> Unit = {},
    onMapCameraCenterChanged: (Double, Double) -> Unit = { _, _ -> },
    onLocationPermissionGranted: () -> Unit = {},
    onToggleRoutePickMode: () -> Unit = {},
    onPickRoutePoint: (Double, Double) -> Unit = { _, _ -> },
    onSetRouteStart: (Double, Double, String?) -> Unit = { _, _, _ -> },
    onSetRouteEnd: (Double, Double, String?) -> Unit = { _, _, _ -> },
    onClearWalkingRoute: () -> Unit = {},
    onExportGpx: () -> String = { "" },
    onImportGpx: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler {
        when {
            navState.isPickRoutePointsMode -> onToggleRoutePickMode()
            navState.activeTarget != null || navState.walkingRoute != null -> onStopNavigation()
            else -> onBackToCommand()
        }
    }

    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val reducedMotion = AegisTheme.reducedMotion
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val nearbyRouteHazards = remember(navState.walkingRoute, navState.fieldHazards) {
        val points = navState.walkingRoute?.points.orEmpty()
        navState.fieldHazards.filter { hazard ->
            val lat = hazard.latitude ?: return@filter false
            val lon = hazard.longitude ?: return@filter false
            points.any { point -> GeoMath.haversineDistanceMeters(lat, lon, point.lat, point.lon) <= 300.0 }
        }
    }

    var sheetExpanded by remember { mutableStateOf(false) }
    var toolsExpanded by remember { mutableStateOf(false) }
    var recenterTrigger by remember { mutableIntStateOf(0) }
    var zoomDeltaSeq by remember { mutableIntStateOf(0) }
    var zoomDeltaAmount by remember { mutableDoubleStateOf(0.0) }
    var pendingWaypointCoords by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var pendingSaveCategory by remember { mutableStateOf<String?>(null) }
    var gpxNotice by remember { mutableStateOf<String?>(null) }

    val exportGpxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/gpx+xml"),
    ) { uri ->
        if (uri != null) {
            val xml = onExportGpx()
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(xml.toByteArray(Charsets.UTF_8))
                }
            }.isSuccess
            gpxNotice = if (ok) "Exported GPX successfully." else "Failed to write GPX file."
        }
    }

    val importGpxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val xml = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (xml != null) {
                onImportGpx(xml)
                gpxNotice = "Imported GPX waypoints."
            } else {
                gpxNotice = "Unable to read GPX document."
            }
        }
    }

    val fineLocationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) onLocationPermissionGranted()
    }

    val userLat = navState.telemetry.latitude
    val userLon = navState.telemetry.longitude

    val targetMetrics = remember(navState.activeTarget, userLat, userLon) {
        val target = navState.activeTarget
        if (target != null && userLat != null && userLon != null) {
            GeoMath.geodesicDistanceAndBearing(userLat, userLon, target.lat, target.lon)
        } else {
            null
        }
    }

    val usableCachedCount = remember(navState.cachedRegions) {
        navState.cachedRegions.count { it.isUsableOffline }
    }
    val downloadingTilesCount = remember(navState.cachedRegions) {
        navState.cachedRegions.count { it.status == OfflineCacheStatus.DOWNLOADING }
    }
    val activeMapStyleJson = remember(
        navState.pmTilesValidation,
        navState.styleJson,
        navState.cachedStyleJson,
        navState.isMapNetworkOnline,
        usableCachedCount,
    ) {
        when {
            navState.pmTilesValidation is PmTilesValidation.Valid && navState.styleJson != null ->
                navState.styleJson
            (navState.isMapNetworkOnline || usableCachedCount > 0) && navState.cachedStyleJson != null ->
                navState.cachedStyleJson
            else -> null
        }
    }

    var mapRendererUnavailable by remember(activeMapStyleJson) { mutableStateOf(false) }
    val showVectorMap = activeMapStyleJson != null && !mapRendererUnavailable

    val hasActiveTools = navState.isRecordingTrack ||
        navState.isPickRoutePointsMode ||
        navState.walkingRoute != null ||
        downloadingTilesCount > 0

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase)
            .testTag("nav_screen"),
    ) {
        // 1. Full-bleed MapLibre PMTiles / Cached-Region canvas OR Compass-only tactical grid fallback
        if (showVectorMap && activeMapStyleJson != null) {
            OfflineVectorMapView(
                styleJson = activeMapStyleJson,
                nightRedMode = nightRedMode,
                userLat = userLat,
                userLon = userLon,
                userHeadingDeg = navState.telemetry.headingDeg,
                rotateMapWithHeading = navState.rotateMapWithHeading,
                waypoints = navState.waypoints,
                trackPoints = navState.trackPoints,
                nearbyPois = navState.nearbyPois,
                fieldHazards = navState.fieldHazards,
                activeTarget = navState.activeTarget,
                walkingRoutePoints = navState.walkingRoute?.points.orEmpty(),
                routeStart = navState.routeStart,
                routeEnd = navState.routeEnd,
                followUserLocation = navState.followUserLocation,
                onFollowUserLocationChanged = onSetFollowUserLocation,
                recenterTrigger = recenterTrigger,
                zoomDeltaSequence = zoomDeltaSeq,
                zoomDeltaAmount = zoomDeltaAmount,
                focusTargetSequence = navState.focusRegionSeq,
                focusLat = navState.focusRegionLat,
                focusLon = navState.focusRegionLon,
                onCameraCenterChanged = onMapCameraCenterChanged,
                onMapTapLatLon = if (navState.isPickRoutePointsMode) onPickRoutePoint else null,
                onLongPressLatLon = { lat, lon -> pendingWaypointCoords = lat to lon },
                onMapUnavailable = { mapRendererUnavailable = true },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            CompassGridFallbackCanvas(
                userLat = userLat,
                userLon = userLon,
                waypoints = navState.waypoints,
                trackPoints = navState.trackPoints,
                nearbyPois = navState.nearbyPois,
                activeTarget = navState.activeTarget,
                walkingRoutePoints = navState.walkingRoute?.points.orEmpty(),
                routeStart = navState.routeStart,
                routeEnd = navState.routeEnd,
                onLongPressDropHere = {
                    val lat = userLat ?: 0.0
                    val lon = userLon ?: 0.0
                    pendingWaypointCoords = lat to lon
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // 2. Centered Compass Dial in compass-only fallback mode
        if (!showVectorMap) {
            CompassRingOverlay(
                headingDeg = navState.telemetry.headingDeg,
                trueNorth = navState.trueNorth,
                declinationDeg = navState.compassDeclinationDeg,
                declinationUnknown = navState.compassDeclinationUnknown,
                calibrationNeeded = navState.telemetry.compassCalNeeded,
                targetBearingDeg = targetMetrics?.second,
                onToggleTrueMagnetic = onToggleTrueMagnetic,
                compact = false,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 148.dp),
            )
        }

        // 3. Collision-Free Top HUD Row (Left Coordinates + Compass | Right Collapsible Tool Rail)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            // Left HUD Column — flex-weighted so it NEVER collides with the right tool rail
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val formattedCoord = if (userLat != null && userLon != null) {
                    GeoMath.formatCoordinate(userLat, userLon, navState.coordinateFormat)
                } else {
                    "NO GNSS FIX"
                }

                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(AegisShapes.Capsule)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    colors.surfaceElevated.copy(alpha = 0.92f),
                                    colors.surfaceBase.copy(alpha = 0.90f),
                                ),
                            ),
                        )
                        .border(AegisShapes.BorderWidth, colors.outlineHighlight, AegisShapes.Capsule)
                        .clickable { onCycleCoordinateFormat() }
                        .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                        .testTag("coord_format_switcher"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = navState.coordinateFormat.shortLabel,
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = colors.primary,
                        maxLines = 1,
                    )
                    Text(
                        text = formattedCoord,
                        style = type.log,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    IconButton(
                        onClick = { clipboard.setText(AnnotatedString(formattedCoord)) },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copy coordinates",
                            tint = colors.primary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }

                if (navState.fieldHazards.isNotEmpty()) {
                    Text(
                        text = "⚠ ${navState.fieldHazards.size} RECENT MESH HAZARDS • MAP OVERLAY",
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = colors.warning,
                        modifier = Modifier
                            .clip(AegisShapes.Pill)
                            .background(colors.surfaceBase.copy(alpha = 0.92f))
                            .border(AegisShapes.BorderWidth, colors.warning.copy(alpha = 0.6f), AegisShapes.Pill)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
                if (nearbyRouteHazards.isNotEmpty()) {
                    Text(
                        text = "ROUTE WARNING • ${nearbyRouteHazards.size} REPORTED HAZARD(S) WITHIN 300 M • VERIFY LOCALLY",
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = colors.error,
                        modifier = Modifier
                            .clip(AegisShapes.Pill)
                            .background(colors.errorTint.copy(alpha = 0.95f))
                            .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Pill)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }

                if (navState.telemetry.mode == TelemetryMode.PERMISSION_DENIED) {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(AegisShapes.Capsule)
                            .background(colors.errorTint.copy(alpha = 0.94f))
                            .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Capsule)
                            .clickable {
                                val hasFine = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (!hasFine) {
                                    fineLocationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                                } else {
                                    val intent = Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null),
                                    )
                                    runCatching { context.startActivity(intent) }
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("nav_permission_fix"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Filled.GpsOff, contentDescription = null, tint = colors.error, modifier = Modifier.size(15.dp))
                        Text(
                            text = "Location denied • Tap to grant",
                            style = type.log.copy(fontWeight = FontWeight.Bold),
                            color = colors.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else if (navState.pmTilesValidation is PmTilesValidation.Invalid) {
                    val pillText = when {
                        usableCachedCount > 0 -> "OSM Offline • $usableCachedCount area${if (usableCachedCount == 1) "" else "s"}"
                        navState.isMapNetworkOnline -> "OSM Online • Tap to cache"
                        else -> "Compass Grid • Cache tiles"
                    }
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(AegisShapes.Capsule)
                            .background(colors.surfaceContainerHigh.copy(alpha = 0.92f))
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Capsule)
                            .clickable {
                                if (usableCachedCount > 0 || navState.isMapNetworkOnline) {
                                    onOpenOfflineTiles()
                                } else {
                                    onOpenProvisioning()
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("nav_missing_tiles_pill"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (usableCachedCount > 0) colors.secondary else colors.primary),
                        )
                        Text(
                            text = pillText,
                            style = type.log.copy(fontWeight = FontWeight.SemiBold),
                            color = if (usableCachedCount > 0) colors.secondary else colors.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (navState.isPickRoutePointsMode) {
                    Row(
                        modifier = Modifier
                            .clip(AegisShapes.Capsule)
                            .background(colors.surfaceContainerHigh.copy(alpha = 0.96f))
                            .border(AegisShapes.BorderWidth, colors.secondary, AegisShapes.Capsule)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("nav_route_pick_banner"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Filled.AltRoute, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(15.dp))
                        Text(
                            text = if (navState.routeStart == null) "Tap Start (A)" else "Tap Dest (B)",
                            style = type.log.copy(fontWeight = FontWeight.Bold),
                            color = colors.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        IconButton(
                            onClick = onToggleRoutePickMode,
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel point selection", tint = colors.textSecondary, modifier = Modifier.size(15.dp))
                        }
                    }
                }

                if (activeMapStyleJson != null) {
                    CompassRingOverlay(
                        headingDeg = navState.telemetry.headingDeg,
                        trueNorth = navState.trueNorth,
                        declinationDeg = navState.compassDeclinationDeg,
                        declinationUnknown = navState.compassDeclinationUnknown,
                        calibrationNeeded = navState.telemetry.compassCalNeeded,
                        targetBearingDeg = targetMetrics?.second,
                        onToggleTrueMagnetic = onToggleTrueMagnetic,
                        compact = true,
                        rotateMapWithHeading = navState.rotateMapWithHeading,
                        onToggleMapHeadingUp = onToggleMapHeadingUp,
                    )

                    if (navState.pmTilesValidation is PmTilesValidation.Invalid) {
                        Box(
                            modifier = Modifier
                                .clip(AegisShapes.Capsule)
                                .background(colors.surfaceBase.copy(alpha = 0.78f))
                                .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Capsule)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                .testTag("osm_attribution_badge"),
                        ) {
                            Text(
                                text = OsmTileHttpConfig.OSM_ATTRIBUTION,
                                style = type.log,
                                color = colors.textSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Right HUD Column — Collapsible Tactical Tool Rail
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NavActionButton(
                    icon = Icons.Filled.MyLocation,
                    label = if (navState.followUserLocation) "Follow" else "Center",
                    active = navState.followUserLocation,
                    activeColor = colors.secondary,
                    testTag = "nav_recenter_button",
                    onClick = {
                        onSetFollowUserLocation(true)
                        recenterTrigger++
                    },
                )

                // Collapsible Map Tools Drawer Toggle
                Row(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)
                        .clip(if (toolsExpanded) AegisShapes.MorphedActive else AegisShapes.Capsule)
                        .background(
                            if (toolsExpanded) colors.primaryTint
                            else colors.surfaceElevated.copy(alpha = 0.92f),
                        )
                        .border(
                            AegisShapes.BorderWidth,
                            if (toolsExpanded || hasActiveTools) colors.primary else colors.outlineHighlight,
                            if (toolsExpanded) AegisShapes.MorphedActive else AegisShapes.Capsule,
                        )
                        .clickable { toolsExpanded = !toolsExpanded }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("nav_tools_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (toolsExpanded) Icons.Filled.Close else Icons.Filled.Tune,
                        contentDescription = if (toolsExpanded) "Close map tools" else "Open map tools",
                        tint = if (toolsExpanded || hasActiveTools) colors.primary else colors.textPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (toolsExpanded) "Hide" else "Tools",
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = if (toolsExpanded || hasActiveTools) colors.primary else colors.textPrimary,
                    )
                    if (hasActiveTools && !toolsExpanded) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (navState.isRecordingTrack) colors.error else colors.secondary),
                        )
                    }
                }

                if (navState.isRecordingTrack && !toolsExpanded) {
                    Row(
                        modifier = Modifier
                            .clip(AegisShapes.Capsule)
                            .background(colors.errorTint.copy(alpha = 0.94f))
                            .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Capsule)
                            .clickable(onClick = onToggleTrackRecording)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Filled.FiberManualRecord, contentDescription = null, tint = colors.error, modifier = Modifier.size(12.dp))
                        Text("REC", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.error)
                    }
                }

                AnimatedVisibility(
                    visible = toolsExpanded,
                    enter = if (reducedMotion) fadeIn() else expandVertically(AegisMotion.spatialSpring(false)) + fadeIn(),
                    exit = if (reducedMotion) fadeOut() else shrinkVertically(AegisMotion.snappySpring(false)) + fadeOut(),
                ) {
                    Column(
                        modifier = Modifier
                            .clip(AegisShapes.BentoTile)
                            .background(colors.surfaceElevated.copy(alpha = 0.95f))
                            .border(AegisShapes.BorderWidth, colors.outlineHighlight, AegisShapes.BentoTile)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.End,
                    ) {
                        NavActionButton(
                            icon = Icons.Filled.Download,
                            label = when {
                                downloadingTilesCount > 0 -> "Caching…"
                                usableCachedCount > 0 -> "Tiles ($usableCachedCount)"
                                else -> "Tiles"
                            },
                            active = downloadingTilesCount > 0,
                            activeColor = colors.primary,
                            testTag = "nav_offline_tiles_button",
                            onClick = onOpenOfflineTiles,
                        )
                        NavActionButton(
                            icon = Icons.Filled.AltRoute,
                            label = if (navState.isPickRoutePointsMode) "Tap A→B" else "Walk A→B",
                            active = navState.isPickRoutePointsMode || navState.walkingRoute != null,
                            activeColor = colors.secondary,
                            testTag = "nav_route_mode_button",
                            onClick = onToggleRoutePickMode,
                        )
                        if (activeMapStyleJson != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                NavActionButton(
                                    icon = Icons.Filled.Add,
                                    label = "+",
                                    active = false,
                                    testTag = "nav_zoom_in_button",
                                    onClick = {
                                        zoomDeltaAmount = 1.0
                                        zoomDeltaSeq++
                                    },
                                )
                                NavActionButton(
                                    icon = Icons.Filled.Remove,
                                    label = "-",
                                    active = false,
                                    testTag = "nav_zoom_out_button",
                                    onClick = {
                                        zoomDeltaAmount = -1.0
                                        zoomDeltaSeq++
                                    },
                                )
                            }
                        }
                        NavActionButton(
                            icon = Icons.Filled.FiberManualRecord,
                            label = if (navState.isRecordingTrack) "REC ON" else "REC",
                            active = navState.isRecordingTrack,
                            activeColor = colors.error,
                            testTag = "nav_record_track_button",
                            onClick = onToggleTrackRecording,
                        )
                        if (navState.trackPoints.size >= 2) {
                            NavActionButton(
                                icon = Icons.Filled.Undo,
                                label = if (navState.isBacktracking) "Backtrack*" else "Backtrack",
                                active = navState.isBacktracking,
                                activeColor = colors.primary,
                                testTag = "nav_backtrack_button",
                                onClick = onStartBacktrack,
                            )
                        }
                        if (userLat != null && userLon != null) {
                            NavActionButton(
                                icon = Icons.Filled.AddLocationAlt,
                                label = "+WP",
                                active = false,
                                testTag = "nav_drop_waypoint_button",
                                onClick = {
                                    pendingSaveCategory = null
                                    pendingWaypointCoords = userLat to userLon
                                },
                            )
                        }
                    }
                }
            }
        }

        // 4. Stacked Bottom Region: Active Navigation HUD + POI & Waypoints Sheet (Zero Dock Overlap)
        val hasRouteOverlayState = navState.activeTarget != null ||
            navState.walkingRoute != null ||
            navState.isCalculatingRoute ||
            !navState.routeStatusMessage.isNullOrBlank() ||
            navState.routeStart != null

        val animatedListHeight by animateDpAsState(
            targetValue = if (sheetExpanded) 232.dp else 88.dp,
            animationSpec = AegisMotion.spatialSpring(reducedMotion),
            label = "nav_poi_list_height",
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = if (dockVisible) FloatingDockReservedHeight else 10.dp)
                .padding(horizontal = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (hasRouteOverlayState) {
                ActiveNavigationHud(
                    target = navState.activeTarget,
                    distanceAndBearing = targetMetrics,
                    deviceHeadingDeg = navState.telemetry.headingDeg,
                    walkingSpeedMps = navState.walkingSpeedMps,
                    useImperialUnits = useImperialUnits,
                    walkingRoute = navState.walkingRoute,
                    routeStart = navState.routeStart,
                    routeEnd = navState.routeEnd,
                    isCalculatingRoute = navState.isCalculatingRoute,
                    routeStatusMessage = navState.routeStatusMessage,
                    onStop = {
                        onClearWalkingRoute()
                        onStopNavigation()
                    },
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.CardHero)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                colors.surfaceElevated.copy(alpha = 0.96f),
                                colors.surfaceContainerLow.copy(alpha = 0.98f),
                            ),
                        ),
                    )
                    .border(AegisShapes.BorderWidth, colors.outlineHighlight, AegisShapes.CardHero)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("nav_poi_bottom_sheet"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Drag Handle Bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { sheetExpanded = !sheetExpanded },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(AegisShapes.Capsule)
                            .background(colors.outlineHighlight),
                    )
                }

                // Search Row + Expand Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(AegisShapes.Capsule)
                            .background(colors.surfaceBase)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Capsule)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (navState.searchQuery.isEmpty()) {
                                Text(
                                    text = "Search offline POI / Waypoints",
                                    style = type.label,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = navState.searchQuery,
                                onValueChange = onSearchQueryChanged,
                                singleLine = true,
                                textStyle = type.label.copy(color = colors.textPrimary),
                                cursorBrush = SolidColor(colors.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("nav_poi_search_input"),
                            )
                        }
                    }
                    IconButton(
                        onClick = { sheetExpanded = !sheetExpanded },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceContainerHigh)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, CircleShape),
                    ) {
                        Icon(
                            imageVector = if (sheetExpanded) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                            contentDescription = if (sheetExpanded) "Collapse POI sheet" else "Expand POI sheet",
                            tint = colors.primary,
                        )
                    }
                }

                // Category Chips Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    NAV_CATEGORIES.forEach { (key, label) ->
                        val selected = navState.selectedCategory == key
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 40.dp)
                                .clip(if (selected) AegisShapes.MorphedActive else AegisShapes.Capsule)
                                .background(if (selected) colors.primaryTint else colors.surfaceContainerHigh)
                                .border(
                                    AegisShapes.BorderWidth,
                                    if (selected) colors.primary else colors.outlineSubtle,
                                    if (selected) AegisShapes.MorphedActive else AegisShapes.Capsule,
                                )
                                .clickable { onSelectCategory(key) }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .testTag("nav_cat_${key ?: "all"}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = type.log.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) colors.primary else colors.textPrimary,
                            )
                        }
                    }
                }

                // Results List
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(animatedListHeight),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (navState.selectedCategory == "waypoints") {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TextButton(
                                    onClick = { exportGpxLauncher.launch("aegis0_waypoints_track.gpx") },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("nav_export_gpx"),
                                ) {
                                    Text("Export GPX", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.primary)
                                }
                                TextButton(
                                    onClick = { importGpxLauncher.launch(arrayOf("application/gpx+xml", "application/xml", "text/xml", "*/*")) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("nav_import_gpx"),
                                ) {
                                    Text("Import GPX", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.secondary)
                                }
                            }
                            gpxNotice?.let { msg ->
                                Text(msg, style = type.log, color = colors.secondary)
                            }
                        }
                        if (navState.waypoints.isEmpty()) {
                            item {
                                Text(
                                    text = "Long-press map or open Tools → +WP to drop an encrypted waypoint.",
                                    style = type.label,
                                    color = colors.textSecondary,
                                )
                            }
                        } else {
                            val filteredWps = navState.waypoints.filter {
                                navState.searchQuery.isBlank() ||
                                    it.name.contains(navState.searchQuery, ignoreCase = true)
                            }
                            items(filteredWps, key = { "wp_${it.id}" }) { wp ->
                                val metrics = if (userLat != null && userLon != null) {
                                    GeoMath.geodesicDistanceAndBearing(userLat, userLon, wp.lat, wp.lon)
                                } else {
                                    null
                                }
                                PoiResultRow(
                                    name = wp.name,
                                    subtitle = metrics?.let {
                                        "${AegisUnitFormat.distance(it.first, useImperialUnits)} • ${it.second.toInt()}° ${GeoMath.cardinalDirection(it.second)}"
                                    } ?: GeoMath.formatDecimalDegrees(wp.lat, wp.lon),
                                    onNavigate = {
                                        onNavigateToTarget(ActiveNavigationTarget(wp.name, wp.lat, wp.lon))
                                    },
                                )
                            }
                        }
                    } else {
                        val filteredPois = navState.nearbyPois.filter {
                            navState.searchQuery.isBlank() ||
                                it.name.contains(navState.searchQuery, ignoreCase = true) ||
                                it.category.contains(navState.searchQuery, ignoreCase = true)
                        }
                        if (navState.isLoadingPois && filteredPois.isEmpty()) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = colors.primary,
                                        strokeWidth = 2.dp,
                                    )
                                    Text(
                                        text = "Loading nearby offline POIs…",
                                        style = type.label,
                                        color = colors.textSecondary,
                                    )
                                }
                            }
                        } else if (filteredPois.isEmpty()) {
                            item {
                                val emptyMsg = when {
                                    userLat == null || userLon == null ->
                                        "Waiting for GNSS fix to locate nearby POIs…"
                                    navState.searchQuery.isNotBlank() ->
                                        "No matching POIs for \"${navState.searchQuery}\"."
                                    else ->
                                        navState.poiErrorMessage
                                            ?: "No POIs within 50 km. Tap + Add POI or push intel/aegis_intel.db."
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = emptyMsg,
                                        style = type.label,
                                        color = colors.textSecondary,
                                    )
                                    if (userLat != null && userLon != null) {
                                        TextButton(
                                            onClick = {
                                                pendingSaveCategory = navState.selectedCategory ?: "water"
                                                pendingWaypointCoords = userLat to userLon
                                            },
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("nav_add_poi_button"),
                                        ) {
                                            Text(
                                                "+ Add Offline POI Here",
                                                style = type.log.copy(fontWeight = FontWeight.Bold),
                                                color = colors.primary,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            items(filteredPois, key = { "poi_${it.id}" }) { poi ->
                                val catPrefix = if (navState.selectedCategory == null) {
                                    "${formatPoiCategory(poi.category)} • "
                                } else {
                                    ""
                                }
                                PoiResultRow(
                                    name = poi.name,
                                    subtitle = "$catPrefix${AegisUnitFormat.distance(poi.distanceMeters, useImperialUnits)} • ${poi.bearingDeg.toInt()}° ${poi.cardinal}",
                                    onNavigate = {
                                        onNavigateToTarget(ActiveNavigationTarget(poi.name, poi.lat, poi.lon))
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingWaypointCoords?.let { (wpLat, wpLon) ->
        DropWaypointDialog(
            lat = wpLat,
            lon = wpLon,
            initialCategory = pendingSaveCategory,
            hasRouteStart = navState.routeStart != null,
            onDismiss = {
                pendingWaypointCoords = null
                pendingSaveCategory = null
            },
            onSetRouteStart = {
                onSetRouteStart(wpLat, wpLon, "Point A")
                pendingWaypointCoords = null
                pendingSaveCategory = null
            },
            onWalkHere = {
                onSetRouteEnd(wpLat, wpLon, "Map Target")
                pendingWaypointCoords = null
                pendingSaveCategory = null
            },
            onSave = { name, note, category ->
                if (category == null) {
                    onDropWaypoint(name, note, wpLat, wpLon)
                } else {
                    onAddCustomPoi(name, category, wpLat, wpLon, note)
                }
                pendingWaypointCoords = null
                pendingSaveCategory = null
            },
        )
    }
}

@Composable
private fun PoiResultRow(
    name: String,
    subtitle: String,
    onNavigate: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(AegisShapes.Pill)
            .background(colors.surfaceContainerHigh)
            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = name,
                style = type.body.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = type.log,
                color = colors.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 44.dp)
                .clip(AegisShapes.Capsule)
                .background(colors.primary)
                .clickable(onClick = onNavigate)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(Icons.Filled.Navigation, contentDescription = "Navigate", tint = colors.onPrimary, modifier = Modifier.size(15.dp))
            Text("Nav", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.onPrimary)
        }
    }
}

@Composable
private fun ActiveNavigationHud(
    target: ActiveNavigationTarget?,
    distanceAndBearing: Pair<Double, Double>?,
    deviceHeadingDeg: Double?,
    walkingSpeedMps: Float,
    useImperialUnits: Boolean,
    walkingRoute: WalkingRoute? = null,
    routeStart: RouteCoord? = null,
    routeEnd: RouteCoord? = null,
    isCalculatingRoute: Boolean = false,
    routeStatusMessage: String? = null,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val distM = distanceAndBearing?.first
    val targetBearing = distanceAndBearing?.second
    val relAngle = if (targetBearing != null && deviceHeadingDeg != null) {
        ((targetBearing - deviceHeadingDeg + 360.0) % 360.0).toFloat()
    } else {
        0f
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(AegisShapes.BentoTile)
            .background(
                Brush.horizontalGradient(
                    listOf(
                        colors.surfaceElevated.copy(alpha = 0.96f),
                        colors.surfaceContainerHigh.copy(alpha = 0.96f),
                    ),
                ),
            )
            .border(1.2.dp, if (walkingRoute != null) colors.secondary else colors.primary, AegisShapes.BentoTile)
            .padding(12.dp)
            .testTag("active_navigation_hud"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(colors.primaryTint)
                .border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(34.dp)) {
                rotate(degrees = relAngle, pivot = center) {
                    val arrow = Path().apply {
                        moveTo(center.x, 3.dp.toPx())
                        lineTo(center.x + 10.dp.toPx(), size.height - 5.dp.toPx())
                        lineTo(center.x, size.height - 11.dp.toPx())
                        lineTo(center.x - 10.dp.toPx(), size.height - 5.dp.toPx())
                        close()
                    }
                    drawPath(arrow, color = colors.primary)
                }
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val headerTitle = when {
                target?.isBacktrack == true -> "BACKTRACK • ${target.label}"
                walkingRoute != null -> {
                    val modeTag = if (walkingRoute.usedOfflineCache) "OFFLINE WALK" else "OSM WALK"
                    val destName = target?.label ?: routeEnd?.label ?: "Point B"
                    "$modeTag • ${routeStart?.label ?: "A"} → $destName"
                }
                target != null -> "NAV • ${target.label}"
                routeStart != null -> "ROUTE START (${routeStart.label ?: "Point A"})"
                else -> "WALKING ROUTE"
            }
            Text(
                text = headerTitle,
                style = type.log.copy(fontWeight = FontWeight.Bold),
                color = if (walkingRoute != null) colors.secondary else colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (isCalculatingRoute) {
                Text(
                    text = "Calculating offline A* walking path…",
                    style = type.log,
                    color = colors.textPrimary,
                )
            } else if (walkingRoute != null) {
                val mins = (walkingRoute.estimatedDurationSeconds / 60L).toInt().coerceAtLeast(1)
                val bearingPart = targetBearing?.let { " • ${it.toInt()}° ${GeoMath.cardinalDirection(it)}" }.orEmpty()
                Text(
                    text = "${AegisUnitFormat.distance(walkingRoute.distanceMeters, useImperialUnits)} • ~${mins}m$bearingPart",
                    style = type.telemetryMedium,
                    color = colors.textPrimary,
                )
                if (walkingRoute.streetNames.isNotEmpty()) {
                    Text(
                        text = "Via ${walkingRoute.streetNames.take(3).joinToString(" → ")}",
                        style = type.log,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else if (target != null) {
                val etaStr = if (distM != null && walkingSpeedMps > 0.1f) {
                    val mins = ((distM / walkingSpeedMps) / 60.0).toInt().coerceAtLeast(1)
                    " • ~${mins}m"
                } else {
                    ""
                }
                Text(
                    text = if (distM != null && targetBearing != null) {
                        "${AegisUnitFormat.distance(distM, useImperialUnits)} @ ${targetBearing.toInt()}° ${GeoMath.cardinalDirection(targetBearing)}$etaStr"
                    } else {
                        "Waiting for GNSS fix…"
                    },
                    style = type.telemetryMedium,
                    color = colors.textPrimary,
                )
            } else if (routeStart != null) {
                Text(
                    text = "Select Destination (B) via Walk A→B or long-press map",
                    style = type.log,
                    color = colors.textSecondary,
                )
            }

            if (!routeStatusMessage.isNullOrBlank()) {
                Text(
                    text = routeStatusMessage,
                    style = type.log,
                    color = colors.warning,
                    modifier = Modifier.testTag("nav_route_status_message"),
                )
            }
        }
        IconButton(
            onClick = onStop,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(colors.errorTint)
                .testTag("stop_navigation_button"),
        ) {
            Icon(Icons.Filled.Close, contentDescription = "Stop navigation", tint = colors.error)
        }
    }
}

@Composable
private fun NavActionButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color = AegisTheme.colors.primary,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    Row(
        modifier = Modifier
            .defaultMinSize(minWidth = 52.dp, minHeight = 46.dp)
            .clip(if (active) AegisShapes.MorphedActive else AegisShapes.Capsule)
            .background(if (active) activeColor else colors.surfaceElevated.copy(alpha = 0.92f))
            .border(
                AegisShapes.BorderWidth,
                if (active) activeColor else colors.outlineHighlight,
                if (active) AegisShapes.MorphedActive else AegisShapes.Capsule,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) colors.onPrimary else colors.textPrimary,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            style = type.log.copy(fontWeight = FontWeight.Bold),
            color = if (active) colors.onPrimary else colors.textPrimary,
            maxLines = 1,
        )
    }
}

@Composable
private fun CompassGridFallbackCanvas(
    userLat: Double?,
    userLon: Double?,
    waypoints: List<WaypointEntity>,
    trackPoints: List<TrackPointEntity>,
    nearbyPois: List<NearbyPoiResult>,
    activeTarget: ActiveNavigationTarget?,
    walkingRoutePoints: List<RouteCoord> = emptyList(),
    routeStart: RouteCoord? = null,
    routeEnd: RouteCoord? = null,
    onLongPressDropHere: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    Canvas(
        modifier = modifier
            .background(colors.surfaceBase)
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = { onLongPressDropHere() })
            },
    ) {
        val step = 48.dp.toPx()
        var x = 0f
        while (x < size.width) {
            drawLine(colors.outlineSubtle.copy(alpha = 0.35f), Offset(x, 0f), Offset(x, size.height), 1f)
            x += step
        }
        var y = 0f
        while (y < size.height) {
            drawLine(colors.outlineSubtle.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), 1f)
            y += step
        }

        val cx = size.width / 2f
        val cy = size.height / 2f
        listOf(0.28f, 0.52f, 0.78f).forEach { factor ->
            drawCircle(
                color = colors.primary.copy(alpha = 0.06f),
                radius = size.minDimension * factor * 0.5f,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        val anchorLat = userLat ?: routeStart?.lat ?: activeTarget?.lat
        val anchorLon = userLon ?: routeStart?.lon ?: activeTarget?.lon
        if (anchorLat != null && anchorLon != null) {
            val scaleM = 2.0
            val cosLat = kotlin.math.cos(Math.toRadians(anchorLat))
            val trackPath = Path()
            trackPoints.forEachIndexed { idx, pt ->
                val dx = ((pt.lon - anchorLon) * 111_320.0 * cosLat / scaleM).toFloat()
                val dy = (-(pt.lat - anchorLat) * 111_320.0 / scaleM).toFloat()
                val p = Offset(cx + dx, cy + dy)
                if (idx == 0) trackPath.moveTo(p.x, p.y) else trackPath.lineTo(p.x, p.y)
            }
            if (trackPoints.size >= 2) {
                drawPath(trackPath, color = colors.primary, style = Stroke(width = 3.dp.toPx()))
            }
            if (walkingRoutePoints.size >= 2) {
                val routePath = Path()
                walkingRoutePoints.forEachIndexed { idx, pt ->
                    val dx = ((pt.lon - anchorLon) * 111_320.0 * cosLat / scaleM).toFloat()
                    val dy = (-(pt.lat - anchorLat) * 111_320.0 / scaleM).toFloat()
                    val p = Offset(cx + dx, cy + dy)
                    if (idx == 0) routePath.moveTo(p.x, p.y) else routePath.lineTo(p.x, p.y)
                }
                drawPath(routePath, color = colors.secondary, style = Stroke(width = 4.dp.toPx()))
            }
            listOfNotNull(routeStart, routeEnd).forEach { ep ->
                val dx = ((ep.lon - anchorLon) * 111_320.0 * cosLat / scaleM).toFloat()
                val dy = (-(ep.lat - anchorLat) * 111_320.0 / scaleM).toFloat()
                drawCircle(colors.secondary, radius = 7.dp.toPx(), center = Offset(cx + dx, cy + dy))
            }
            if (activeTarget != null) {
                val tx = ((activeTarget.lon - anchorLon) * 111_320.0 * cosLat / scaleM).toFloat()
                val ty = (-(activeTarget.lat - anchorLat) * 111_320.0 / scaleM).toFloat()
                if (walkingRoutePoints.size < 2) {
                    drawLine(colors.error, Offset(cx, cy), Offset(cx + tx, cy + ty), strokeWidth = 2.dp.toPx())
                }
                drawCircle(colors.error, radius = 8.dp.toPx(), center = Offset(cx + tx, cy + ty))
            }
            nearbyPois.forEach { poi ->
                val dx = ((poi.lon - anchorLon) * 111_320.0 * cosLat / scaleM).toFloat()
                val dy = (-(poi.lat - anchorLat) * 111_320.0 / scaleM).toFloat()
                drawCircle(colors.textSecondary, radius = 4.dp.toPx(), center = Offset(cx + dx, cy + dy))
            }
            waypoints.forEach { wp ->
                val dx = ((wp.lon - anchorLon) * 111_320.0 * cosLat / scaleM).toFloat()
                val dy = (-(wp.lat - anchorLat) * 111_320.0 / scaleM).toFloat()
                drawCircle(colors.primary, radius = 6.dp.toPx(), center = Offset(cx + dx, cy + dy))
            }
            if (userLat != null && userLon != null) {
                drawCircle(colors.secondary.copy(alpha = 0.25f), radius = 16.dp.toPx(), center = Offset(cx, cy))
                drawCircle(colors.secondary, radius = 8.dp.toPx(), center = Offset(cx, cy))
            }
        }
    }
}

@Composable
private fun DropWaypointDialog(
    lat: Double,
    lon: Double,
    initialCategory: String?,
    hasRouteStart: Boolean = false,
    onDismiss: () -> Unit,
    onSetRouteStart: () -> Unit = {},
    onWalkHere: () -> Unit = {},
    onSave: (String, String?, String?) -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    var selectedCategory by remember(initialCategory) { mutableStateOf(initialCategory) }
    var name by remember(initialCategory) {
        mutableStateOf(
            if (initialCategory == null) "WP-${System.currentTimeMillis() % 1000}"
            else "POI-${System.currentTimeMillis() % 1000}",
        )
    }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (selectedCategory == null) "Drop Encrypted Waypoint" else "Save Offline POI")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(GeoMath.formatDecimalDegrees(lat, lon), style = type.log)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val options = listOf<Pair<String?, String>>(null to "Waypoint") + CUSTOM_POI_CATEGORIES
                    options.forEach { (catKey, label) ->
                        val active = selectedCategory == catKey
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 40.dp)
                                .clip(AegisShapes.Capsule)
                                .background(if (active) colors.primaryTint else colors.surfaceContainerHigh)
                                .border(
                                    AegisShapes.BorderWidth,
                                    if (active) colors.primary else colors.outlineSubtle,
                                    AegisShapes.Capsule,
                                )
                                .clickable { selectedCategory = catKey }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = type.log.copy(fontWeight = FontWeight.Bold),
                                color = if (active) colors.primary else colors.textPrimary,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(64) },
                    label = { Text("Name") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(240) },
                    label = { Text("Note (optional)") },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        onClick = onSetRouteStart,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("dialog_set_route_start"),
                    ) {
                        Text("Set Route A", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.secondary)
                    }
                    TextButton(
                        onClick = onWalkHere,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("dialog_walk_here"),
                    ) {
                        Text(
                            text = if (hasRouteStart) "Route A→Here" else "Walk Here (A*)",
                            style = type.log.copy(fontWeight = FontWeight.Bold),
                            color = colors.primary,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(name.trim(), note.trim().ifBlank { null }, selectedCategory)
                    }
                },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

private fun formatPoiCategory(category: String): String = when (category.lowercase()) {
    "water" -> "WATER"
    "hospital" -> "HOSPITAL"
    "shelter" -> "SHELTER"
    "ham_repeater" -> "HAM RPT"
    "pharmacy" -> "PHARMACY"
    else -> category.uppercase()
}

@Preview(name = "Nav - Compass-only Grid + Active Nav", showBackground = true)
@Composable
private fun PreviewNavActive() {
    AegisTheme {
        NavScreen(
            navState = NavUiState(
                telemetry = TelemetrySnapshot(
                    headingDeg = 245.0,
                    headingCardinal = "WSW",
                    latitude = 12.9716,
                    longitude = 77.5946,
                    mode = TelemetryMode.GNSS,
                ),
                nearbyPois = listOf(
                    NearbyPoiResult(1, "Cubbon Borewell Spring", "water", 640.0, 212.0, "SW", 12.966, 77.591),
                ),
                activeTarget = ActiveNavigationTarget("Cubbon Borewell Spring", 12.966, 77.591),
                isRecordingTrack = true,
            ),
            nightRedMode = false,
            dockVisible = true,
            onBackToCommand = {},
            onToggleTrueMagnetic = {},
            onCycleCoordinateFormat = {},
            onToggleTrackRecording = {},
            onStartBacktrack = {},
            onStopNavigation = {},
            onSelectCategory = {},
            onSearchQueryChanged = {},
            onNavigateToTarget = {},
            onDropWaypoint = { _, _, _, _ -> },
            onOpenProvisioning = {},
        )
    }
}

@Preview(name = "Nav - Night Red Permission Denied", showBackground = true)
@Composable
private fun PreviewNavNightRedDenied() {
    AegisTheme(nightRedMode = true) {
        NavScreen(
            navState = NavUiState(
                telemetry = TelemetrySnapshot(mode = TelemetryMode.PERMISSION_DENIED),
                coordinateFormat = CoordinateFormat.MGRS,
            ),
            nightRedMode = true,
            dockVisible = true,
            onBackToCommand = {},
            onToggleTrueMagnetic = {},
            onCycleCoordinateFormat = {},
            onToggleTrackRecording = {},
            onStartBacktrack = {},
            onStopNavigation = {},
            onSelectCategory = {},
            onSearchQueryChanged = {},
            onNavigateToTarget = {},
            onDropWaypoint = { _, _, _, _ -> },
            onOpenProvisioning = {},
        )
    }
}
