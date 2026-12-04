package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.ui.state.TelemetryMode
import com.example.ui.state.TelemetrySnapshot
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import java.util.Locale

@Composable
fun TelemetryBentoGrid(
    telemetry: TelemetrySnapshot,
    onTileClick: () -> Unit,
    onFixPermissionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("telemetry_bento_grid"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Tile 1: Compass Heading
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
            BentoTile(
                label = "COMPASS",
                value = headingValue,
                icon = Icons.Filled.Explore,
                accentColor = headingTint,
                testTag = "bento_heading",
                onClick = onTileClick,
                modifier = Modifier.weight(1f),
            )

            // Tile 2: GNSS / Estimated Position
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
            val coordTint = when (telemetry.mode) {
                TelemetryMode.GNSS -> colors.secondary
                TelemetryMode.ESTIMATED -> colors.warning
                TelemetryMode.PERMISSION_DENIED -> colors.error
                TelemetryMode.NO_FIX -> colors.textSecondary
            }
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

        // Row 2: Altitude + Barometer (Gracefully hides Barometer tile if TYPE_PRESSURE absent)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val altText = telemetry.altitudeMeters?.let { alt ->
                val src = if (telemetry.barometerAvailable) "baro" else "GNSS"
                "${alt.toInt()} m ($src)"
            } ?: "ALT -- m"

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
                        val arrow = if (t < -0.3f) "↓" else if (t > 0.3f) "↑" else "→"
                        String.format(Locale.US, " %s %.1f/3h", arrow, t)
                    } ?: ""
                    String.format(Locale.US, "%.1f hPa%s", telemetry.pressureHpa, trend)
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
            .defaultMinSize(minHeight = 74.dp)
            .clip(AegisShapes.BentoTile)
            .background(colors.surfaceContainerHigh.copy(alpha = 0.72f))
            .border(AegisShapes.BorderWidth, accentColor.copy(alpha = 0.30f), AegisShapes.BentoTile)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp)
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
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = label,
                style = type.log,
                color = colors.textSecondary,
            )
        }
        androidx.compose.foundation.layout.Box(
            Modifier.width(24.dp).height(2.dp).clip(AegisShapes.Pill).background(accentColor).alpha(0.8f),
        )
        Text(
            text = value,
            style = type.telemetryMedium,
            color = accentColor,
        )
    }
}

@Preview(name = "Bento - GNSS Locked + Storm Warning", showBackground = true)
@Composable
private fun PreviewBentoLocked() {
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
        )
    }
}

@Preview(name = "Bento - Barometer Absent + Permission Denied", showBackground = true)
@Composable
private fun PreviewBentoNoBaroPermDenied() {
    AegisTheme {
        TelemetryBentoGrid(
            telemetry = TelemetrySnapshot(
                compassCalNeeded = true,
                mode = TelemetryMode.PERMISSION_DENIED,
                barometerAvailable = false,
            ),
            onTileClick = {},
            onFixPermissionClick = {},
        )
    }
}

@Preview(name = "Bento - Night Red", showBackground = true)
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
        )
    }
}
