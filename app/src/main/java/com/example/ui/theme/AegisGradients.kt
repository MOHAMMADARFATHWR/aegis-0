package com.example.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.state.AppOperatingMode

/**
 * Cohesive atmospheric gradient system tailored to AEGIS-0.
 *
 * Delivers rich, visibly layered multi-stop gradients in BOTH Normal Mode and Night-Red Mode:
 * - Field Mode (Normal): deep steel-navy twilight fading through midnight slate with warm amber & cyan-sky blooms.
 * - Everyday Mode (Normal): lush alpine-teal twilight fading softly into obsidian with emerald horizon warmth.
 * - SOS Armed: deep tactical crimson-slate atmospheric tint without compromising AAA text legibility.
 * - Night-Red Mode: rich velvet-crimson gradients strictly on the red channel (zero green/blue light emission).
 */
object AegisGradients {

    fun canvasBase(
        colors: AegisExtendedColors,
        topColor: Color = colors.gradientTop,
        bottomTint: Color = colors.gradientBottom,
    ): Brush = Brush.verticalGradient(
        0.0f to topColor,
        0.34f to colors.gradientMid,
        0.72f to bottomTint,
        1.0f to colors.surfaceBase,
    )

    fun topColorFor(
        colors: AegisExtendedColors,
        operatingMode: AppOperatingMode,
        isSosArmed: Boolean,
    ): Color = when {
        isSosArmed -> colors.gradientSosTop
        operatingMode == AppOperatingMode.EVERYDAY -> colors.gradientEverydayTop
        else -> colors.gradientTop
    }

    fun statusStrip(
        colors: AegisExtendedColors,
        isRfSilent: Boolean,
    ): Brush = if (isRfSilent) {
        Brush.verticalGradient(
            0.0f to colors.error.copy(alpha = 0.30f),
            0.60f to colors.errorTint,
            1.0f to colors.surfaceBase.copy(alpha = 0.65f),
        )
    } else {
        Brush.verticalGradient(
            0.0f to colors.gradientTop.copy(alpha = 0.94f),
            0.58f to colors.gradientMid.copy(alpha = 0.80f),
            1.0f to colors.surfaceBase.copy(alpha = 0.36f),
        )
    }

    fun sheetSurface(colors: AegisExtendedColors): Brush = Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to colors.gradientTop,
            0.38f to colors.gradientMid,
            0.76f to colors.gradientBottom,
            1.0f to colors.surfaceBase,
        ),
        start = Offset(0f, 0f),
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    )

    fun sectionCard(colors: AegisExtendedColors): Brush = Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to colors.gradientTop.copy(alpha = if (colors.isNightRed) 0.56f else 0.52f),
            0.46f to colors.surfaceContainerLow.copy(alpha = 0.90f),
            1.0f to colors.surfaceBase.copy(alpha = 0.94f),
        ),
        start = Offset(0f, 0f),
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    )

    fun rowSurface(colors: AegisExtendedColors): Brush = Brush.horizontalGradient(
        0.0f to colors.surfaceElevated.copy(alpha = if (colors.isNightRed) 0.88f else 0.84f),
        0.55f to colors.surfaceContainerHigh.copy(alpha = 0.90f),
        1.0f to colors.surfaceContainerLow.copy(alpha = 0.94f),
    )

    fun selectedTile(colors: AegisExtendedColors, accent: Color): Brush = Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to accent.copy(alpha = if (colors.isNightRed) 0.32f else 0.26f),
            0.55f to accent.copy(alpha = if (colors.isNightRed) 0.16f else 0.12f),
            1.0f to colors.surfaceContainerHigh.copy(alpha = 0.92f),
        ),
        start = Offset(0f, 0f),
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    )

    fun floatingDock(colors: AegisExtendedColors): Brush = Brush.verticalGradient(
        0.0f to colors.gradientTop.copy(alpha = if (colors.isNightRed) 0.92f else 0.88f),
        0.48f to colors.surfaceContainerHigh.copy(alpha = 0.94f),
        1.0f to colors.surfaceContainerLow.copy(alpha = 0.97f),
    )

    fun navRail(colors: AegisExtendedColors): Brush = Brush.verticalGradient(
        0.0f to colors.gradientTop.copy(alpha = 0.94f),
        0.48f to colors.gradientMid.copy(alpha = 0.92f),
        1.0f to colors.surfaceBase.copy(alpha = 0.96f),
    )

    fun elevatedCard(colors: AegisExtendedColors): Brush = Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to colors.gradientTop.copy(alpha = if (colors.isNightRed) 0.68f else 0.62f),
            0.42f to colors.surfaceContainerHigh.copy(alpha = 0.90f),
            1.0f to colors.surfaceContainerLow.copy(alpha = 0.95f),
        ),
        start = Offset(0f, 0f),
        end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    )

    fun subtleRibbon(colors: AegisExtendedColors): Brush = Brush.horizontalGradient(
        0.0f to colors.gradientTop.copy(alpha = if (colors.isNightRed) 0.78f else 0.74f),
        0.52f to colors.surfaceContainerHigh.copy(alpha = 0.88f),
        1.0f to colors.surfaceContainerLow.copy(alpha = 0.92f),
    )

    fun bottomSheetContainer(colors: AegisExtendedColors): Brush = Brush.verticalGradient(
        0.0f to colors.gradientTop.copy(alpha = if (colors.isNightRed) 0.82f else 0.74f),
        0.34f to colors.gradientMid.copy(alpha = 0.94f),
        1.0f to colors.surfaceBase,
    )
}
