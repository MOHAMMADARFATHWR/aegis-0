package com.example.ui.theme

import java.util.Locale

/**
 * Metric / Imperial measurement formatter for AEGIS-0 field telemetry and navigation.
 */
object AegisUnitFormat {
    fun distance(meters: Double, imperial: Boolean): String {
        return if (imperial) {
            val feet = meters * 3.28084
            if (feet >= 5280.0) {
                String.format(Locale.US, "%.2f mi", feet / 5280.0)
            } else {
                "${feet.toInt()} ft"
            }
        } else {
            if (meters >= 1000.0) {
                String.format(Locale.US, "%.2f km", meters / 1000.0)
            } else {
                "${meters.toInt()} m"
            }
        }
    }

    fun altitude(meters: Double, imperial: Boolean): String {
        return if (imperial) {
            "${(meters * 3.28084).toInt()} ft"
        } else {
            "${meters.toInt()} m"
        }
    }

    fun pressure(hpa: Float, imperial: Boolean): String {
        return if (imperial) {
            String.format(Locale.US, "%.2f inHg", hpa * 0.02953f)
        } else {
            String.format(Locale.US, "%.1f hPa", hpa)
        }
    }

    fun pressureTrend(deltaHpa: Float, imperial: Boolean): String {
        val arrow = when {
            deltaHpa < -0.3f -> "↓"
            deltaHpa > 0.3f -> "↑"
            else -> "→"
        }
        return if (imperial) {
            String.format(Locale.US, "%s %.2f/3h", arrow, deltaHpa * 0.02953f)
        } else {
            String.format(Locale.US, "%s %.1f/3h", arrow, deltaHpa)
        }
    }
}
