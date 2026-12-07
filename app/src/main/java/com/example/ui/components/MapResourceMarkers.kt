package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/**
 * Distinct visual identity (shape, color, interior glyph, and Material icon) for every
 * resource category plotted on AEGIS-0 offline & online maps.
 */
enum class MapResourceCategory(
    val wireKey: String,
    val shortLabel: String,
    val standardHex: String,
    val nightRedHex: String,
    val icon: ImageVector,
    val mapLibreIconId: String,
) {
    WATER(
        wireKey = "water",
        shortLabel = "Water",
        standardHex = "#0EA5E9",
        nightRedHex = "#EF9A9A",
        icon = Icons.Filled.WaterDrop,
        mapLibreIconId = "aegis_marker_water",
    ),
    HOSPITAL(
        wireKey = "hospital",
        shortLabel = "Hospital",
        standardHex = "#EF4444",
        nightRedHex = "#FF5252",
        icon = Icons.Filled.LocalHospital,
        mapLibreIconId = "aegis_marker_hospital",
    ),
    SHELTER(
        wireKey = "shelter",
        shortLabel = "Shelter",
        standardHex = "#22C55E",
        nightRedHex = "#E57373",
        icon = Icons.Filled.Home,
        mapLibreIconId = "aegis_marker_shelter",
    ),
    HAM_REPEATER(
        wireKey = "ham_repeater",
        shortLabel = "Ham RPT",
        standardHex = "#A855F7",
        nightRedHex = "#EF5350",
        icon = Icons.Filled.CellTower,
        mapLibreIconId = "aegis_marker_ham_repeater",
    ),
    PHARMACY(
        wireKey = "pharmacy",
        shortLabel = "Pharmacy",
        standardHex = "#14B8A6",
        nightRedHex = "#FF8A80",
        icon = Icons.Filled.LocalPharmacy,
        mapLibreIconId = "aegis_marker_pharmacy",
    ),
    WAYPOINT(
        wireKey = "waypoints",
        shortLabel = "Waypoint",
        standardHex = "#F59E0B",
        nightRedHex = "#FF8A80",
        icon = Icons.Filled.Place,
        mapLibreIconId = "aegis_marker_waypoint",
    ),
    HAZARD(
        wireKey = "hazard",
        shortLabel = "Hazard",
        standardHex = "#F97316",
        nightRedHex = "#FF5252",
        icon = Icons.Filled.Warning,
        mapLibreIconId = "aegis_marker_hazard",
    ),
    OTHER(
        wireKey = "other",
        shortLabel = "Resource",
        standardHex = "#6366F1",
        nightRedHex = "#E57373",
        icon = Icons.Filled.Place,
        mapLibreIconId = "aegis_marker_other",
    );

    fun fillHex(nightRedMode: Boolean): String = if (nightRedMode) nightRedHex else standardHex

    fun fillColor(nightRedMode: Boolean): Color = parseHexColor(fillHex(nightRedMode))

    fun glyphColor(nightRedMode: Boolean): Color = when {
        nightRedMode -> Color(0xFF0A0101)
        this == WAYPOINT -> Color(0xFF0A0F14)
        else -> Color(0xFFFFFFFF)
    }

    companion object {
        fun fromRawCategory(raw: String?): MapResourceCategory {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return when {
                normalized == "water" || normalized.contains("water") || normalized.contains("spring") -> WATER
                normalized == "hospital" || normalized.contains("hosp") || normalized.contains("clinic") || normalized.contains("trauma") -> HOSPITAL
                normalized == "shelter" || normalized.contains("shelter") || normalized.contains("evac") || normalized.contains("camp") -> SHELTER
                normalized == "ham_repeater" || normalized.contains("ham") || normalized.contains("repeater") || normalized.contains("radio") -> HAM_REPEATER
                normalized == "pharmacy" || normalized.contains("pharm") || normalized.contains("med") -> PHARMACY
                normalized == "waypoints" || normalized == "waypoint" -> WAYPOINT
                normalized == "hazard" -> HAZARD
                else -> OTHER
            }
        }

        private fun parseHexColor(hex: String): Color {
            val clean = hex.removePrefix("#")
            val rgb = clean.toLong(16)
            return Color(0xFF000000L or rgb)
        }
    }
}

