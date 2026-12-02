package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.provider.Settings
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val LocalAegisColors = staticCompositionLocalOf { TacticalDarkExtendedColors }
val LocalAegisTypography = staticCompositionLocalOf { DefaultAegisTypography }
val LocalReducedMotion = staticCompositionLocalOf { false }

val TacticalDarkColorScheme: ColorScheme = darkColorScheme(
    primary = TacticalDarkPalette.Primary,
    onPrimary = TacticalDarkPalette.OnPrimary,
    primaryContainer = TacticalDarkPalette.PrimaryTint,
    onPrimaryContainer = TacticalDarkPalette.Primary,
    secondary = TacticalDarkPalette.Secondary,
    onSecondary = TacticalDarkPalette.OnSecondary,
    secondaryContainer = TacticalDarkPalette.SecondaryTint,
    onSecondaryContainer = TacticalDarkPalette.Secondary,
    tertiary = TacticalDarkPalette.Warning,
    onTertiary = TacticalDarkPalette.OnPrimary,
    tertiaryContainer = TacticalDarkPalette.WarningTint,
    onTertiaryContainer = TacticalDarkPalette.Warning,
    background = TacticalDarkPalette.SurfaceBase,
    onBackground = TacticalDarkPalette.TextPrimary,
    surface = TacticalDarkPalette.SurfaceBase,
    onSurface = TacticalDarkPalette.TextPrimary,
    surfaceVariant = TacticalDarkPalette.SurfaceContainerHigh,
    onSurfaceVariant = TacticalDarkPalette.TextSecondary,
    surfaceContainerLowest = TacticalDarkPalette.SurfaceBase,
    surfaceContainerLow = TacticalDarkPalette.SurfaceContainerLow,
    surfaceContainer = TacticalDarkPalette.SurfaceContainerLow,
    surfaceContainerHigh = TacticalDarkPalette.SurfaceContainerHigh,
    surfaceContainerHighest = TacticalDarkPalette.SurfaceContainerHigh,
    outline = TacticalDarkPalette.OutlineSubtle,
    outlineVariant = TacticalDarkPalette.OutlineSubtle,
    error = TacticalDarkPalette.Error,
    onError = TacticalDarkPalette.OnError,
    errorContainer = TacticalDarkPalette.ErrorTint,
    onErrorContainer = TacticalDarkPalette.Error,
)

val NightRedColorScheme: ColorScheme = darkColorScheme(
    primary = NightRedPalette.Primary,
    onPrimary = NightRedPalette.OnPrimary,
    primaryContainer = NightRedPalette.PrimaryTint,
    onPrimaryContainer = NightRedPalette.TextPrimary,
    secondary = NightRedPalette.Secondary,
    onSecondary = NightRedPalette.OnSecondary,
    secondaryContainer = NightRedPalette.SecondaryTint,
    onSecondaryContainer = NightRedPalette.TextPrimary,
    tertiary = NightRedPalette.Warning,
    onTertiary = NightRedPalette.OnSecondary,
    tertiaryContainer = NightRedPalette.WarningTint,
    onTertiaryContainer = NightRedPalette.TextPrimary,
    background = NightRedPalette.SurfaceBase,
    onBackground = NightRedPalette.TextPrimary,
    surface = NightRedPalette.SurfaceBase,
    onSurface = NightRedPalette.TextPrimary,
    surfaceVariant = NightRedPalette.SurfaceContainerHigh,
    onSurfaceVariant = NightRedPalette.TextSecondary,
    surfaceContainerLowest = NightRedPalette.SurfaceBase,
    surfaceContainerLow = NightRedPalette.SurfaceContainerLow,
    surfaceContainer = NightRedPalette.SurfaceContainerLow,
    surfaceContainerHigh = NightRedPalette.SurfaceContainerHigh,
    surfaceContainerHighest = NightRedPalette.SurfaceContainerHigh,
    outline = NightRedPalette.OutlineSubtle,
    outlineVariant = NightRedPalette.OutlineSubtle,
    error = NightRedPalette.Error,
    onError = NightRedPalette.OnError,
    errorContainer = NightRedPalette.ErrorTint,
    onErrorContainer = NightRedPalette.TextPrimary,
)

object AegisTheme {
    val colors: AegisExtendedColors
        @Composable get() = LocalAegisColors.current

    val typography: AegisTypography
        @Composable get() = LocalAegisTypography.current

    val reducedMotion: Boolean
        @Composable get() = LocalReducedMotion.current
}

fun isSystemAnimatorDisabled(context: Context): Boolean {
    return runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }.getOrDefault(false)
}

@Composable
fun AegisTheme(
    nightRedMode: Boolean = false,
    reducedMotion: Boolean = isSystemAnimatorDisabled(LocalContext.current),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (nightRedMode) NightRedColorScheme else TacticalDarkColorScheme
    val extendedColors = if (nightRedMode) NightRedExtendedColors else TacticalDarkExtendedColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalAegisColors provides extendedColors,
        LocalAegisTypography provides DefaultAegisTypography,
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AegisMaterialTypography,
            shapes = AegisShapes.MaterialShapes,
            content = content,
        )
    }
}
