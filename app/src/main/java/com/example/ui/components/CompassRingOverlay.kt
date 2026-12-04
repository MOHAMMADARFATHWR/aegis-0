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
    compact: Boolean = false,
    rotateMapWithHeading: Boolean = false,
    onToggleMapHeadingUp: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val type = AegisTheme.typography
    val effectiveHeading = headingDeg ?: 0.0
    val cardinal = if (headingDeg != null) GeoMath.cardinalDirection(headingDeg) else "--"

    val dialBoxSize = if (compact) 118.dp else 164.dp
    val canvasSize = if (compact) 102.dp else 144.dp
    val dialAlpha = if (compact) 0.88f else 0.78f

    Column(
        modifier = modifier.testTag("compass_ring_overlay"),
        horizontalAlignment = if (compact) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(dialBoxSize)
                .clip(AegisShapes.BentoTile)
                .background(colors.surfaceBase.copy(alpha = dialAlpha))
                .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.BentoTile),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(canvasSize)) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val ringInset = if (compact) 6.dp.toPx() else 8.dp.toPx()
                val radius = size.minDimension / 2f - ringInset

                drawCircle(
                    color = colors.outlineSubtle,
                    radius = radius,
                    center = center,
                    style = Stroke(width = if (compact) 1.5.dp.toPx() else 2.dp.toPx()),
                )

                // Stationary top lubber triangle
                val lubberHeight = if (compact) 4.dp.toPx() else 6.dp.toPx()
                val lubberHalfWidth = if (compact) 4.dp.toPx() else 6.dp.toPx()
                val lubber = Path().apply {
                    moveTo(center.x, center.y - radius - lubberHeight)
                    lineTo(center.x - lubberHalfWidth, center.y - radius + 3.dp.toPx())
                    lineTo(center.x + lubberHalfWidth, center.y - radius + 3.dp.toPx())
                    close()
                }
                drawPath(lubber, color = colors.primary)

                // Rotating compass tick ring (counter-rotated so North tick tracks world North)
                rotate(degrees = -effectiveHeading.toFloat(), pivot = center) {
                    val step = if (compact) 30 else 15
                    for (deg in 0 until 360 step step) {
                        val rad = Math.toRadians(deg.toDouble() - 90.0)
                        val isCardinal = deg % 90 == 0
                        val tickLen = when {
                            isCardinal && compact -> 8.dp.toPx()
                            isCardinal -> 12.dp.toPx()
                            compact -> 4.dp.toPx()
                            else -> 6.dp.toPx()
                        }
                        val innerR = radius - tickLen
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
                            strokeWidth = if (isCardinal) 2.5.dp.toPx() else 1.25.dp.toPx(),
                        )
                    }

                    // Prominent red North pointer triangle inside the ring at 0°
                    val northTipR = radius - 2.dp.toPx()
                    val northBaseR = radius - if (compact) 9.dp.toPx() else 13.dp.toPx()
                    val northHalfSpread = if (compact) 3.5.dp.toPx() else 4.5.dp.toPx()
                    val northArrow = Path().apply {
                        moveTo(center.x, center.y - northTipR)
                        lineTo(center.x - northHalfSpread, center.y - northBaseR)
                        lineTo(center.x + northHalfSpread, center.y - northBaseR)
                        close()
                    }
                    drawPath(northArrow, color = colors.error)

                    // Target bearing marker on compass ring if navigating
                    if (targetBearingDeg != null) {
                        val tRad = Math.toRadians(targetBearingDeg - 90.0)
                        val markerPos = Offset(
                            center.x + ((radius - if (compact) 11.dp.toPx() else 16.dp.toPx()) * cos(tRad)).toFloat(),
                            center.y + ((radius - if (compact) 11.dp.toPx() else 16.dp.toPx()) * sin(tRad)).toFloat(),
                        )
                        drawCircle(
                            color = colors.secondary,
                            radius = if (compact) 4.dp.toPx() else 6.dp.toPx(),
                            center = markerPos,
                        )
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (headingDeg != null) "${headingDeg.toInt()}°" else "--°",
                    style = if (compact) type.telemetryMedium else type.telemetryLarge,
                    color = colors.primary,
                )
                Text(
                    text = "$cardinal • ${if (trueNorth) "TRUE" else "MAG"}",
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                )
                if (!compact) {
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
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(AegisShapes.Pill)
                    .background(colors.surfaceContainerHigh.copy(alpha = 0.92f))
                    .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Pill)
                    .clickable(onClick = onToggleTrueMagnetic)
                    .padding(horizontal = if (compact) 10.dp else 12.dp, vertical = 8.dp)
                    .testTag("compass_true_mag_toggle"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (compact) {
                        if (trueNorth) "TRUE" else "MAG"
                    } else {
                        if (trueNorth) "T | M  [TRUE]" else "T | M  [MAG]"
                    },
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.primary,
                )
            }

            if (onToggleMapHeadingUp != null) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(if (rotateMapWithHeading) AegisShapes.MorphedActive else AegisShapes.Pill)
                        .background(
                            if (rotateMapWithHeading) colors.primaryTint else colors.surfaceContainerHigh.copy(alpha = 0.92f),
                        )
                        .border(
                            AegisShapes.BorderWidth,
                            if (rotateMapWithHeading) colors.primary else colors.outlineSubtle,
                            if (rotateMapWithHeading) AegisShapes.MorphedActive else AegisShapes.Pill,
                        )
                        .clickable(onClick = onToggleMapHeadingUp)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("compass_heading_up_toggle"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (rotateMapWithHeading) "HDG UP" else "N UP",
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = if (rotateMapWithHeading) colors.primary else colors.textPrimary,
                    )
                }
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

@Preview(name = "CompassRing - Compact Map Overlay", showBackground = true)
@Composable
private fun PreviewCompassRingCompact() {
    AegisTheme {
        CompassRingOverlay(
            headingDeg = 64.0,
            trueNorth = true,
            declinationDeg = 13.2f,
            declinationUnknown = false,
            calibrationNeeded = false,
            targetBearingDeg = 120.0,
            compact = true,
            rotateMapWithHeading = true,
            onToggleTrueMagnetic = {},
            onToggleMapHeadingUp = {},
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
