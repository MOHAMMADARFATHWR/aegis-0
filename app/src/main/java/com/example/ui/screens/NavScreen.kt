package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.data.NearbyPoiResult
import com.example.data.PmTilesValidation
import com.example.data.db.TrackPointEntity
import com.example.data.db.WaypointEntity
import com.example.hal.CoordinateFormat
import com.example.hal.GeoMath
import com.example.ui.components.CompassRingOverlay
import com.example.ui.state.TelemetryMode
import com.example.ui.state.TelemetrySnapshot
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import java.util.Locale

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
    val selectedCategory: String? = "water",
    val nearbyPois: List<NearbyPoiResult> = emptyList(),
    val activeTarget: ActiveNavigationTarget? = null,
    val compassDeclinationDeg: Float? = null,
    val compassDeclinationUnknown: Boolean = true,
    val trueNorth: Boolean = true,
    val walkingSpeedMps: Float = 1.3f,
    val isLoadingPois: Boolean = false,
    val poiErrorMessage: String? = null,
)

private val NAV_CATEGORIES = listOf(
    "water" to "Water",
    "hospital" to "Hospital",
    "shelter" to "Shelter",
    "ham_repeater" to "Ham RPT",
    "pharmacy" to "Pharmacy",
    "waypoints" to "Waypoints",
)

