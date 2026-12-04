package com.example.mesh

import org.json.JSONObject
import java.util.Locale

enum class SosEmergencyType(
    val wireCode: String,
    val label: String,
    val defaultNote: String,
) {
    GENERAL_SOS("GENERAL", "General SOS", "EMERGENCY SOS — Immediate assistance needed"),
    MEDICAL("MEDICAL", "Medical", "MEDICAL EMERGENCY — Urgent injury / medical aid needed"),
    TRAPPED("TRAPPED", "Trapped", "TRAPPED / IMMOBILIZED — Extraction assistance required"),
    RESCUE_NEEDED("RESCUE", "Evac / Rescue", "EVACUATION NEEDED — Stranded without safe route");

    companion object {
        fun fromWire(code: String?): SosEmergencyType {
            val norm = code?.trim()?.uppercase(Locale.US) ?: return GENERAL_SOS
            return entries.firstOrNull { it.wireCode == norm } ?: GENERAL_SOS
        }
    }
}

data class DetectedSosAlert(
    val msgIdHex: String,
    val senderNodeIdHex: String,
    val callsign: String,
    val emergencyType: SosEmergencyType,
    val note: String,
    val lat: Double?,
    val lon: Double?,
    val accuracyMeters: Float?,
    val batteryPct: Int,
    val hopCount: Int,
    val receivedAtMs: Long,
    val sourceTransport: String,
)

data class NearbySosBeaconState(
    val isPublishingNearby: Boolean = false,
    val isForegroundSubscribed: Boolean = false,
    val isBackgroundScanArmed: Boolean = false,
    val nearbyApiAvailable: Boolean = true,
    val lastPublishedAtMs: Long? = null,
    val statusMessage: String = "Nearby Messages BLE standby",
    val detectedAlerts: List<DetectedSosAlert> = emptyList(),
)

/**
 * Compact pre-defined emergency data packet designed for Nearby Messages API BLE beacons
 * (`Message` type `aegis_sos_v1`) and Bluetooth Mesh multi-hop forwarding.
 */
