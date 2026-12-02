package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * AEGIS-0 Color System
 *
 * Designed for:
 * 1. True-OLED battery conservation (#050708 base turns off OLED subpixels).
 * 2. High outdoor sun-glare contrast (AAA >= 7:1 for primary text, AA >= 4.5:1 for secondary).
 * 3. Night-Vision Red-Shift (scotopic vision preservation, max pixel luminance <= #EF9A9A).
 */
object TacticalDarkPalette {
    val SurfaceBase = Color(0xFF050708)
    val SurfaceContainerLow = Color(0xFF0E1316)
    val SurfaceContainerHigh = Color(0xFF171F24)
    val OutlineSubtle = Color(0xFF263238)

    val Primary = Color(0xFFF59E0B)
    val PrimaryTint = Color(0x1FF59E0B)
    val OnPrimary = Color(0xFF050708)

    val Secondary = Color(0xFF10B981)
    val SecondaryTint = Color(0x1F10B981)
    val OnSecondary = Color(0xFF050708)

    val Error = Color(0xFFEF4444)
    val ErrorTint = Color(0x26EF4444)
    val OnError = Color(0xFF050708)

    val Warning = Color(0xFFF97316)
    val WarningTint = Color(0x26F97316)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
}

object NightRedPalette {
    val SurfaceBase = Color(0xFF050000)
    val SurfaceContainerLow = Color(0xFF0D0303)
    val SurfaceContainerHigh = Color(0xFF170606)
    val OutlineSubtle = Color(0xFF4A1111)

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
}

@Immutable
data class AegisExtendedColors(
    val isNightRed: Boolean,
    val surfaceBase: Color,
    val surfaceContainerLow: Color,
    val surfaceContainerHigh: Color,
    val outlineSubtle: Color,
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
)

val TacticalDarkExtendedColors = AegisExtendedColors(
    isNightRed = false,
    surfaceBase = TacticalDarkPalette.SurfaceBase,
    surfaceContainerLow = TacticalDarkPalette.SurfaceContainerLow,
    surfaceContainerHigh = TacticalDarkPalette.SurfaceContainerHigh,
    outlineSubtle = TacticalDarkPalette.OutlineSubtle,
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
)

val NightRedExtendedColors = AegisExtendedColors(
    isNightRed = true,
    surfaceBase = NightRedPalette.SurfaceBase,
    surfaceContainerLow = NightRedPalette.SurfaceContainerLow,
    surfaceContainerHigh = NightRedPalette.SurfaceContainerHigh,
    outlineSubtle = NightRedPalette.OutlineSubtle,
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
)