@Composable
fun NavScreen(
    navState: NavUiState,
    nightRedMode: Boolean,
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
    onExportGpx: () -> String = { "" },
    onImportGpx: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler {
        if (navState.activeTarget != null) onStopNavigation()
        else onBackToCommand()
    }

    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var sheetExpanded by remember { mutableStateOf(false) }
    var recenterTrigger by remember { mutableStateOf(0) }
    var pendingWaypointCoords by remember { mutableStateOf<Pair<Double, Double>?>(null) }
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
    ) { /* GnssHal flow observes updated permission automatically on next cycle */ }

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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase)
            .testTag("nav_screen"),
    ) {
        // 1. Full-bleed MapLibre PMTiles canvas OR Compass-only tactical grid fallback
        if (navState.pmTilesValidation is PmTilesValidation.Valid && navState.styleJson != null) {
            MapLibreOfflineCanvas(
                styleJson = navState.styleJson,
                userLat = userLat,
                userLon = userLon,
                waypoints = navState.waypoints,
                trackPoints = navState.trackPoints,
                recenterTrigger = recenterTrigger,
                onLongPressLatLon = { lat, lon -> pendingWaypointCoords = lat to lon },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            CompassGridFallbackCanvas(
                userLat = userLat,
                userLon = userLon,
                waypoints = navState.waypoints,
                trackPoints = navState.trackPoints,
                onLongPressDropHere = {
                    val lat = userLat ?: 0.0
                    val lon = userLon ?: 0.0
                    pendingWaypointCoords = lat to lon
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // 2. Top-left Coordinate Format Switcher + Missing-Tile/Permission pills
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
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
                    .clip(AegisShapes.Pill)
                    .background(colors.surfaceBase.copy(alpha = 0.85f))
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                    .clickable { onCycleCoordinateFormat() }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("coord_format_switcher"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = navState.coordinateFormat.shortLabel,
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.primary,
                )
                Text(
                    text = formattedCoord,
                    style = type.log,
                    color = colors.textPrimary,
                )
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(formattedCoord)) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copy coordinates",
                        tint = colors.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            if (navState.telemetry.mode == TelemetryMode.PERMISSION_DENIED) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(AegisShapes.Pill)
                        .background(colors.errorTint)
                        .border(AegisShapes.BorderWidth, colors.error, AegisShapes.Pill)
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
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("nav_permission_fix"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Filled.GpsOff, contentDescription = null, tint = colors.error, modifier = Modifier.size(16.dp))
                    Text("Location denied • Tap to grant", style = type.log, color = colors.error)
                }
            } else if (navState.pmTilesValidation is PmTilesValidation.Invalid) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(AegisShapes.Pill)
                        .background(colors.surfaceContainerHigh.copy(alpha = 0.9f))
                        .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                        .clickable(onClick = onOpenProvisioning)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("nav_missing_tiles_pill"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Compass-only mode • Push region.pmtiles",
                        style = type.log,
                        color = colors.primary,
                    )
                }
            }
        }

        // 3. Top-right Map Action Buttons ([⌖], [●REC], [Backtrack], [+WP])
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.End,
        ) {
            NavActionButton(
                icon = Icons.Filled.MyLocation,
                label = "Center",
                active = false,
                testTag = "nav_recenter_button",
                onClick = { recenterTrigger++ },
            )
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
                    onClick = { pendingWaypointCoords = userLat to userLon },
                )
            }
        }

        // 4. Floating Tilt-Compensated Compass Ring Overlay
        CompassRingOverlay(
            headingDeg = navState.telemetry.headingDeg,
            trueNorth = navState.trueNorth,
            declinationDeg = navState.compassDeclinationDeg,
            declinationUnknown = navState.compassDeclinationUnknown,
            calibrationNeeded = navState.telemetry.compassCalNeeded,
            targetBearingDeg = targetMetrics?.second,
            onToggleTrueMagnetic = onToggleTrueMagnetic,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = 140.dp),
        )

        // 5. Active Navigation HUD (when navigating to POI / Waypoint / Backtrack)
        if (navState.activeTarget != null) {
            ActiveNavigationHud(
                target = navState.activeTarget,
                distanceAndBearing = targetMetrics,
                deviceHeadingDeg = navState.telemetry.headingDeg,
                walkingSpeedMps = navState.walkingSpeedMps,
                onStop = onStopNavigation,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp)
                    .padding(bottom = if (sheetExpanded) 356.dp else 210.dp),
            )
        }

        // 6. Offline POI & Waypoints Bottom Sheet
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = if (dockVisible) 88.dp else 8.dp)
                .clip(AegisShapes.BentoTile)
                .background(colors.surfaceContainerLow.copy(alpha = 0.96f))
                .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                .padding(12.dp)
                .testTag("nav_poi_bottom_sheet"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { sheetExpanded = !sheetExpanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(AegisShapes.Pill)
                        .background(colors.surfaceBase)
                        .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (navState.searchQuery.isEmpty()) {
                            Text("Search offline POI / Waypoints", style = type.label, color = colors.textSecondary)
                        }
                        BasicTextField(
                            value = navState.searchQuery,
                            onValueChange = onSearchQueryChanged,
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
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = if (sheetExpanded) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                        contentDescription = if (sheetExpanded) "Collapse POI sheet" else "Expand POI sheet",
                        tint = colors.primary,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NAV_CATEGORIES.forEach { (key, label) ->
                    val selected = navState.selectedCategory == key
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(if (selected) AegisShapes.MorphedActive else AegisShapes.Pill)
                            .background(if (selected) colors.primaryTint else colors.surfaceContainerHigh)
                            .border(
                                AegisShapes.BorderWidth,
                                if (selected) colors.primary else colors.outlineSubtle,
                                if (selected) AegisShapes.MorphedActive else AegisShapes.Pill,
                            )
                            .clickable { onSelectCategory(key) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("nav_cat_$key"),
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

            val listHeight = if (sheetExpanded) 210.dp else 72.dp
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(listHeight),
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
                                "Long-press map or tap +WP to drop an encrypted waypoint.",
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
                                    "${formatDist(it.first)} • ${it.second.toInt()}° ${GeoMath.cardinalDirection(it.second)}"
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
                            it.name.contains(navState.searchQuery, ignoreCase = true)
                    }
                    if (filteredPois.isEmpty()) {
                        item {
                            Text(
                                text = navState.poiErrorMessage
                                    ?: "No POIs in range. Push aegis_intel.db via Provisioning.",
                                style = type.label,
                                color = colors.textSecondary,
                            )
                        }
                    } else {
                        items(filteredPois, key = { "poi_${it.id}" }) { poi ->
                            PoiResultRow(
                                name = poi.name,
                                subtitle = "${formatDist(poi.distanceMeters)} • ${poi.bearingDeg.toInt()}° ${poi.cardinal}",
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

    pendingWaypointCoords?.let { (wpLat, wpLon) ->
        DropWaypointDialog(
            lat = wpLat,
            lon = wpLon,
            onDismiss = { pendingWaypointCoords = null },
            onSave = { name, note ->
                onDropWaypoint(name, note, wpLat, wpLon)
                pendingWaypointCoords = null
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
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = type.body.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary)
            Text(subtitle, style = type.log, color = colors.secondary)
        }
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .clip(AegisShapes.Pill)
                .background(colors.primary)
                .clickable(onClick = onNavigate)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(Icons.Filled.Navigation, contentDescription = "Navigate", tint = colors.onPrimary, modifier = Modifier.size(16.dp))
            Text("Nav", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.onPrimary)
        }
    }
}

@Composable
private fun ActiveNavigationHud(
    target: ActiveNavigationTarget,
    distanceAndBearing: Pair<Double, Double>?,
    deviceHeadingDeg: Double?,
    walkingSpeedMps: Float,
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
            .background(colors.surfaceContainerHigh)
            .border(AegisShapes.BorderWidth, colors.primary, AegisShapes.BentoTile)
            .padding(12.dp)
            .testTag("active_navigation_hud"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Canvas(modifier = Modifier.size(44.dp)) {
            rotate(degrees = relAngle, pivot = center) {
                val arrow = Path().apply {
                    moveTo(center.x, 4.dp.toPx())
                    lineTo(center.x + 12.dp.toPx(), size.height - 6.dp.toPx())
                    lineTo(center.x, size.height - 14.dp.toPx())
                    lineTo(center.x - 12.dp.toPx(), size.height - 6.dp.toPx())
                    close()
                }
                drawPath(arrow, color = colors.primary)
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (target.isBacktrack) "BACKTRACK: ${target.label}" else "NAV: ${target.label}",
                style = type.label.copy(fontWeight = FontWeight.Bold),
                color = colors.primary,
            )
            val etaStr = if (distM != null && walkingSpeedMps > 0.1f) {
                val mins = ((distM / walkingSpeedMps) / 60.0).toInt().coerceAtLeast(1)
                " • ETA ~${mins}m"
            } else {
                ""
            }
            Text(
                text = if (distM != null && targetBearing != null) {
                    "${formatDist(distM)} @ ${targetBearing.toInt()}° ${GeoMath.cardinalDirection(targetBearing)}$etaStr"
                } else {
                    "Waiting for GNSS fix…"
                },
                style = type.telemetryMedium,
                color = colors.textPrimary,
            )
        }
        IconButton(onClick = onStop, modifier = Modifier.size(48.dp).testTag("stop_navigation_button")) {
            Icon(Icons.Filled.Close, contentDescription = "Stop navigation", tint = colors.error)
        }
    }
}

@Composable
private fun NavActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    activeColor: androidx.compose.ui.graphics.Color = AegisTheme.colors.primary,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    Row(
        modifier = Modifier
            .defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)
            .clip(if (active) AegisShapes.MorphedActive else AegisShapes.Pill)
            .background(if (active) activeColor else colors.surfaceBase.copy(alpha = 0.85f))
            .border(
                AegisShapes.BorderWidth,
                if (active) activeColor else colors.outlineSubtle,
                if (active) AegisShapes.MorphedActive else AegisShapes.Pill,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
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
        )
    }
}

@Composable
private fun CompassGridFallbackCanvas(
    userLat: Double?,
    userLon: Double?,
    waypoints: List<WaypointEntity>,
    trackPoints: List<TrackPointEntity>,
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
            drawLine(colors.outlineSubtle.copy(alpha = 0.4f), Offset(x, 0f), Offset(x, size.height), 1f)
            x += step
        }
        var y = 0f
        while (y < size.height) {
            drawLine(colors.outlineSubtle.copy(alpha = 0.4f), Offset(0f, y), Offset(size.width, y), 1f)
            y += step
        }

        val cx = size.width / 2f
        val cy = size.height / 2f
        if (userLat != null && userLon != null) {
            // Project waypoints and track points relative to user at ~1 px per 2 meters
            val scaleM = 2.0
            val trackPath = Path()
            trackPoints.forEachIndexed { idx, pt ->
                val dx = ((pt.lon - userLon) * 111_320.0 * kotlin.math.cos(Math.toRadians(userLat)) / scaleM).toFloat()
                val dy = (-(pt.lat - userLat) * 111_320.0 / scaleM).toFloat()
                val p = Offset(cx + dx, cy + dy)
                if (idx == 0) trackPath.moveTo(p.x, p.y) else trackPath.lineTo(p.x, p.y)
            }
            if (trackPoints.size >= 2) {
                drawPath(trackPath, color = colors.primary, style = Stroke(width = 3.dp.toPx()))
            }
            waypoints.forEach { wp ->
                val dx = ((wp.lon - userLon) * 111_320.0 * kotlin.math.cos(Math.toRadians(userLat)) / scaleM).toFloat()
                val dy = (-(wp.lat - userLat) * 111_320.0 / scaleM).toFloat()
                drawCircle(colors.primary, radius = 6.dp.toPx(), center = Offset(cx + dx, cy + dy))
            }
            drawCircle(colors.secondary, radius = 9.dp.toPx(), center = Offset(cx, cy))
        }
    }
}

@Composable
private fun MapLibreOfflineCanvas(
    styleJson: String,
    userLat: Double?,
    userLon: Double?,
    waypoints: List<WaypointEntity>,
    trackPoints: List<TrackPointEntity>,
    recenterTrigger: Int,
    onLongPressLatLon: (Double, Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    remember(context) {
        MapLibre.getInstance(context.applicationContext)
        true
    }

    val mapView = remember {
        MapView(context).apply { onCreate(null) }
    }
    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var lastLoadedStyleJson by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    AndroidView(
        factory = {
            mapView.apply {
                getMapAsync { map ->
                    mapRef = map
                    map.addOnMapLongClickListener { latLng ->
                        onLongPressLatLon(latLng.latitude, latLng.longitude)
                        true
                    }
                    lastLoadedStyleJson = styleJson
                    map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                        updateOverlaySources(style, userLat, userLon, waypoints, trackPoints)
                    }
                    if (userLat != null && userLon != null) {
                        map.cameraPosition = CameraPosition.Builder()
                            .target(LatLng(userLat, userLon))
                            .zoom(14.5)
                            .build()
                    }
                }
            }
        },
        update = {
            mapRef?.let { map ->
                if (lastLoadedStyleJson != styleJson) {
                    lastLoadedStyleJson = styleJson
                    map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                        updateOverlaySources(style, userLat, userLon, waypoints, trackPoints)
                    }
                } else {
                    map.getStyle { style ->
                        updateOverlaySources(style, userLat, userLon, waypoints, trackPoints)
                    }
                }
                if (recenterTrigger > 0 && userLat != null && userLon != null) {
                    map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(userLat, userLon), 15.0))
                }
            }
        },
        modifier = modifier,
    )
}

