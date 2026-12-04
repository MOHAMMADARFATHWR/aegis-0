package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.ui.state.TelemetryMode
import com.example.ui.state.TelemetrySnapshot
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import com.example.ui.theme.AegisUnitFormat
import java.util.Locale

@Composable
fun TelemetryBentoGrid(
    telemetry: TelemetrySnapshot,
    onTileClick: () -> Unit,
    onFixPermissionClick: () -> Unit,
    useImperialUnits: Boolean = false,
    compactExpandable: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    var expanded by remember(compactExpandable) { mutableStateOf(!compactExpandable) }

    val headingShort = when {
        telemetry.compassUnavailable -> "NO COMP"
        telemetry.compassCalNeeded -> "CAL 8"
        telemetry.headingDeg != null -> "${telemetry.headingDeg.toInt()}° ${telemetry.headingCardinal.orEmpty()}"
        else -> "--°"
    }
    val headingValue = when {
        telemetry.compassUnavailable -> "NO SENSOR"
        telemetry.compassCalNeeded -> "CAL FIG-8"
        telemetry.headingDeg != null -> {
            val ref = if (telemetry.headingTrueNorth) "T" else "M"
            "${telemetry.headingDeg.toInt()}° ${telemetry.headingCardinal.orEmpty()} ($ref)"
        }
        else -> "HDG --°"
    }
    val headingTint = when {
        telemetry.compassUnavailable -> colors.textSecondary
        telemetry.compassCalNeeded -> colors.warning
        telemetry.headingDeg != null -> colors.primary
        else -> colors.textSecondary
    }

    val coordValue = when (telemetry.mode) {
        TelemetryMode.PERMISSION_DENIED -> "LOC DENIED"
        TelemetryMode.NO_FIX -> "NO GNSS FIX"
        TelemetryMode.ESTIMATED, TelemetryMode.GNSS -> {
            val lat = telemetry.latitude
            val lon = telemetry.longitude
            if (lat != null && lon != null) {
                val latDir = if (lat >= 0) "N" else "S"
                val lonDir = if (lon >= 0) "E" else "W"
                String.format(
                    Locale.US,
                    "%.4f°%s %.4f°%s",
                    kotlin.math.abs(lat),
                    latDir,
                    kotlin.math.abs(lon),
                    lonDir,
                )
            } else {
                "NO GNSS FIX"
            }
        }
    }
    val coordShort = when (telemetry.mode) {
        TelemetryMode.PERMISSION_DENIED -> "DENIED"
        TelemetryMode.NO_FIX -> "NO FIX"
        TelemetryMode.ESTIMATED -> "DR EST"
        TelemetryMode.GNSS -> "${telemetry.satsUsed} SATS"
    }
    val coordTint = when (telemetry.mode) {
        TelemetryMode.GNSS -> colors.secondary
        TelemetryMode.ESTIMATED -> colors.warning
        TelemetryMode.PERMISSION_DENIED -> colors.error
        TelemetryMode.NO_FIX -> colors.textSecondary
    }

    val altText = telemetry.altitudeMeters?.let { alt ->
        val src = if (telemetry.barometerAvailable) "baro" else "GNSS"
        "${AegisUnitFormat.altitude(alt, useImperialUnits)} ($src)"
    } ?: "ALT --"
    val altShort = telemetry.altitudeMeters?.let { AegisUnitFormat.altitude(it, useImperialUnits) } ?: "--"

    val baroShort = if (telemetry.barometerAvailable) {
        telemetry.pressureHpa?.let { AegisUnitFormat.pressure(it, useImperialUnits) } ?: "BARO"
    } else {
        null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("telemetry_bento_grid"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (compactExpandable) {
            // Compact single-row live telemetry ribbon — tap to expand into full 2x2 Bento grid
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(AegisShapes.Pill)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                colors.surfaceContainerHigh.copy(alpha = 0.9f),
                                colors.surfaceContainerLow.copy(alpha = 0.92f),
                            ),
                        ),
                    )
                    .border(
                        AegisShapes.BorderWidth,
                        if (telemetry.stormDropWarning) colors.warning.copy(alpha = 0.65f) else colors.outlineSubtle,
                        AegisShapes.Pill,
                    )
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("telemetry_expand_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CompactTelemetryChip(
                    icon = Icons.Filled.Explore,
                    value = headingShort,
                    tint = headingTint,
                )
                CompactDivider()
                CompactTelemetryChip(
                    icon = if (telemetry.mode == TelemetryMode.PERMISSION_DENIED) Icons.Filled.GpsOff else Icons.Filled.GpsFixed,
                    value = coordShort,
                    tint = coordTint,
                )
                CompactDivider()
                CompactTelemetryChip(
                    icon = Icons.Filled.Landscape,
                    value = altShort,
                    tint = colors.textPrimary,
                )
                if (baroShort != null) {
                    CompactDivider()
                    CompactTelemetryChip(
                        icon = if (telemetry.stormDropWarning) Icons.Filled.Warning else Icons.Filled.Speed,
                        value = baroShort,
                        tint = if (telemetry.stormDropWarning) colors.warning else colors.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Box(modifier = Modifier.weight(1f))
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse telemetry grid" else "Expand telemetry grid",
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BentoTile(
                        label = "COMPASS",
                        value = headingValue,
                        icon = Icons.Filled.Explore,
                        accentColor = headingTint,
                        testTag = "bento_heading",
                        onClick = onTileClick,
                        modifier = Modifier.weight(1f),
                    )
                    BentoTile(
                        label = if (telemetry.mode == TelemetryMode.ESTIMATED) "ESTIMATED (DR)" else "POSITION",
                        value = coordValue,
                        icon = if (telemetry.mode == TelemetryMode.PERMISSION_DENIED) Icons.Filled.GpsOff else Icons.Filled.GpsFixed,
                        accentColor = coordTint,
                        testTag = "bento_position",
                        onClick = {
                            if (telemetry.mode == TelemetryMode.PERMISSION_DENIED) {
                                onFixPermissionClick()
                            } else {
                                onTileClick()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BentoTile(
                        label = "ALTITUDE",
                        value = altText,
                        icon = Icons.Filled.Landscape,
                        accentColor = colors.textPrimary,
                        testTag = "bento_altitude",
                        onClick = onTileClick,
                        modifier = Modifier.weight(1f),
                    )

                    if (telemetry.barometerAvailable) {
                        val baroText = if (telemetry.pressureHpa != null) {
                            val trend = telemetry.pressureTrend3hHpa?.let { t ->
                                " " + AegisUnitFormat.pressureTrend(t, useImperialUnits)
                            } ?: ""
                            "${AegisUnitFormat.pressure(telemetry.pressureHpa, useImperialUnits)}$trend"
                        } else {
                            "BARO READY"
                        }
                        val baroTint = if (telemetry.stormDropWarning) colors.warning else colors.textPrimary
                        BentoTile(
                            label = if (telemetry.stormDropWarning) "STORM DROP ⚠" else "BAROMETER",
                            value = baroText,
                            icon = if (telemetry.stormDropWarning) Icons.Filled.Warning else Icons.Filled.Speed,
                            accentColor = baroTint,
                            testTag = "bento_barometer",
                            onClick = onTileClick,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactTelemetryChip(
    icon: ImageVector,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val type = AegisTheme.typography
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(13.dp))
        Text(
            text = value,
            style = type.log.copy(fontWeight = FontWeight.Bold),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CompactDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(14.dp)
            .background(AegisTheme.colors.outlineSubtle),
    )
}

@Composable
private fun BentoTile(
    label: String,
    value: String,
    icon: ImageVector,
    accentColor: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography

    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 72.dp)
            .clip(AegisShapes.BentoTile)
            .background(
                Brush.verticalGradient(
                    listOf(
                        colors.surfaceContainerHigh.copy(alpha = 0.86f),
                        colors.surfaceContainerLow.copy(alpha = 0.92f),
                    ),
                ),
            )
            .border(AegisShapes.BorderWidth, accentColor.copy(alpha = 0.34f), AegisShapes.BentoTile)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = type.log.copy(fontWeight = FontWeight.Bold),
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier
                .width(22.dp)
                .height(2.dp)
                .clip(AegisShapes.Capsule)
                .background(accentColor)
                .alpha(0.85f),
        )
        Text(
            text = value,
            style = type.telemetryMedium,
            color = accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Preview(name = "Bento - Compact Ribbon", showBackground = true)
@Composable
private fun PreviewBentoCompact() {
    AegisTheme {
        TelemetryBentoGrid(
            telemetry = TelemetrySnapshot(
                headingDeg = 245.0,
                headingCardinal = "WSW",
                latitude = 12.9716,
                longitude = 77.5946,
                altitudeMeters = 912.0,
                satsUsed = 9,
                mode = TelemetryMode.GNSS,
                barometerAvailable = true,
                pressureHpa = 1008.4f,
                pressureTrend3hHpa = -3.4f,
                stormDropWarning = true,
            ),
            onTileClick = {},
            onFixPermissionClick = {},
            compactExpandable = true,
        )
    }
}

@Preview(name = "Bento - Expanded Night Red", showBackground = true)
@Composable
private fun PreviewBentoNightRed() {
    AegisTheme(nightRedMode = true) {
        TelemetryBentoGrid(
            telemetry = TelemetrySnapshot(
                headingDeg = 180.0,
                headingCardinal = "S",
                mode = TelemetryMode.ESTIMATED,
                latitude = 12.9716,
                longitude = 77.5946,
                altitudeMeters = 910.0,
                pressureHpa = 1012.1f,
            ),
            onTileClick = {},
            onFixPermissionClick = {},
            compactExpandable = false,
        )
    }
}
