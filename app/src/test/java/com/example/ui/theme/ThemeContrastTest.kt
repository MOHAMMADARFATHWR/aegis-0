package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class ThemeContrastTest {

    private fun linearize(channel: Float): Float {
        return if (channel <= 0.03928f) {
            channel / 12.92f
        } else {
            ((channel + 0.055f) / 1.055f).pow(2.4f)
        }
    }

    private fun relativeLuminance(color: Color): Float {
        val r = linearize(color.red)
        val g = linearize(color.green)
        val b = linearize(color.blue)
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    private fun contrastRatio(fg: Color, bg: Color): Float {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    @Test
    fun `tactical dark text and accents meet WCAG contrast thresholds`() {
        val c = TacticalDarkExtendedColors
        val surfaces = listOf(c.surfaceBase, c.surfaceContainerLow, c.surfaceContainerHigh)

        for (surface in surfaces) {
            val primaryRatio = contrastRatio(c.textPrimary, surface)
            assertTrue(
                "Tactical textPrimary contrast $primaryRatio < 7.0 on $surface",
                primaryRatio >= 7.0f,
            )

            val secondaryRatio = contrastRatio(c.textSecondary, surface)
            assertTrue(
                "Tactical textSecondary contrast $secondaryRatio < 4.5 on $surface",
                secondaryRatio >= 4.5f,
            )

            val accentRatio = contrastRatio(c.primary, surface)
            assertTrue(
                "Tactical primary accent contrast $accentRatio < 7.0 on $surface",
                accentRatio >= 7.0f,
            )
        }

        assertTrue(
            "onPrimary contrast on primary must be >= 7.0",
            contrastRatio(c.onPrimary, c.primary) >= 7.0f,
        )
        assertTrue(
            "onSecondary contrast on secondary must be >= 7.0",
            contrastRatio(c.onSecondary, c.secondary) >= 7.0f,
        )
        assertTrue(
            "onError contrast on error must be >= 4.5",
            contrastRatio(c.onError, c.error) >= 4.5f,
        )
    }

    @Test
    fun `night red text meets WCAG thresholds and never exceeds EF9A9A luminance`() {
        val c = NightRedExtendedColors
        val maxAllowedLuminance = relativeLuminance(Color(0xFFEF9A9A))
        val surfaces = listOf(c.surfaceBase, c.surfaceContainerLow, c.surfaceContainerHigh)

        for (surface in surfaces) {
            val primaryRatio = contrastRatio(c.textPrimary, surface)
            assertTrue(
                "NightRed textPrimary contrast $primaryRatio < 7.0 on $surface",
                primaryRatio >= 7.0f,
            )

            val secondaryRatio = contrastRatio(c.textSecondary, surface)
            assertTrue(
                "NightRed textSecondary contrast $secondaryRatio < 4.5 on $surface",
                secondaryRatio >= 4.5f,
            )
        }

        val allTokens = listOf(
            c.surfaceBase,
            c.surfaceContainerLow,
            c.surfaceContainerHigh,
            c.outlineSubtle,
            c.primary,
            c.onPrimary,
            c.secondary,
            c.onSecondary,
            c.error,
            c.onError,
            c.warning,
            c.textPrimary,
            c.textSecondary,
        )

        for (token in allTokens) {
            val lum = relativeLuminance(token)
            assertTrue(
                "NightRed token $token luminance $lum exceeds #EF9A9A ceiling ($maxAllowedLuminance)",
                lum <= maxAllowedLuminance + 0.0001f,
            )
        }
    }

    @Test
    fun `normal and night red palettes define distinct gradients and night red stays pure red`() {
        val normal = TacticalDarkExtendedColors
        assertTrue("Normal gradientTop should differ from gradientBottom", normal.gradientTop != normal.gradientBottom)
        assertTrue("Normal gradientTop should differ from gradientMid", normal.gradientTop != normal.gradientMid)

        val red = NightRedExtendedColors
        val maxAllowedLuminance = relativeLuminance(Color(0xFFEF9A9A))
        val redGradients = listOf(
            red.gradientTop,
            red.gradientMid,
            red.gradientBottom,
            red.gradientEverydayTop,
            red.gradientSosTop,
            red.gradientAccentPrimary,
            red.gradientAccentSecondary,
            red.gradientAccentHorizon,
        )

        assertTrue("NightRed gradientTop should differ from gradientBottom", red.gradientTop != red.gradientBottom)
        assertTrue("NightRed gradientTop should differ from gradientMid", red.gradientTop != red.gradientMid)

        for (stop in redGradients) {
            assertTrue("NightRed gradient stop $stop must have zero green channel", stop.green == 0f)
            assertTrue("NightRed gradient stop $stop must have zero blue channel", stop.blue == 0f)
            val lum = relativeLuminance(stop)
            assertTrue(
                "NightRed gradient stop $stop luminance $lum exceeds #EF9A9A ceiling ($maxAllowedLuminance)",
                lum <= maxAllowedLuminance + 0.0001f,
            )
        }
    }
}
