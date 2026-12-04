package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AegisTheme

/** Quiet ambient depth and a barely visible field grid behind the main surfaces. */
@Composable
fun AegisBackdrop(modifier: Modifier = Modifier) {
    val colors = AegisTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(colors.surfaceBase, colors.surfaceContainerLow.copy(alpha = 0.58f), colors.surfaceBase),
                ),
            ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val gridStep = 42.dp.toPx()
            val gridColor = colors.textSecondary.copy(alpha = if (colors.isNightRed) 0.025f else 0.035f)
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

            val glowRadius = size.minDimension * 0.82f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(colors.primary.copy(alpha = if (colors.isNightRed) 0.055f else 0.075f), colors.primary.copy(alpha = 0f)),
                    center = Offset(size.width * 0.92f, size.height * 0.04f),
                    radius = glowRadius,
                ),
                radius = glowRadius,
                center = Offset(size.width * 0.92f, size.height * 0.04f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(colors.secondary.copy(alpha = 0.035f), colors.secondary.copy(alpha = 0f)),
                    center = Offset(size.width * 0.08f, size.height * 0.86f),
                    radius = glowRadius * 0.7f,
                ),
                radius = glowRadius * 0.7f,
                center = Offset(size.width * 0.08f, size.height * 0.86f),
            )
        }
    }
}
