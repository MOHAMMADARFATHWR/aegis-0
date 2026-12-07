package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * AEGIS-0 Tactical Material 3 Expressive Color System (2025–2026)
 *
 * Designed for:
 * 1. True-OLED battery conservation (#050708 base turns off OLED subpixels).
 * 2. High outdoor sun-glare contrast (AAA >= 7:1 for primary text, AA >= 4.5:1 for secondary).
 * 3. Night-Vision Red-Shift (scotopic vision preservation, max pixel luminance <= #EF9A9A).
 */
object TacticalDarkPalette {
    val SurfaceBase = Color(0xFF050708)
    val SurfaceContainerLow = Color(0xFF0C1115)
    val SurfaceContainerHigh = Color(0xFF141C22)
    val SurfaceElevated = Color(0xFF1B262E)
    val OutlineSubtle = Color(0xFF24313A)
    val OutlineHighlight = Color(0xFF334552)

    val Primary = Color(0xFFF59E0B)
    val PrimaryTint = Color(0x24F59E0B)
    val OnPrimary = Color(0xFF050708)

    val Secondary = Color(0xFF10B981)
    val SecondaryTint = Color(0x2210B981)
    val OnSecondary = Color(0xFF050708)

    val Error = Color(0xFFEF4444)
    val ErrorTint = Color(0x29EF4444)
    val OnError = Color(0xFF050708)

    val Warning = Color(0xFFF97316)
    val WarningTint = Color(0x26F97316)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)

    // Lush atmospheric gradient stops (deep steel-navy twilight -> midnight slate -> obsidian abyss)
    val GradientTop = Color(0xFF1A3147)
    val GradientMid = Color(0xFF101F2E)
    val GradientBottom = Color(0xFF070E15)
    val GradientEverydayTop = Color(0xFF12363A)
    val GradientSosTop = Color(0xFF341219)
    val GradientAccentPrimary = Color(0xFFF59E0B)
    val GradientAccentSecondary = Color(0xFF10B981)
    val GradientAccentHorizon = Color(0xFF38BDF8)
}

object NightRedPalette {
    val SurfaceBase = Color(0xFF050000)
    val SurfaceContainerLow = Color(0xFF0D0303)
    val SurfaceContainerHigh = Color(0xFF170606)
    val SurfaceElevated = Color(0xFF210909)
    val OutlineSubtle = Color(0xFF4A1111)
    val OutlineHighlight = Color(0xFF7A1E1E)

    // All accents collapse to deep red steps; max luminance <= #EF9A9A.
    val Primary = Color(0xFFD32F2F)
    val PrimaryTint = Color(0x26D32F2F)
    val OnPrimary = Color(0xFF050000)

    val Secondary = Color(0xFFB71C1C)
    val SecondaryTint = Color(0x26B71C1C)
    val OnSecondary = Color(0xFFEF9A9A)

    val Error = Color(0xFFD32F2F)
    val ErrorTint = Color(0x2E7F1D1D)
    val OnError = Color(0xFF050000)

    val Warning = Color(0xFFB71C1C)
    val WarningTint = Color(0x267F1D1D)

    val TextPrimary = Color(0xFFEF9A9A)
    val TextSecondary = Color(0xFFE57373)

    // Strictly red-only scotopic gradient stops (zero green/blue channels, rich velvet crimson)
    val GradientTop = Color(0xFF420000)
    val GradientMid = Color(0xFF230000)
    val GradientBottom = Color(0xFF0A0000)
    val GradientEverydayTop = Color(0xFF3A0000)
    val GradientSosTop = Color(0xFF560000)
    val GradientAccentPrimary = Color(0xFFE00000)
    val GradientAccentSecondary = Color(0xFFA80000)
    val GradientAccentHorizon = Color(0xFFC80000)
}

@Immutable
data class AegisExtendedColors(
    val isNightRed: Boolean,
    val surfaceBase: Color,
    val surfaceContainerLow: Color,
    val surfaceContainerHigh: Color,
    val surfaceElevated: Color,
    val outlineSubtle: Color,
    val outlineHighlight: Color,
    val primary: Color,
    val primaryTint: Color,
    val onPrimary: Color,
    val secondary: Color,
    val secondaryTint: Color,
    val onSecondary: Color,
    val error: Color,
    val errorTint: Color,
    val onError: Color,
    val warning: Color,
    val warningTint: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val gradientTop: Color,
    val gradientMid: Color,
    val gradientBottom: Color,
    val gradientEverydayTop: Color,
    val gradientSosTop: Color,
    val gradientAccentPrimary: Color,
    val gradientAccentSecondary: Color,
    val gradientAccentHorizon: Color,
)

val TacticalDarkExtendedColors = AegisExtendedColors(
    isNightRed = false,
    surfaceBase = TacticalDarkPalette.SurfaceBase,
    surfaceContainerLow = TacticalDarkPalette.SurfaceContainerLow,
    surfaceContainerHigh = TacticalDarkPalette.SurfaceContainerHigh,
    surfaceElevated = TacticalDarkPalette.SurfaceElevated,
    outlineSubtle = TacticalDarkPalette.OutlineSubtle,
    outlineHighlight = TacticalDarkPalette.OutlineHighlight,
    primary = TacticalDarkPalette.Primary,
    primaryTint = TacticalDarkPalette.PrimaryTint,
    onPrimary = TacticalDarkPalette.OnPrimary,
    secondary = TacticalDarkPalette.Secondary,
    secondaryTint = TacticalDarkPalette.SecondaryTint,
    onSecondary = TacticalDarkPalette.OnSecondary,
    error = TacticalDarkPalette.Error,
    errorTint = TacticalDarkPalette.ErrorTint,
    onError = TacticalDarkPalette.OnError,
    warning = TacticalDarkPalette.Warning,
    warningTint = TacticalDarkPalette.WarningTint,
    textPrimary = TacticalDarkPalette.TextPrimary,
    textSecondary = TacticalDarkPalette.TextSecondary,
    gradientTop = TacticalDarkPalette.GradientTop,
    gradientMid = TacticalDarkPalette.GradientMid,
    gradientBottom = TacticalDarkPalette.GradientBottom,
    gradientEverydayTop = TacticalDarkPalette.GradientEverydayTop,
    gradientSosTop = TacticalDarkPalette.GradientSosTop,
    gradientAccentPrimary = TacticalDarkPalette.GradientAccentPrimary,
    gradientAccentSecondary = TacticalDarkPalette.GradientAccentSecondary,
    gradientAccentHorizon = TacticalDarkPalette.GradientAccentHorizon,
)

val NightRedExtendedColors = AegisExtendedColors(
    isNightRed = true,
    surfaceBase = NightRedPalette.SurfaceBase,
    surfaceContainerLow = NightRedPalette.SurfaceContainerLow,
    surfaceContainerHigh = NightRedPalette.SurfaceContainerHigh,
    surfaceElevated = NightRedPalette.SurfaceElevated,
    outlineSubtle = NightRedPalette.OutlineSubtle,
    outlineHighlight = NightRedPalette.OutlineHighlight,
    primary = NightRedPalette.Primary,
    primaryTint = NightRedPalette.PrimaryTint,
    onPrimary = NightRedPalette.OnPrimary,
    secondary = NightRedPalette.Secondary,
    secondaryTint = NightRedPalette.SecondaryTint,
    onSecondary = NightRedPalette.OnSecondary,
    error = NightRedPalette.Error,
    errorTint = NightRedPalette.ErrorTint,
    onError = NightRedPalette.OnError,
    warning = NightRedPalette.Warning,
    warningTint = NightRedPalette.WarningTint,
    textPrimary = NightRedPalette.TextPrimary,
    textSecondary = NightRedPalette.TextSecondary,
    gradientTop = NightRedPalette.GradientTop,
    gradientMid = NightRedPalette.GradientMid,
    gradientBottom = NightRedPalette.GradientBottom,
    gradientEverydayTop = NightRedPalette.GradientEverydayTop,
    gradientSosTop = NightRedPalette.GradientSosTop,
    gradientAccentPrimary = NightRedPalette.GradientAccentPrimary,
    gradientAccentSecondary = NightRedPalette.GradientAccentSecondary,
    gradientAccentHorizon = NightRedPalette.GradientAccentHorizon,
)