data class SosEmergencyPacket(
    val version: Int = PROTOCOL_VERSION,
    val packetTag: String = PROTOCOL_TAG,
    val msgIdHex: String,
    val senderNodeIdHex: String,
    val callsign: String,
    val emergencyType: SosEmergencyType,
    val note: String,
    val lat: Double? = null,
    val lon: Double? = null,
    val accuracyMeters: Float? = null,
    val batteryPct: Int = 100,
    val timestampMs: Long = System.currentTimeMillis(),
    val ttl: Int = DEFAULT_SOS_TTL,
    val hopCount: Int = 0,
) {
    fun toCompactJson(): String {
        val cleanNote = note.trim().take(120).ifBlank { emergencyType.defaultNote }
        return JSONObject().apply {
            put("v", version)
            put("tag", packetTag)
            put("id", msgIdHex)
            put("src", senderNodeIdHex)
            put("cs", callsign.take(24))
            put("et", emergencyType.wireCode)
            put("n", cleanNote)
            if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) {
                put("lat", lat)
                put("lon", lon)
                accuracyMeters?.let { put("acc", it.toDouble()) }
            }
            put("bat", batteryPct.coerceIn(0, 100))
            put("ts", timestampMs)
            put("ttl", ttl.coerceIn(1, 5))
            put("hop", hopCount.coerceAtLeast(0))
        }.toString()
    }

    fun toWireBytes(): ByteArray = toCompactJson().toByteArray(Charsets.UTF_8)

    fun toMeshPayloadJson(): String {
        return JSONObject().apply {
            put("ch", MeshChannel.PUBLIC.wireName)
            put("txt", formatWireSummary())
            put("sos_type", emergencyType.wireCode)
            if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) {
                put("lat", lat)
                put("lon", lon)
                accuracyMeters?.let { put("acc", it.toDouble()) }
            }
            put("bat", batteryPct.coerceIn(0, 100))
        }.toString()
    }

    fun formatWireSummary(): String {
        val cleanNote = note.trim().take(120).ifBlank { emergencyType.defaultNote }
        val locStr = if (lat != null && lon != null) {
            "POS %.5f,%.5f (±%.0fm)".format(Locale.US, lat, lon, accuracyMeters ?: 0f)
        } else {
            "POS NO_FIX"
        }
        return "[SOS:${emergencyType.wireCode}] $cleanNote | $locStr | BAT $batteryPct% | $callsign"
    }

    fun toDetectedAlert(
        sourceTransport: String,
        receivedAtMs: Long = System.currentTimeMillis(),
    ): DetectedSosAlert {
        return DetectedSosAlert(
            msgIdHex = msgIdHex,
            senderNodeIdHex = senderNodeIdHex,
            callsign = callsign,
            emergencyType = emergencyType,
            note = note,
            lat = lat,
            lon = lon,
            accuracyMeters = accuracyMeters,
            batteryPct = batteryPct,
            hopCount = hopCount,
            receivedAtMs = receivedAtMs,
            sourceTransport = sourceTransport,
        )
    }

    companion object {
        const val PROTOCOL_VERSION = 1
        const val PROTOCOL_TAG = "AEGIS_SOS_V1"
        const val NEARBY_MESSAGE_TYPE = "aegis_sos_v1" // <= 16 chars required by Nearby Messages API
        const val DEFAULT_SOS_TTL = 5

        fun fromSosPayload(
            payload: SosPayload,
            callsign: String,
            emergencyType: SosEmergencyType = SosEmergencyType.GENERAL_SOS,
            msgIdHex: String = MeshPacket.newMsgId().toHexString(),
        ): SosEmergencyPacket {
            val effectiveNote = payload.note.trim().ifBlank { emergencyType.defaultNote }
            return SosEmergencyPacket(
                msgIdHex = msgIdHex,
                senderNodeIdHex = payload.nodeIdHex,
                callsign = callsign,
                emergencyType = emergencyType,
                note = effectiveNote.take(120),
                lat = payload.lat,
                lon = payload.lon,
                accuracyMeters = payload.accuracyMeters,
                batteryPct = payload.batteryPct,
                timestampMs = payload.timestampMs,
                ttl = DEFAULT_SOS_TTL,
                hopCount = 0,
            )
        }

        fun fromWireBytes(bytes: ByteArray): Result<SosEmergencyPacket> = runCatching {
            require(bytes.isNotEmpty() && bytes.size <= 4096) { "Invalid SOS packet length ${bytes.size}" }
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            require(json.optString("tag") == PROTOCOL_TAG) { "Unexpected SOS packet tag" }
            val msgId = json.optString("id").trim()
            require(msgId.length == MeshPacket.MSG_ID_SIZE * 2 && msgId.hexToByteArrayOrNull(MeshPacket.MSG_ID_SIZE) != null) {
                "Invalid SOS msgId"
            }
            val src = json.optString("src").trim()
            require(src.length == MeshPacket.NODE_ID_SIZE * 2 && src.hexToByteArrayOrNull(MeshPacket.NODE_ID_SIZE) != null) {
                "Invalid SOS sender nodeId"
            }
            val latVal = if (json.has("lat") && !json.isNull("lat")) json.optDouble("lat") else null
            val lonVal = if (json.has("lon") && !json.isNull("lon")) json.optDouble("lon") else null
            val validCoords = latVal != null && lonVal != null &&
                !latVal.isNaN() && !lonVal.isNaN() &&
                latVal in -90.0..90.0 && lonVal in -180.0..180.0

            val accVal = if (validCoords && json.has("acc") && !json.isNull("acc")) {
                json.optDouble("acc").toFloat().takeIf { !it.isNaN() }
            } else {
                null
            }

            SosEmergencyPacket(
                version = json.optInt("v", PROTOCOL_VERSION),
                packetTag = PROTOCOL_TAG,
                msgIdHex = msgId.lowercase(Locale.US),
                senderNodeIdHex = src.lowercase(Locale.US),
                callsign = json.optString("cs", "AEGIS-${src.takeLast(4)}").take(24),
                emergencyType = SosEmergencyType.fromWire(json.optString("et")),
                note = json.optString("n", SosEmergencyType.GENERAL_SOS.defaultNote).take(120),
                lat = if (validCoords) latVal else null,
                lon = if (validCoords) lonVal else null,
                accuracyMeters = accVal,
                batteryPct = json.optInt("bat", 100).coerceIn(0, 100),
                timestampMs = json.optLong("ts", System.currentTimeMillis()),
                ttl = json.optInt("ttl", DEFAULT_SOS_TTL).coerceIn(1, 5),
                hopCount = json.optInt("hop", 0).coerceAtLeast(0),
            )
        }
    }
}
