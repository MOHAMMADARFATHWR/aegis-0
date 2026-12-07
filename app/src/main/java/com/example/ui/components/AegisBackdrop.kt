package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.state.AppOperatingMode
import com.example.ui.theme.AegisGradients
import com.example.ui.theme.AegisMotion
import com.example.ui.theme.AegisTheme

/**
 * Rich atmospheric OLED-conscious backdrop for AEGIS-0.
 *
 * Layers a smooth multi-stop gradient with wide, feathered radial horizon blooms that adapt
 * visibly to Field Mode, Everyday Mode, SOS Armed, and scotopic Night-Red Mode,
 * accented by a quiet tactical hairline grid and concentric contour arcs.
 */
@Composable
fun AegisBackdrop(
    operatingMode: AppOperatingMode = AppOperatingMode.FIELD,
    isSosArmed: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = AegisTheme.colors
    val reducedMotion = AegisTheme.reducedMotion
    val colorAnimSpec = AegisMotion.expressiveSpring<Color>(reducedMotion)

    val topStop by animateColorAsState(
        targetValue = AegisGradients.topColorFor(colors, operatingMode, isSosArmed),
        animationSpec = colorAnimSpec,
        label = "backdrop_top_stop",
    )

    val primaryAura by animateColorAsState(
        targetValue = when {
            isSosArmed -> colors.error
            operatingMode == AppOperatingMode.EVERYDAY -> colors.gradientAccentSecondary
            else -> colors.gradientAccentPrimary
        },
        animationSpec = colorAnimSpec,
        label = "backdrop_primary_aura",
    )

    val secondaryAura by animateColorAsState(
        targetValue = when {
            isSosArmed -> colors.warning
            operatingMode == AppOperatingMode.EVERYDAY -> colors.gradientAccentHorizon
            else -> colors.gradientAccentSecondary
        },
        animationSpec = colorAnimSpec,
        label = "backdrop_secondary_aura",
    )

    val horizonAura by animateColorAsState(
        targetValue = if (isSosArmed) colors.error else colors.gradientAccentHorizon,
        animationSpec = colorAnimSpec,
        label = "backdrop_horizon_aura",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                AegisGradients.canvasBase(
                    colors = colors,
                    topColor = topStop,
                ),
            ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (size.width <= 0f || size.height <= 0f || size.minDimension <= 0f) return@Canvas

            val nightRed = colors.isNightRed

            // 1. Wide upper-right atmospheric horizon bloom (silky multi-stop falloff)
            val upperRightAnchor = Offset(size.width * 0.88f, size.height * 0.08f)
            val upperRightRadius = (size.maxDimension * 0.74f).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to primaryAura.copy(alpha = if (nightRed) 0.28f else 0.26f),
                        0.34f to primaryAura.copy(alpha = if (nightRed) 0.15f else 0.14f),
                        0.68f to primaryAura.copy(alpha = if (nightRed) 0.05f else 0.05f),
                        1.0f to Color.Transparent,
                    ),
                    center = upperRightAnchor,
                    radius = upperRightRadius,
                ),
                radius = upperRightRadius,
                center = upperRightAnchor,
            )

            // 2. Soft upper-left twilight glow for balanced full-width top depth
            val upperLeftAnchor = Offset(size.width * 0.08f, size.height * 0.10f)
            val upperLeftRadius = (size.maxDimension * 0.56f).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to horizonAura.copy(alpha = if (nightRed) 0.18f else 0.20f),
                        0.45f to horizonAura.copy(alpha = if (nightRed) 0.08f else 0.09f),
                        1.0f to Color.Transparent,
                    ),
                    center = upperLeftAnchor,
                    radius = upperLeftRadius,
                ),
                radius = upperLeftRadius,
                center = upperLeftAnchor,
            )

            // 3. Soft mid-left atmospheric mist for gentle diagonal depth
            val midLeftAnchor = Offset(size.width * 0.06f, size.height * 0.48f)
            val midLeftRadius = (size.maxDimension * 0.62f).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to horizonAura.copy(alpha = if (nightRed) 0.20f else 0.20f),
                        0.42f to horizonAura.copy(alpha = if (nightRed) 0.09f else 0.09f),
                        1.0f to Color.Transparent,
                    ),
                    center = midLeftAnchor,
                    radius = midLeftRadius,
                ),
                radius = midLeftRadius,
                center = midLeftAnchor,
            )

            // 4. Soft bottom-left/center ambient lift behind the floating navigation dock
            val lowerAnchor = Offset(size.width * 0.26f, size.height * 0.92f)
            val lowerRadius = (size.maxDimension * 0.66f).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to secondaryAura.copy(alpha = if (nightRed) 0.24f else 0.22f),
                        0.40f to secondaryAura.copy(alpha = if (nightRed) 0.11f else 0.10f),
                        0.76f to secondaryAura.copy(alpha = if (nightRed) 0.035f else 0.035f),
                        1.0f to Color.Transparent,
                    ),
                    center = lowerAnchor,
                    radius = lowerRadius,
                ),
                radius = lowerRadius,
                center = lowerAnchor,
            )

            // 5. Delicate tactical coordinate grid
            val gridStep = 44.dp.toPx()
            if (gridStep > 0f) {
                val gridColor = colors.textSecondary.copy(alpha = if (nightRed) 0.026f else 0.032f)
                var x = 0f
                while (x < size.width) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 0.6f)
                    x += gridStep
                }
                var y = 0f
                while (y < size.height) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 0.6f)
                    y += gridStep
                }
            }

            // 6. Subtle upper-right concentric radar contour arcs
            val contourAnchor = Offset(size.width * 0.94f, size.height * 0.06f)
            val arcColor = primaryAura.copy(alpha = if (nightRed) 0.065f else 0.08f)
            listOf(0.28f, 0.48f, 0.72f).forEach { factor ->
                val ringRadius = (size.minDimension * factor).coerceAtLeast(1f)
                drawCircle(
                    color = arcColor,
                    radius = ringRadius,
                    center = contourAnchor,
                    style = Stroke(width = 0.9.dp.toPx()),
                )
            }
        }
    }
}
