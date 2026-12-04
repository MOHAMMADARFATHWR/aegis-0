package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.OfflineAreaRequest
import com.example.data.OfflineCacheStatus
import com.example.data.OfflineGraphStats
import com.example.data.OfflineRegionSummary
import com.example.data.OfflineTileEstimator
import com.example.data.OfflineZoomPreset
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import java.util.Locale

private data class AreaAnchorPreset(
    val label: String,
    val lat: Double,
    val lon: Double,
)

private val PRESET_AREAS = listOf(
    AreaAnchorPreset("Ukiah CA", 39.23726, -123.15003),
    AreaAnchorPreset("Mountain View", 37.4220, -122.0841),
    AreaAnchorPreset("San Francisco", 37.7749, -122.4194),
    AreaAnchorPreset("New York", 40.7128, -74.0060),
    AreaAnchorPreset("London", 51.5074, -0.1278),
    AreaAnchorPreset("Bengaluru", 12.9716, 77.5946),
    AreaAnchorPreset("Tokyo", 35.6762, 139.6503),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfflineTileManagerSheet(
    regions: List<OfflineRegionSummary>,
    isOnline: Boolean,
    noticeMessage: String?,
    userLat: Double?,
    userLon: Double?,
    mapCenterLat: Double?,
    mapCenterLon: Double?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onStartCache: (OfflineAreaRequest) -> Unit,
    onPauseRegion: (Long) -> Unit,
    onResumeRegion: (Long) -> Unit,
    onDeleteRegion: (Long) -> Unit,
    onViewRegion: (OfflineRegionSummary) -> Unit,
    onDismissNotice: () -> Unit = {},
    graphStats: OfflineGraphStats = OfflineGraphStats(),
    onCacheRoads: (Double, Double, Double) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    val initialLat = mapCenterLat ?: userLat ?: PRESET_AREAS.first().lat
    val initialLon = mapCenterLon ?: userLon ?: PRESET_AREAS.first().lon

    var latText by remember { mutableStateOf(String.format(Locale.US, "%.5f", initialLat)) }
    var lonText by remember { mutableStateOf(String.format(Locale.US, "%.5f", initialLon)) }
    var radiusKm by remember { mutableDoubleStateOf(10.0) }
    var zoomPreset by remember { mutableStateOf(OfflineZoomPreset.TACTICAL) }
    var customNameEdited by remember { mutableStateOf(false) }
    var regionName by remember {
        mutableStateOf(OfflineTileEstimator.formatDefaultName(initialLat, initialLon, 10.0))
    }

    val parsedLat = latText.toDoubleOrNull()?.takeIf { it in -85.0..85.0 }
    val parsedLon = lonText.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
    val bounds = remember(parsedLat, parsedLon, radiusKm) {
        if (parsedLat != null && parsedLon != null) {
            OfflineTileEstimator.computeBounds(parsedLat, parsedLon, radiusKm)
        } else {
            null
        }
    }
    val estimatedTiles = remember(bounds, zoomPreset) {
        if (bounds != null) {
            OfflineTileEstimator.estimateTileCount(
                bounds = bounds,
                minZoom = zoomPreset.minZoom.toInt(),
                maxZoom = zoomPreset.maxZoom.toInt(),
            )
        } else {
            0L
        }
    }
    val estimatedBytes = remember(estimatedTiles) {
        OfflineTileEstimator.estimateBytes(estimatedTiles)
    }

    fun selectAnchor(label: String?, lat: Double, lon: Double) {
        latText = String.format(Locale.US, "%.5f", lat)
        lonText = String.format(Locale.US, "%.5f", lon)
        if (!customNameEdited) {
            regionName = label?.let { "$it (${radiusKm.toInt()}km)" }
                ?: OfflineTileEstimator.formatDefaultName(lat, lon, radiusKm)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("offline_tile_manager_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceContainerHigh)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, CircleShape)
                    .testTag("offline_tiles_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.textPrimary,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Offline OpenStreetMap Cache", style = type.heading, color = colors.primary)
                Text(
                    "Pre-cache free OpenStreetMap areas (no API key needed) for offline navigation.",
                    style = type.label,
                    color = colors.textSecondary,
                )
            }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceContainerHigh)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, CircleShape)
                    .testTag("offline_tiles_refresh_button"),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh cached regions", tint = colors.primary)
            }
        }

        // Connectivity Banner
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(AegisShapes.Capsule)
                .background(if (isOnline) colors.secondaryTint else colors.warningTint)
                .border(
                    AegisShapes.BorderWidth,
                    if (isOnline) colors.secondary else colors.warning,
                    AegisShapes.Capsule,
                )
                .padding(horizontal = 14.dp, vertical = 9.dp)
                .testTag("offline_tiles_connectivity_banner"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isOnline) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                contentDescription = null,
                tint = if (isOnline) colors.secondary else colors.warning,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = if (isOnline) {
                    "Connected • Ready to cache OpenStreetMap tiles (© OSM)"
                } else {
                    "Offline • Cached OpenStreetMap regions remain active"
                },
                style = type.log.copy(fontWeight = FontWeight.Bold),
                color = if (isOnline) colors.secondary else colors.warning,
            )
        }

        if (!noticeMessage.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AegisShapes.BentoTile)
                    .background(colors.errorTint)
                    .border(AegisShapes.BorderWidth, colors.error, AegisShapes.BentoTile)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(noticeMessage, style = type.log, color = colors.error, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismissNotice) { Text("Dismiss", color = colors.error) }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(AegisShapes.CardHero)
                        .background(
                            Brush.verticalGradient(
                                listOf(colors.surfaceElevated, colors.surfaceContainerLow),
                            ),
                        )
                        .border(AegisShapes.BorderWidth, colors.outlineHighlight, AegisShapes.CardHero)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "PRE-CACHE GEOGRAPHIC AREA",
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = colors.primary,
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (userLat != null && userLon != null) {
                            TileFilterChip(
                                label = "GPS Fix",
                                selected = parsedLat == String.format(Locale.US, "%.5f", userLat).toDoubleOrNull() &&
                                    parsedLon == String.format(Locale.US, "%.5f", userLon).toDoubleOrNull(),
                                onClick = { selectAnchor("GPS Sector", userLat, userLon) },
                            )
                        }
                        if (mapCenterLat != null && mapCenterLon != null) {
                            TileFilterChip(
                                label = "Map View",
                                selected = parsedLat == String.format(Locale.US, "%.5f", mapCenterLat).toDoubleOrNull() &&
                                    parsedLon == String.format(Locale.US, "%.5f", mapCenterLon).toDoubleOrNull(),
                                onClick = { selectAnchor("Map View", mapCenterLat, mapCenterLon) },
                            )
                        }
                        PRESET_AREAS.forEach { preset ->
                            TileFilterChip(
                                label = preset.label,
                                selected = false,
                                onClick = { selectAnchor(preset.label, preset.lat, preset.lon) },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = regionName,
                        onValueChange = {
                            customNameEdited = true
                            regionName = it.take(48)
                        },
                        label = { Text("Region Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("offline_tiles_name_input"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = latText,
                            onValueChange = { latText = it.take(14) },
                            label = { Text("Center Lat") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = lonText,
                            onValueChange = { lonText = it.take(14) },
                            label = { Text("Center Lon") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Text("Radius", style = type.log, color = colors.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(5.0, 10.0, 25.0).forEach { rKm ->
                            TileFilterChip(
                                label = "${rKm.toInt()} km",
                                selected = radiusKm == rKm,
                                onClick = {
                                    radiusKm = rKm
                                    if (!customNameEdited && parsedLat != null && parsedLon != null) {
                                        regionName = OfflineTileEstimator.formatDefaultName(parsedLat, parsedLon, rKm)
                                    }
                                },
                            )
                        }
                    }

                    Text("Zoom Detail", style = type.log, color = colors.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OfflineZoomPreset.entries.forEach { preset ->
                            TileFilterChip(
                                label = preset.label,
                                selected = zoomPreset == preset,
                                onClick = { zoomPreset = preset },
                            )
                        }
                    }

                    val tileCountOverLimit = estimatedTiles > OfflineTileEstimator.MAX_ESTIMATED_TILES
                    Text(
                        text = if (bounds != null) {
                            "Est. ~$estimatedTiles tiles • ~${formatTileBytes(estimatedBytes)}" +
                                if (tileCountOverLimit) " (exceeds ${OfflineTileEstimator.MAX_ESTIMATED_TILES} limit)" else ""
                        } else {
                            "Enter valid coordinates (-85..85 lat, -180..180 lon)."
                        },
                        style = type.log,
                        color = if (tileCountOverLimit) colors.error else colors.secondary,
                    )

                    Button(
                        onClick = {
                            if (parsedLat != null && parsedLon != null) {
                                onStartCache(
                                    OfflineAreaRequest(
                                        name = regionName.trim().ifBlank {
                                            OfflineTileEstimator.formatDefaultName(parsedLat, parsedLon, radiusKm)
                                        },
                                        centerLat = parsedLat,
                                        centerLon = parsedLon,
                                        radiusKm = radiusKm,
                                        minZoom = zoomPreset.minZoom,
                                        maxZoom = zoomPreset.maxZoom,
                                    ),
                                )
                            }
                        },
                        enabled = isOnline &&
                            parsedLat != null &&
                            parsedLon != null &&
                            estimatedTiles in 1L..OfflineTileEstimator.MAX_ESTIMATED_TILES,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                        shape = AegisShapes.Capsule,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .testTag("offline_tiles_download_button"),
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (isOnline) "  Pre-Cache Area Offline" else "  Connect to Internet to Cache",
                            style = type.label.copy(fontWeight = FontWeight.Bold),
                        )
                    }

                    Text(
                        text = "OSM Walking Graph: ${graphStats.sectorCount} sector(s) • ${graphStats.totalNodes} junctions (${formatTileBytes(graphStats.totalBytes)})",
                        style = type.log,
                        color = colors.secondary,
                        modifier = Modifier.testTag("offline_tiles_graph_stats"),
                    )
                    if (!graphStats.lastSyncMessage.isNullOrBlank()) {
                        Text(
                            text = graphStats.lastSyncMessage,
                            style = type.log,
                            color = colors.textSecondary,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (parsedLat != null && parsedLon != null) {
                                onCacheRoads(parsedLat, parsedLon, radiusKm.coerceAtMost(12.0))
                            }
                        },
                        enabled = isOnline &&
                            !graphStats.isDownloading &&
                            parsedLat != null &&
                            parsedLon != null,
                        shape = AegisShapes.Capsule,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("offline_tiles_cache_roads_button"),
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(
                            text = if (graphStats.isDownloading) {
                                "  Syncing OSM Walking Roads…"
                            } else {
                                "  Cache OSM Roads Only (Offline A*)"
                            },
                            style = type.log.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }

            item {
                Text(
                    text = "CACHED OFFLINE REGIONS (${regions.size})",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.textSecondary,
                )
            }

            if (regions.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(AegisShapes.BentoTile)
                            .background(colors.surfaceContainerLow)
                            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile)
                            .padding(16.dp),
                    ) {
                        Text(
                            text = "No offline map regions cached yet. Select an area above while connected to pre-cache tiles for offline use.",
                            style = type.label,
                            color = colors.textSecondary,
                        )
                    }
                }
            } else {
                items(regions, key = { it.regionId }) { region ->
                    CachedRegionCard(
                        region = region,
                        onPause = { onPauseRegion(region.regionId) },
                        onResume = { onResumeRegion(region.regionId) },
                        onDelete = { onDeleteRegion(region.regionId) },
                        onView = { onViewRegion(region) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CachedRegionCard(
    region: OfflineRegionSummary,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit,
    onView: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    val (statusLabel, statusTint, statusBg) = when (region.status) {
        OfflineCacheStatus.COMPLETE -> Triple("OFFLINE READY", colors.secondary, colors.secondaryTint)
        OfflineCacheStatus.DOWNLOADING -> Triple("CACHING ${(region.progress * 100).toInt()}%", colors.primary, colors.primaryTint)
        OfflineCacheStatus.PAUSED -> Triple("PAUSED", colors.warning, colors.warningTint)
        OfflineCacheStatus.ERROR -> Triple("ERROR", colors.error, colors.errorTint)
        OfflineCacheStatus.IDLE -> Triple("QUEUED", colors.textSecondary, colors.surfaceContainerHigh)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AegisShapes.CardHero)
            .background(colors.surfaceContainerLow)
            .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.CardHero)
            .padding(14.dp)
            .testTag("offline_region_card_${region.regionId}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = region.name,
                style = type.title,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(AegisShapes.Capsule)
                    .background(statusBg)
                    .border(AegisShapes.BorderWidth, statusTint.copy(alpha = 0.45f), AegisShapes.Capsule)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(statusLabel, style = type.log.copy(fontWeight = FontWeight.Bold), color = statusTint)
            }
        }

        Text(
            text = String.format(
                Locale.US,
                "Center %.3f°, %.3f° • z%.0f–z%.0f • %s",
                region.centerLat,
                region.centerLon,
                region.minZoom,
                region.maxZoom,
                formatTileBytes(region.completedBytes),
            ),
            style = type.log,
            color = colors.textSecondary,
        )

        if (region.requiredResources > 0L) {
            Text(
                text = "${region.completedResources} / ${region.requiredResources} tiles",
                style = type.log,
                color = colors.textPrimary,
            )
        }

        if (region.status == OfflineCacheStatus.DOWNLOADING || region.status == OfflineCacheStatus.PAUSED) {
            LinearProgressIndicator(
                progress = { region.progress },
                modifier = Modifier.fillMaxWidth().clip(AegisShapes.Capsule),
                color = colors.primary,
                trackColor = colors.surfaceContainerHigh,
            )
        }

        region.errorMessage?.let { msg ->
            Text(msg, style = type.log, color = colors.error)
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (region.isUsableOffline) {
                OutlinedButton(
                    onClick = onView,
                    shape = AegisShapes.Capsule,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("offline_region_view_${region.regionId}"),
                ) {
                    Icon(Icons.Filled.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("  View on Map", style = type.log.copy(fontWeight = FontWeight.Bold))
                }
            }

            if (region.status == OfflineCacheStatus.DOWNLOADING) {
                OutlinedButton(
                    onClick = onPause,
                    shape = AegisShapes.Capsule,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("offline_region_toggle_${region.regionId}"),
                ) {
                    Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("  Pause", style = type.log.copy(fontWeight = FontWeight.Bold))
                }
            } else if (region.status == OfflineCacheStatus.PAUSED || region.status == OfflineCacheStatus.ERROR || region.status == OfflineCacheStatus.IDLE) {
                OutlinedButton(
                    onClick = onResume,
                    shape = AegisShapes.Capsule,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("offline_region_toggle_${region.regionId}"),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("  Resume", style = type.log.copy(fontWeight = FontWeight.Bold))
                }
            }

            TextButton(
                onClick = onDelete,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("offline_region_delete_${region.regionId}"),
            ) {
                Icon(Icons.Filled.Delete, contentDescription = null, tint = colors.error, modifier = Modifier.size(16.dp))
                Text("  Delete", style = type.log.copy(fontWeight = FontWeight.Bold), color = colors.error)
            }
        }
    }
}

@Composable
private fun TileFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(if (selected) AegisShapes.MorphedActive else AegisShapes.Capsule)
            .background(if (selected) colors.primaryTint else colors.surfaceContainerHigh)
            .border(
                AegisShapes.BorderWidth,
                if (selected) colors.primary else colors.outlineSubtle,
                if (selected) AegisShapes.MorphedActive else AegisShapes.Capsule,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = type.log.copy(fontWeight = FontWeight.Bold),
            color = if (selected) colors.primary else colors.textPrimary,
        )
    }
}

private fun formatTileBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else if (mb >= 0.1) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        "${(bytes / 1024L).coerceAtLeast(0L)} KB"
    }
}