/**
 * Draws a distinct, crisp map marker (unique silhouette + color + interior glyph) on Compose Canvas.
 */
fun DrawScope.drawMapResourceMarker(
    center: Offset,
    category: MapResourceCategory,
    nightRedMode: Boolean,
    scale: Float = 1f,
) {
    val fill = category.fillColor(nightRedMode)
    val glyph = category.glyphColor(nightRedMode)
    val halo = if (nightRedMode) Color(0xFF050000) else Color(0xFF070B10)
    val r = 10.5.dp.toPx() * scale
    val strokeW = 2.dp.toPx() * scale

    // Subtle soft ground shadow for crisp separation on bright OSM roads/parks
    drawCircle(
        color = Color.Black.copy(alpha = 0.28f),
        radius = r * 1.18f,
        center = Offset(center.x, center.y + 1.5.dp.toPx() * scale),
    )

    when (category) {
        MapResourceCategory.WATER -> {
            // Aqua teardrop / water droplet pin
            val dropPath = Path().apply {
                moveTo(center.x, center.y - r * 1.25f)
                cubicTo(
                    center.x + r * 0.85f, center.y - r * 0.20f,
                    center.x + r * 1.05f, center.y + r * 0.65f,
                    center.x, center.y + r * 1.05f,
                )
                cubicTo(
                    center.x - r * 1.05f, center.y + r * 0.65f,
                    center.x - r * 0.85f, center.y - r * 0.20f,
                    center.x, center.y - r * 1.25f,
                )
                close()
            }
            drawPath(dropPath, color = fill)
            drawPath(dropPath, color = halo, style = Stroke(width = strokeW, join = StrokeJoin.Round))
            // Crisp inner droplet highlight arc
            val innerDrop = Path().apply {
                moveTo(center.x, center.y - r * 0.45f)
                cubicTo(
                    center.x + r * 0.36f, center.y + r * 0.05f,
                    center.x + r * 0.42f, center.y + r * 0.45f,
                    center.x, center.y + r * 0.56f,
                )
                cubicTo(
                    center.x - r * 0.42f, center.y + r * 0.45f,
                    center.x - r * 0.36f, center.y + r * 0.05f,
                    center.x, center.y - r * 0.45f,
                )
                close()
            }
            drawPath(innerDrop, color = glyph)
        }

        MapResourceCategory.HOSPITAL -> {
            // Medical crimson rounded square + crisp white cross (+)
            val size = r * 1.92f
            val topLeft = Offset(center.x - size / 2f, center.y - size / 2f)
            val corner = CornerRadius(r * 0.42f, r * 0.42f)
            drawRoundRect(color = fill, topLeft = topLeft, size = Size(size, size), cornerRadius = corner)
            drawRoundRect(
                color = halo,
                topLeft = topLeft,
                size = Size(size, size),
                cornerRadius = corner,
                style = Stroke(width = strokeW),
            )
            val armHalf = r * 0.52f
            val armThick = r * 0.28f
            drawLine(
                color = glyph,
                start = Offset(center.x - armHalf, center.y),
                end = Offset(center.x + armHalf, center.y),
                strokeWidth = armThick,
                cap = StrokeCap.Square,
            )
            drawLine(
                color = glyph,
                start = Offset(center.x, center.y - armHalf),
                end = Offset(center.x, center.y + armHalf),
                strokeWidth = armThick,
                cap = StrokeCap.Square,
            )
        }

        MapResourceCategory.SHELTER -> {
            // Emerald pentagon/house badge + white roof & doorway
            val housePath = Path().apply {
                moveTo(center.x, center.y - r * 1.15f)
                lineTo(center.x + r * 1.05f, center.y - r * 0.20f)
                lineTo(center.x + r * 0.85f, center.y + r * 0.95f)
                lineTo(center.x - r * 0.85f, center.y + r * 0.95f)
                lineTo(center.x - r * 1.05f, center.y - r * 0.20f)
                close()
            }
            drawPath(housePath, color = fill)
            drawPath(housePath, color = halo, style = Stroke(width = strokeW, join = StrokeJoin.Round))
            // White pitched roof chevron + small inner shelter base
            val roof = Path().apply {
                moveTo(center.x - r * 0.54f, center.y + r * 0.04f)
                lineTo(center.x, center.y - r * 0.50f)
                lineTo(center.x + r * 0.54f, center.y + r * 0.04f)
            }
            drawPath(
                roof,
                color = glyph,
                style = Stroke(width = r * 0.24f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawLine(
                color = glyph,
                start = Offset(center.x - r * 0.34f, center.y + r * 0.45f),
                end = Offset(center.x + r * 0.34f, center.y + r * 0.45f),
                strokeWidth = r * 0.22f,
                cap = StrokeCap.Round,
            )
        }

        MapResourceCategory.HAM_REPEATER -> {
            // Electric violet diamond + white radio tower antenna mast & signal wave
            val diamond = Path().apply {
                moveTo(center.x, center.y - r * 1.18f)
                lineTo(center.x + r * 1.15f, center.y)
                lineTo(center.x, center.y + r * 1.18f)
                lineTo(center.x - r * 1.15f, center.y)
                close()
            }
            drawPath(diamond, color = fill)
            drawPath(diamond, color = halo, style = Stroke(width = strokeW, join = StrokeJoin.Round))
            // Antenna mast + emitter dot + twin broadcast bars
            drawLine(
                color = glyph,
                start = Offset(center.x, center.y - r * 0.36f),
                end = Offset(center.x, center.y + r * 0.56f),
                strokeWidth = r * 0.20f,
                cap = StrokeCap.Round,
            )
            drawCircle(color = glyph, radius = r * 0.18f, center = Offset(center.x, center.y - r * 0.38f))
            // Side signal chevrons
            val leftWave = Path().apply {
                moveTo(center.x - r * 0.36f, center.y - r * 0.52f)
                lineTo(center.x - r * 0.56f, center.y - r * 0.22f)
                lineTo(center.x - r * 0.36f, center.y + r * 0.08f)
            }
            val rightWave = Path().apply {
                moveTo(center.x + r * 0.36f, center.y - r * 0.52f)
                lineTo(center.x + r * 0.56f, center.y - r * 0.22f)
                lineTo(center.x + r * 0.36f, center.y + r * 0.08f)
            }
            drawPath(leftWave, color = glyph, style = Stroke(width = r * 0.15f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(rightWave, color = glyph, style = Stroke(width = r * 0.15f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        MapResourceCategory.PHARMACY -> {
            // Mint teal circular badge + white diagonal capsule / Rx pill
            drawCircle(color = fill, radius = r, center = center)
            drawCircle(color = halo, radius = r, center = center, style = Stroke(width = strokeW))
            drawLine(
                color = glyph,
                start = Offset(center.x - r * 0.34f, center.y + r * 0.34f),
                end = Offset(center.x + r * 0.34f, center.y - r * 0.34f),
                strokeWidth = r * 0.44f,
                cap = StrokeCap.Round,
            )
            // Center capsule divider line
            drawLine(
                color = fill,
                start = Offset(center.x - r * 0.14f, center.y - r * 0.14f),
                end = Offset(center.x + r * 0.14f, center.y + r * 0.14f),
                strokeWidth = r * 0.14f,
                cap = StrokeCap.Square,
            )
        }

        MapResourceCategory.WAYPOINT -> {
            // Tactical amber teardrop map pin pointing down + dark center diamond
            val pinPath = Path().apply {
                moveTo(center.x, center.y + r * 1.25f)
                cubicTo(
                    center.x - r * 1.05f, center.y + r * 0.35f,
                    center.x - r * 1.05f, center.y - r * 0.95f,
                    center.x, center.y - r * 1.02f,
                )
                cubicTo(
                    center.x + r * 1.05f, center.y - r * 0.95f,
                    center.x + r * 1.05f, center.y + r * 0.35f,
                    center.x, center.y + r * 1.25f,
                )
                close()
            }
            drawPath(pinPath, color = fill)
            drawPath(pinPath, color = halo, style = Stroke(width = strokeW, join = StrokeJoin.Round))
            drawCircle(color = glyph, radius = r * 0.34f, center = Offset(center.x, center.y - r * 0.18f))
        }

        MapResourceCategory.HAZARD -> {
            // Warning triangle ▲ + white exclamation mark (!)
            val tri = Path().apply {
                moveTo(center.x, center.y - r * 1.18f)
                lineTo(center.x + r * 1.15f, center.y + r * 0.92f)
                lineTo(center.x - r * 1.15f, center.y + r * 0.92f)
                close()
            }
            drawPath(tri, color = fill)
            drawPath(tri, color = halo, style = Stroke(width = strokeW, join = StrokeJoin.Round))
            drawLine(
                color = glyph,
                start = Offset(center.x, center.y - r * 0.44f),
                end = Offset(center.x, center.y + r * 0.18f),
                strokeWidth = r * 0.22f,
                cap = StrokeCap.Round,
            )
            drawCircle(color = glyph, radius = r * 0.14f, center = Offset(center.x, center.y + r * 0.52f))
        }

        MapResourceCategory.OTHER -> {
            drawCircle(color = fill, radius = r * 0.9f, center = center)
            drawCircle(color = halo, radius = r * 0.9f, center = center, style = Stroke(width = strokeW))
            drawCircle(color = glyph, radius = r * 0.30f, center = center)
        }
    }
}

/**
 * Generates crisp Android Bitmap icons for MapLibre SymbolLayers so physical devices with
 * hardware GLES3 display the exact same distinct shapes and colors per resource category.
 */
object MapLibreResourceBitmapFactory {
    fun createMarkerBitmap(
        category: MapResourceCategory,
        nightRedMode: Boolean,
        sizePx: Int = 64,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val r = sizePx * 0.36f

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = category.fillColor(nightRedMode).toArgb()
        }
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = sizePx * 0.07f
            strokeJoin = Paint.Join.ROUND
            color = if (nightRedMode) 0xFF050000.toInt() else 0xFF070B10.toInt()
        }
        val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = category.glyphColor(nightRedMode).toArgb()
        }
        val glyphStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = r * 0.24f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = category.glyphColor(nightRedMode).toArgb()
        }

        when (category) {
            MapResourceCategory.WATER -> {
                val p = android.graphics.Path().apply {
                    moveTo(cx, cy - r * 1.2f)
                    cubicTo(cx + r * 0.85f, cy - r * 0.2f, cx + r * 1.0f, cy + r * 0.65f, cx, cy + r * 1.05f)
                    cubicTo(cx - r * 1.0f, cy + r * 0.65f, cx - r * 0.85f, cy - r * 0.2f, cx, cy - r * 1.2f)
                    close()
                }
                canvas.drawPath(p, fillPaint)
                canvas.drawPath(p, haloPaint)
                canvas.drawCircle(cx, cy + r * 0.16f, r * 0.30f, glyphPaint)
            }
            MapResourceCategory.HOSPITAL -> {
                val rect = RectF(cx - r, cy - r, cx + r, cy + r)
                canvas.drawRoundRect(rect, r * 0.38f, r * 0.38f, fillPaint)
                canvas.drawRoundRect(rect, r * 0.38f, r * 0.38f, haloPaint)
                val half = r * 0.52f
                canvas.drawLine(cx - half, cy, cx + half, cy, glyphStroke)
                canvas.drawLine(cx, cy - half, cx, cy + half, glyphStroke)
            }
            MapResourceCategory.SHELTER -> {
                val p = android.graphics.Path().apply {
                    moveTo(cx, cy - r * 1.15f)
                    lineTo(cx + r * 1.05f, cy - r * 0.20f)
                    lineTo(cx + r * 0.85f, cy + r * 0.95f)
                    lineTo(cx - r * 0.85f, cy + r * 0.95f)
                    lineTo(cx - r * 1.05f, cy - r * 0.20f)
                    close()
                }
                canvas.drawPath(p, fillPaint)
                canvas.drawPath(p, haloPaint)
                val roof = android.graphics.Path().apply {
                    moveTo(cx - r * 0.52f, cy + r * 0.05f)
                    lineTo(cx, cy - r * 0.48f)
                    lineTo(cx + r * 0.52f, cy + r * 0.05f)
                }
                canvas.drawPath(roof, glyphStroke)
            }
            MapResourceCategory.HAM_REPEATER -> {
                val p = android.graphics.Path().apply {
                    moveTo(cx, cy - r * 1.18f)
                    lineTo(cx + r * 1.15f, cy)
                    lineTo(cx, cy + r * 1.18f)
                    lineTo(cx - r * 1.15f, cy)
                    close()
                }
                canvas.drawPath(p, fillPaint)
                canvas.drawPath(p, haloPaint)
                canvas.drawLine(cx, cy - r * 0.36f, cx, cy + r * 0.54f, glyphStroke)
                canvas.drawCircle(cx, cy - r * 0.38f, r * 0.20f, glyphPaint)
            }
            MapResourceCategory.PHARMACY -> {
                canvas.drawCircle(cx, cy, r, fillPaint)
                canvas.drawCircle(cx, cy, r, haloPaint)
                val pillStroke = Paint(glyphStroke).apply { strokeWidth = r * 0.42f }
                canvas.drawLine(cx - r * 0.32f, cy + r * 0.32f, cx + r * 0.32f, cy - r * 0.32f, pillStroke)
            }
            MapResourceCategory.WAYPOINT -> {
                val p = android.graphics.Path().apply {
                    moveTo(cx, cy + r * 1.22f)
                    cubicTo(cx - r * 1.02f, cy + r * 0.35f, cx - r * 1.02f, cy - r * 0.92f, cx, cy - r * 1.0f)
                    cubicTo(cx + r * 1.02f, cy - r * 0.92f, cx + r * 1.02f, cy + r * 0.35f, cx, cy + r * 1.22f)
                    close()
                }
                canvas.drawPath(p, fillPaint)
                canvas.drawPath(p, haloPaint)
                canvas.drawCircle(cx, cy - r * 0.16f, r * 0.34f, glyphPaint)
            }
            MapResourceCategory.HAZARD -> {
                val p = android.graphics.Path().apply {
                    moveTo(cx, cy - r * 1.15f)
                    lineTo(cx + r * 1.12f, cy + r * 0.90f)
                    lineTo(cx - r * 1.12f, cy + r * 0.90f)
                    close()
                }
                canvas.drawPath(p, fillPaint)
                canvas.drawPath(p, haloPaint)
                canvas.drawLine(cx, cy - r * 0.42f, cx, cy + r * 0.16f, glyphStroke)
                canvas.drawCircle(cx, cy + r * 0.50f, r * 0.15f, glyphPaint)
            }
            MapResourceCategory.OTHER -> {
                canvas.drawCircle(cx, cy, r * 0.9f, fillPaint)
                canvas.drawCircle(cx, cy, r * 0.9f, haloPaint)
                canvas.drawCircle(cx, cy, r * 0.30f, glyphPaint)
            }
        }
        return bmp
    }
}
