package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.hal.GeoMath
import com.example.ui.theme.AegisMotion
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
    val reducedMotion = AegisTheme.reducedMotion
    val safeHeadingDeg = headingDeg?.takeIf { it.isFinite() }
    val rawHeading = (safeHeadingDeg ?: 0.0).toFloat()
    val cardinal = if (safeHeadingDeg != null) GeoMath.cardinalDirection(safeHeadingDeg) else "--"

    // Shortest-path unwrapped angle so the dial never spins 359° across 0° North
    var unwrappedHeading by remember { mutableFloatStateOf(rawHeading) }
    LaunchedEffect(rawHeading) {
        val delta = ((rawHeading - (unwrappedHeading % 360f)) + 540f) % 360f - 180f
        if (delta.isFinite()) {
            unwrappedHeading += delta
        }
    }
    val smoothHeading by animateFloatAsState(
        targetValue = unwrappedHeading,
        animationSpec = AegisMotion.spatialSpring(reducedMotion),
        label = "compass_heading_rotation",
    )

    val dialDiameter = if (compact) 114.dp else 196.dp
    val canvasDiameter = if (compact) 104.dp else 182.dp

    Column(
        modifier = modifier.testTag("compass_ring_overlay"),
        horizontalAlignment = if (compact) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(dialDiameter)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            colors.surfaceContainerHigh.copy(alpha = if (compact) 0.90f else 0.92f),
                            colors.surfaceBase.copy(alpha = if (compact) 0.92f else 0.96f),
                        ),
                    ),
                )
                .border(
                    width = 1.5.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            colors.outlineHighlight,
                            colors.outlineSubtle,
                            colors.primary.copy(alpha = 0.3f),
                        ),
                    ),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(canvasDiameter)) {
                if (size.minDimension <= 0f) return@Canvas
                val center = Offset(size.width / 2f, size.height / 2f)
                val ringInset = if (compact) 6.dp.toPx() else 10.dp.toPx()
                val radius = (size.minDimension / 2f - ringInset).coerceAtLeast(1f)

                // Outer bezel ring + subtle inner track ring
                drawCircle(
                    color = colors.outlineSubtle,
                    radius = radius,
                    center = center,
                    style = Stroke(width = if (compact) 1.5.dp.toPx() else 2.dp.toPx()),
                )
                if (!compact) {
                    drawCircle(
                        color = colors.outlineSubtle.copy(alpha = 0.45f),
                        radius = radius - 16.dp.toPx(),
                        center = center,
                        style = Stroke(width = 0.8.dp.toPx()),
                    )
                }

                // Stationary top lubber chevron
                val lubberHeight = if (compact) 5.dp.toPx() else 7.dp.toPx()
                val lubberHalfWidth = if (compact) 4.dp.toPx() else 6.dp.toPx()
                val lubber = Path().apply {
                    moveTo(center.x, center.y - radius - lubberHeight + 2.dp.toPx())
                    lineTo(center.x - lubberHalfWidth, center.y - radius + 3.dp.toPx())
                    lineTo(center.x + lubberHalfWidth, center.y - radius + 3.dp.toPx())
                    close()
                }
                drawPath(lubber, color = colors.primary)

                // Target bearing guidance arc from top lubber to target bearing
                if (targetBearingDeg != null) {
                    val relBearing = ((targetBearingDeg.toFloat() - smoothHeading) % 360f + 540f) % 360f - 180f
                    drawArc(
                        color = colors.secondary.copy(alpha = 0.72f),
                        startAngle = -90f,
                        sweepAngle = relBearing,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(
                            width = if (compact) 2.5.dp.toPx() else 3.5.dp.toPx(),
                            cap = StrokeCap.Round,
                        ),
                    )
                }

                // Rotating compass tick ring (counter-rotated so North tick tracks world North)
                rotate(degrees = -smoothHeading, pivot = center) {
                    val step = if (compact) 15 else 5
                    for (deg in 0 until 360 step step) {
                        val rad = Math.toRadians(deg.toDouble() - 90.0)
                        val isCardinal = deg % 90 == 0
                        val isMajor = deg % 30 == 0
                        val tickLen = when {
                            isCardinal && compact -> 8.dp.toPx()
                            isCardinal -> 13.dp.toPx()
                            isMajor && compact -> 5.dp.toPx()
                            isMajor -> 8.dp.toPx()
                            else -> 4.dp.toPx()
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
                            color = when {
                                deg == 0 -> colors.error
                                isCardinal -> colors.primary
                                isMajor -> colors.textSecondary
                                else -> colors.outlineHighlight
                            },
                            start = start,
                            end = end,
                            strokeWidth = when {
                                isCardinal -> 2.4.dp.toPx()
                                isMajor -> 1.4.dp.toPx()
                                else -> 0.85.dp.toPx()
                            },
                            cap = StrokeCap.Round,
                        )
                    }

                    // Prominent red North pointer triangle inside the ring at 0°
                    val northTipR = radius - 1.5.dp.toPx()
                    val northBaseR = radius - if (compact) 9.dp.toPx() else 14.dp.toPx()
                    val northHalfSpread = if (compact) 3.5.dp.toPx() else 5.dp.toPx()
                    val northArrow = Path().apply {
                        moveTo(center.x, center.y - northTipR)
                        lineTo(center.x - northHalfSpread, center.y - northBaseR)
                        lineTo(center.x + northHalfSpread, center.y - northBaseR)
                        close()
                    }
                    drawPath(northArrow, color = colors.error)

                    // Target bearing marker dot on compass ring if navigating
                    if (targetBearingDeg != null) {
                        val tRad = Math.toRadians(targetBearingDeg - 90.0)
                        val markerR = radius - if (compact) 11.dp.toPx() else 16.dp.toPx()
                        val markerPos = Offset(
                            center.x + (markerR * cos(tRad)).toFloat(),
                            center.y + (markerR * sin(tRad)).toFloat(),
                        )
                        drawCircle(
                            color = colors.secondary.copy(alpha = 0.28f),
                            radius = if (compact) 7.dp.toPx() else 9.dp.toPx(),
                            center = markerPos,
                        )
                        drawCircle(
                            color = colors.secondary,
                            radius = if (compact) 4.dp.toPx() else 5.5.dp.toPx(),
                            center = markerPos,
                        )
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = if (headingDeg != null) "${headingDeg.toInt()}°" else "--°",
                    style = if (compact) {
                        type.telemetryMedium.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    } else {
                        type.telemetryLarge.copy(fontSize = 36.sp)
                    },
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

        // Integrated segmented toggle capsule directly beneath dial
        Row(
            modifier = Modifier
                .clip(AegisShapes.Capsule)
                .background(colors.surfaceContainerHigh.copy(alpha = 0.92f))
                .border(AegisShapes.BorderWidth, colors.outlineSubtle, AegisShapes.Capsule)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                    .clip(AegisShapes.Capsule)
                    .background(colors.primaryTint)
                    .border(AegisShapes.BorderWidth, colors.primary.copy(alpha = 0.45f), AegisShapes.Capsule)
                    .clickable(onClick = onToggleTrueMagnetic)
                    .padding(horizontal = if (compact) 10.dp else 14.dp, vertical = 8.dp)
                    .testTag("compass_true_mag_toggle"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (compact) {
                        if (trueNorth) "TRUE" else "MAG"
                    } else {
                        if (trueNorth) "TRUE NORTH" else "MAG NORTH"
                    },
                    style = type.log.copy(fontWeight = FontWeight.Bold),
                    color = colors.primary,
                )
            }

            if (onToggleMapHeadingUp != null) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                        .clip(AegisShapes.Capsule)
                        .background(if (rotateMapWithHeading) colors.secondaryTint else colors.surfaceContainerLow)
                        .border(
                            AegisShapes.BorderWidth,
                            if (rotateMapWithHeading) colors.secondary.copy(alpha = 0.55f) else colors.outlineSubtle,
                            AegisShapes.Capsule,
                        )
                        .clickable(onClick = onToggleMapHeadingUp)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("compass_heading_up_toggle"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (rotateMapWithHeading) "HDG UP" else "N UP",
                        style = type.log.copy(fontWeight = FontWeight.Bold),
                        color = if (rotateMapWithHeading) colors.secondary else colors.textPrimary,
                    )
                }
            }
        }

        if (calibrationNeeded) {
            Row(
                modifier = Modifier
                    .clip(AegisShapes.Capsule)
                    .background(colors.warningTint)
                    .border(AegisShapes.BorderWidth, colors.warning, AegisShapes.Capsule)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("compass_calibration_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Filled.Warning, contentDescription = null, tint = colors.warning, modifier = Modifier.size(15.dp))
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
