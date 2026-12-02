package com.example.data

import com.example.data.db.TrackPointEntity
import com.example.data.db.WaypointEntity
import org.xml.sax.InputSource
import java.io.StringReader
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

data class ImportedGpxWaypoint(
    val name: String,
    val note: String?,
    val lat: Double,
    val lon: Double,
)

/**
 * Offline GPX 1.1 Exporter & Importer (§6.18).
 * Uses XXE-hardened DOM parsing with strict coordinate bounds checks; zero network dependencies.
 */
object GpxCodec {

    fun exportGpx(
        waypoints: List<WaypointEntity>,
        trackPoints: List<TrackPointEntity>,
        creator: String = "AEGIS-0 Offline Survival Assistant",
    ): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append(
            "<gpx version=\"1.1\" creator=\"${escapeXml(creator)}\" " +
                "xmlns=\"http://www.topografix.com/GPX/1/1\">\n",
        )
        waypoints.forEach { wp ->
            sb.append(
                String.format(
                    Locale.US,
                    "  <wpt lat=\"%.6f\" lon=\"%.6f\">\n",
                    wp.lat,
                    wp.lon,
                ),
            )
            sb.append("    <time>${formatIsoUtc(wp.createdAtMs)}</time>\n")
            sb.append("    <name>${escapeXml(wp.name)}</name>\n")
            wp.note?.takeIf { it.isNotBlank() }?.let { note ->
                sb.append("    <desc>${escapeXml(note)}</desc>\n")
            }
            sb.append("  </wpt>\n")
        }
        if (trackPoints.isNotEmpty()) {
            sb.append("  <trk>\n")
            sb.append("    <name>AEGIS-0 Breadcrumb Track</name>\n")
            sb.append("    <trkseg>\n")
            trackPoints.sortedBy { it.seq }.forEach { pt ->
                sb.append(
                    String.format(
                        Locale.US,
                        "      <trkpt lat=\"%.6f\" lon=\"%.6f\">\n",
                        pt.lat,
                        pt.lon,
                    ),
                )
                sb.append(String.format(Locale.US, "        <ele>%.1f</ele>\n", pt.altM))
                sb.append("        <time>${formatIsoUtc(pt.recordedAtMs)}</time>\n")
                sb.append("      </trkpt>\n")
            }
            sb.append("    </trkseg>\n")
            sb.append("  </trk>\n")
        }
        sb.append("</gpx>\n")
        return sb.toString()
    }

    fun importWaypoints(gpxXml: String): Result<List<ImportedGpxWaypoint>> = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(gpxXml)))
        val wptNodes = doc.getElementsByTagName("wpt")
        val out = mutableListOf<ImportedGpxWaypoint>()
        for (i in 0 until wptNodes.length) {
            val elem = wptNodes.item(i) as? org.w3c.dom.Element ?: continue
            val lat = elem.getAttribute("lat").toDoubleOrNull() ?: continue
            val lon = elem.getAttribute("lon").toDoubleOrNull() ?: continue
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) continue

            var name: String? = null
            var desc: String? = null
            val children = elem.childNodes
            for (c in 0 until children.length) {
                val child = children.item(c) as? org.w3c.dom.Element ?: continue
                when (child.tagName.lowercase(Locale.US)) {
                    "name" -> name = child.textContent?.trim()?.take(64)
                    "desc", "cmt" -> if (desc == null) desc = child.textContent?.trim()?.take(240)
                }
            }
            out.add(
                ImportedGpxWaypoint(
                    name = name?.ifBlank { null } ?: "GPX-${out.size + 1}",
                    note = desc?.ifBlank { null },
                    lat = lat,
                    lon = lon,
                ),
            )
        }
        out
    }

    private fun formatIsoUtc(epochMs: Long): String {
        return DateTimeFormatter.ISO_INSTANT.withZone(ZoneOffset.UTC)
            .format(Instant.ofEpochMilli(epochMs))
    }

    private fun escapeXml(raw: String): String {
        return raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
