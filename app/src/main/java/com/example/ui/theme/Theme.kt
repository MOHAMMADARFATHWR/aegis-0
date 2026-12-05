package com.example.ui.theme

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import com.example.i18n.AegisLanguage
import com.example.i18n.AegisLocalizedStrings
import com.example.i18n.AegisStringCatalog

val LocalAegisColors = staticCompositionLocalOf { TacticalDarkExtendedColors }
val LocalAegisTypography = staticCompositionLocalOf { DefaultAegisTypography }
val LocalReducedMotion = staticCompositionLocalOf { false }
val LocalAegisLanguage = staticCompositionLocalOf { AegisLanguage.EN }
val LocalAegisStrings = staticCompositionLocalOf { AegisStringCatalog.forLanguage(AegisLanguage.EN) }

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

    val language: AegisLanguage
        @Composable get() = LocalAegisLanguage.current

    val strings: AegisLocalizedStrings
        @Composable get() = LocalAegisStrings.current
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

@Suppress("DEPRECATION")
fun Context.applyAegisLanguageConfiguration(language: AegisLanguage): Configuration {
    val locale = language.toLocale()
    val config = Configuration(resources.configuration).apply {
        setLocale(locale)
        setLayoutDirection(locale)
    }
    runCatching {
        resources.updateConfiguration(config, resources.displayMetrics)
    }
    return config
}

@Composable
fun AegisTheme(
    nightRedMode: Boolean = false,
    appLanguage: AegisLanguage = AegisLanguage.EN,
    reducedMotion: Boolean = isSystemAnimatorDisabled(LocalContext.current),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (nightRedMode) NightRedColorScheme else TacticalDarkColorScheme
    val extendedColors = if (nightRedMode) NightRedExtendedColors else TacticalDarkExtendedColors
    val baseContext = LocalContext.current
    val localizedConfig = remember(baseContext, appLanguage) {
        baseContext.applyAegisLanguageConfiguration(appLanguage)
    }
    val layoutDirection = if (appLanguage.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val localizedStrings = remember(appLanguage) {
        AegisStringCatalog.forLanguage(appLanguage)
    }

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
        LocalConfiguration provides localizedConfig,
        LocalLayoutDirection provides layoutDirection,
        LocalAegisLanguage provides appLanguage,
        LocalAegisStrings provides localizedStrings,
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
