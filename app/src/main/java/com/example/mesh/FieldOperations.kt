package com.example.mesh

import org.json.JSONObject

enum class HazardKind(val wire: String, val label: String) {
    FLOOD("FLOOD", "Flooding"),
    FIRE("FIRE", "Fire / smoke"),
    ROAD_BLOCKED("ROAD", "Road blocked"),
    INFRASTRUCTURE("INFRA", "Infrastructure damage"),
    OTHER("OTHER", "Other hazard");

    companion object {
        fun fromWire(value: String): HazardKind = entries.firstOrNull { it.wire == value } ?: OTHER
    }
}

enum class HazardSeverity(val wire: String, val label: String) {
    INFO("INFO", "Information"),
    WARNING("WARN", "Warning"),
    DANGER("DANGER", "Danger");

    companion object {
        fun fromWire(value: String): HazardSeverity = entries.firstOrNull { it.wire == value } ?: WARNING
    }
}

data class FieldHazardReport(
    val kind: HazardKind,
    val severity: HazardSeverity,
    val detail: String,
    val messageId: String,
    val senderId: String,
    val latitude: Double?,
    val longitude: Double?,
    val createdAtMs: Long,
)

data class RescueTaskReport(
    val status: String,
    val zone: String,
    val detail: String,
    val messageId: String,
    val senderId: String,
    val latitude: Double?,
    val longitude: Double?,
    val createdAtMs: Long,
)

/** Compact, versioned payloads carried by the existing signed and encrypted mesh protocol. */
object FieldOperationsCodec {
    fun encodeHazard(kind: HazardKind, severity: HazardSeverity, detail: String): String =
        JSONObject().put("a0", "HZ1").put("k", kind.wire).put("s", severity.wire)
            .put("n", detail.trim().take(112)).toString()

    fun encodeRescueTask(status: String, zone: String, detail: String): String =
        JSONObject().put("a0", "SR1").put("s", status.trim().uppercase().take(12))
            .put("z", zone.trim().take(48)).put("n", detail.trim().take(100)).toString()

    fun displayText(raw: String): String {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return raw
        return when (json.optString("a0")) {
            "HZ1" -> "${HazardKind.fromWire(json.optString("k")).label} • ${HazardSeverity.fromWire(json.optString("s")).label}\n${json.optString("n")}".trimEnd()
            "SR1" -> "SEARCH & RESCUE • ${json.optString("s", "OPEN")} • ${json.optString("z")}\n${json.optString("n")}".trimEnd()
            else -> raw
        }
    }

    fun parseHazards(
        messages: List<com.example.data.db.MeshMessageEntity>,
        nowMs: Long = System.currentTimeMillis(),
    ): List<FieldHazardReport> {
        return messages.asSequence()
            .filter { it.createdAtMs in (nowMs - HAZARD_MAX_AGE_MS)..(nowMs + FUTURE_CLOCK_TOLERANCE_MS) }
            .mapNotNull { message ->
                val json = parse(message.payloadText, "HZ1") ?: return@mapNotNull null
                FieldHazardReport(
                    kind = HazardKind.fromWire(json.optString("k")),
                    severity = HazardSeverity.fromWire(json.optString("s")),
                    detail = json.optString("n").take(112),
                    messageId = message.msgId,
                    senderId = message.srcId,
                    latitude = message.lat,
                    longitude = message.lon,
                    createdAtMs = message.createdAtMs,
                )
            }
            .sortedByDescending { it.createdAtMs }
            .take(MAX_VISIBLE_HAZARDS)
            .toList()
    }

    fun parseRescueTasks(messages: List<com.example.data.db.MeshMessageEntity>): List<RescueTaskReport> =
        messages.mapNotNull { message ->
            val json = parse(message.payloadText, "SR1") ?: return@mapNotNull null
            RescueTaskReport(
                status = json.optString("s", "OPEN").take(12),
                zone = json.optString("z").take(48),
                detail = json.optString("n").take(100),
                messageId = message.msgId,
                senderId = message.srcId,
                latitude = message.lat,
                longitude = message.lon,
                createdAtMs = message.createdAtMs,
            )
        }.sortedByDescending { it.createdAtMs }

    private fun parse(raw: String, expected: String): JSONObject? = runCatching {
        JSONObject(raw).takeIf { it.optString("a0") == expected }
    }.getOrNull()

    const val HAZARD_MAX_AGE_MS = 24L * 60 * 60 * 1000
    const val FUTURE_CLOCK_TOLERANCE_MS = 5L * 60 * 1000
    const val MAX_VISIBLE_HAZARDS = 100
}
