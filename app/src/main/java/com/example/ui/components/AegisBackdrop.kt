package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AegisTheme

/**
 * Quiet OLED-friendly tactical ambient backdrop with hairline grid,
 * subtle radar contour arcs, and corner luminance accents.
 */
@Composable
fun AegisBackdrop(modifier: Modifier = Modifier) {
    val colors = AegisTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        colors.surfaceBase,
                        colors.surfaceContainerLow.copy(alpha = 0.45f),
                        colors.surfaceBase,
                    ),
                ),
            ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (size.width <= 0f || size.height <= 0f || size.minDimension <= 0f) return@Canvas
            val gridStep = 44.dp.toPx()
            if (gridStep <= 0f) return@Canvas
            val gridColor = colors.textSecondary.copy(alpha = if (colors.isNightRed) 0.022f else 0.032f)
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

            // Subtle upper-right concentric tactical contour rings
            val anchor = Offset(size.width * 0.94f, size.height * 0.06f)
            val arcColor = colors.primary.copy(alpha = if (colors.isNightRed) 0.04f else 0.055f)
            listOf(0.28f, 0.48f, 0.72f).forEach { factor ->
                val ringRadius = (size.minDimension * factor).coerceAtLeast(1f)
                drawCircle(
                    color = arcColor,
                    radius = ringRadius,
                    center = anchor,
                    style = Stroke(width = 0.9.dp.toPx()),
                )
            }

            val glowRadius = (size.minDimension * 0.85f).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colors.primary.copy(alpha = if (colors.isNightRed) 0.045f else 0.085f),
                        colors.primary.copy(alpha = 0f),
                    ),
                    center = anchor,
                    radius = glowRadius,
                ),
                radius = glowRadius,
                center = anchor,
            )
            val secondaryGlowRadius = (glowRadius * 0.72f).coerceAtLeast(1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colors.secondary.copy(alpha = if (colors.isNightRed) 0.02f else 0.045f),
                        colors.secondary.copy(alpha = 0f),
                    ),
                    center = Offset(size.width * 0.06f, size.height * 0.88f),
                    radius = secondaryGlowRadius,
                ),
                radius = secondaryGlowRadius,
                center = Offset(size.width * 0.06f, size.height * 0.88f),
            )
        }
    }
}