private fun updateOverlaySources(
    style: Style,
    userLat: Double?,
    userLon: Double?,
    waypoints: List<WaypointEntity>,
    trackPoints: List<TrackPointEntity>,
) {
    val userGeoJson = buildString {
        append("""{"type":"FeatureCollection","features":[""")
        if (userLat != null && userLon != null) {
            append("""{"type":"Feature","geometry":{"type":"Point","coordinates":[$userLon,$userLat]}}""")
        }
        append("]}")
    }
    val userSource = style.getSourceAs<GeoJsonSource>("aegis_user_src")
    if (userSource != null) {
        userSource.setGeoJson(userGeoJson)
    } else {
        style.addSource(GeoJsonSource("aegis_user_src", userGeoJson))
        style.addLayer(
            CircleLayer("aegis_user_layer", "aegis_user_src").withProperties(
                circleRadius(7f),
                circleColor("#10B981"),
            ),
        )
    }

    val wpFeatures = JSONArray().apply {
        waypoints.forEach { wp ->
            put(
                JSONObject().apply {
                    put("type", "Feature")
                    put(
                        "geometry",
                        JSONObject().apply {
                            put("type", "Point")
                            put("coordinates", JSONArray().put(wp.lon).put(wp.lat))
                        },
                    )
                },
            )
        }
    }
    val wpGeoJson = JSONObject().apply {
        put("type", "FeatureCollection")
        put("features", wpFeatures)
    }.toString()
    val wpSource = style.getSourceAs<GeoJsonSource>("aegis_wp_src")
    if (wpSource != null) {
        wpSource.setGeoJson(wpGeoJson)
    } else {
        style.addSource(GeoJsonSource("aegis_wp_src", wpGeoJson))
        style.addLayer(
            CircleLayer("aegis_wp_layer", "aegis_wp_src").withProperties(
                circleRadius(6f),
                circleColor("#F59E0B"),
            ),
        )
    }

    val trackCoords = JSONArray().apply {
        trackPoints.forEach { pt ->
            put(JSONArray().put(pt.lon).put(pt.lat))
        }
    }
    val trackGeoJson = JSONObject().apply {
        put("type", "FeatureCollection")
        put(
            "features",
            if (trackPoints.size >= 2) {
                JSONArray().put(
                    JSONObject().apply {
                        put("type", "Feature")
                        put(
                            "geometry",
                            JSONObject().apply {
                                put("type", "LineString")
                                put("coordinates", trackCoords)
                            },
                        )
                    },
                )
            } else {
                JSONArray()
            },
        )
    }.toString()
    val trackSource = style.getSourceAs<GeoJsonSource>("aegis_track_src")
    if (trackSource != null) {
        trackSource.setGeoJson(trackGeoJson)
    } else {
        style.addSource(GeoJsonSource("aegis_track_src", trackGeoJson))
        style.addLayer(
            LineLayer("aegis_track_layer", "aegis_track_src").withProperties(
                lineColor("#F59E0B"),
                lineWidth(3f),
            ),
        )
    }
}

@Composable
private fun DropWaypointDialog(
    lat: Double,
    lon: Double,
    onDismiss: () -> Unit,
    onSave: (String, String?) -> Unit,
) {
    var name by remember { mutableStateOf("WP-${System.currentTimeMillis() % 1000}") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Drop Encrypted Waypoint") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(GeoMath.formatDecimalDegrees(lat, lon), style = AegisTheme.typography.log)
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
            }
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) onSave(name.trim(), note.trim().ifBlank { null }) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

private fun formatDist(meters: Double): String {
    return if (meters >= 1000.0) {
        String.format(Locale.US, "%.1f km", meters / 1000.0)
    } else {
        "${meters.toInt()} m"
    }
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
