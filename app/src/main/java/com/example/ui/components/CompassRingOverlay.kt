package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.hal.GeoMath
import com.example.ui.theme.AegisShapes
import com.example.ui.theme.AegisTheme
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun CompassRingOverlay(
    headingDeg: Double?,
    trueNorth: Boolean,
    declinationDeg: Float?,
    declinationUnknown: Boolean,
    calibrationNeeded: Boolean,
    targetBearingDeg: Double? = null,
    onToggleTrueMagnetic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val effectiveHeading = headingDeg ?: 0.0
    val cardinal = if (headingDeg != null) GeoMath.cardinalDirection(headingDeg) else "--"

    Column(
        modifier = modifier.testTag("compass_ring_overlay"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(164.dp)
                .clip(AegisShapes.BentoTile)
                .background(colors.surfaceBase.copy(alpha = 0.78f))
                .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(144.dp)) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension / 2f - 8.dp.toPx()

                drawCircle(
                    color = colors.outlineSubtle,
                    radius = radius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx()),
                )

                // Stationary top lubber triangle
                val lubber = Path().apply {
                    moveTo(center.x, center.y - radius - 6.dp.toPx())
                    lineTo(center.x - 6.dp.toPx(), center.y - radius + 4.dp.toPx())
                    lineTo(center.x + 6.dp.toPx(), center.y - radius + 4.dp.toPx())
                    close()
                }
                drawPath(lubber, color = colors.primary)

                // Rotating compass tick ring
                rotate(degrees = -effectiveHeading.toFloat(), pivot = center) {
                    for (deg in 0 until 360 step 15) {
                        val rad = Math.toRadians(deg.toDouble() - 90.0)
                        val isCardinal = deg % 90 == 0
                        val innerR = radius - if (isCardinal) 12.dp.toPx() else 6.dp.toPx()
                        val start = Offset(
                            center.x + (innerR * cos(rad)).toFloat(),
                            center.y + (innerR * sin(rad)).toFloat(),
                        )
                        val end = Offset(
                            center.x + (radius * cos(rad)).toFloat(),
                            center.y + (radius * sin(rad)).toFloat(),
                        )
                        drawLine(
                            color = when (deg) {
                                0 -> colors.error
                                90, 180, 270 -> colors.primary
                                else -> colors.textSecondary
                            },
                            start = start,
                            end = end,
                            strokeWidth = if (isCardinal) 3.dp.toPx() else 1.5.dp.toPx(),
                        )
                    }

                    // Target bearing marker on compass ring if navigating
                    if (targetBearingDeg != null) {
                        val tRad = Math.toRadians(targetBearingDeg - 90.0)
                        val markerPos = Offset(
                            center.x + ((radius - 16.dp.toPx()) * cos(tRad)).toFloat(),
                            center.y + ((radius - 16.dp.toPx()) * sin(tRad)).toFloat(),
                        )
                        drawCircle(
                            color = colors.secondary,
                            radius = 6.dp.toPx(),
                            center = markerPos,
                        )
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (headingDeg != null) "${headingDeg.toInt()}°" else "--°",
                    style = type.telemetryLarge,
                    color = colors.primary,
                )
                Text(
                    text = "$cardinal • ${if (trueNorth) "TRUE" else "MAG"}",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                )
                val declText = when {
                    declinationUnknown -> "Decl ?"
                    declinationDeg != null -> String.format(Locale.US, "Decl %+.1f°", declinationDeg)
                    else -> ""
                }
                if (declText.isNotEmpty()) {
                    Text(text = declText, style = type.log, color = colors.textSecondary)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)
                    .clip(AegisShapes.Pill)
                    .background(colors.surfaceContainerHigh)
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                    .clickable(onClick = onToggleTrueMagnetic)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("compass_true_mag_toggle"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (trueNorth) "T | M  [TRUE]" else "T | M  [MAG]",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.primary,
                )
            }
        }

        if (calibrationNeeded) {
            Row(
                modifier = Modifier
                    .clip(AegisShapes.Pill)
                    .background(colors.warningTint)
                    .border(AegisShapes.BorderWidth, colors.warning, AegisShapes.Pill)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("compass_calibration_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Filled.Warning, contentDescription = null, tint = colors.warning, modifier = Modifier.size(16.dp))
                Text(
                    text = "Calibrate: figure-8",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.warning,
                )
            }
        }
    }
}

@Preview(name = "CompassRing - Tactical", showBackground = true)
@Composable
private fun PreviewCompassRingTactical() {
    AegisTheme {
        CompassRingOverlay(
            headingDeg = 245.0,
            trueNorth = true,
            declinationDeg = -1.4f,
            declinationUnknown = false,
            calibrationNeeded = true,
            targetBearingDeg = 212.0,
            onToggleTrueMagnetic = {},
        )
    }
}

@Preview(name = "CompassRing - NightRed", showBackground = true)
@Composable
private fun PreviewCompassRingNightRed() {
    AegisTheme(nightRedMode = true) {
        CompassRingOverlay(
            headingDeg = 18.0,
            trueNorth = false,
            declinationDeg = null,
            declinationUnknown = true,
            calibrationNeeded = false,
            onToggleTrueMagnetic = {},
        )
    }
}
