package com.example.mesh

import android.net.Uri
import com.example.data.db.MeshMessageEntity
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/**
 * Explicit receipt status for Trusted Circle alerts and trip check-ins.
 *
 * CRITICAL NON-NEGOTIABLE RULE:
 * Never claim a mesh message or emergency alert was delivered without a verified
 * cryptographic delivery receipt (MeshPacketType.ACK).
 */
enum class AlertReceiptStatus(
    val badgeLabel: String,
    val detailDescription: String,
    val isConfirmedReceived: Boolean,
) {
    NONE(
        badgeLabel = "NO ACTIVE ALERT",
        detailDescription = "No alert or check-in dispatched in current session.",
        isConfirmedReceived = false,
    ),
    QUEUED_OFFLINE(
        badgeLabel = "QUEUED OFFLINE (NOT YET RECEIVED)",
        detailDescription = "Encrypted packet stored in local DTN queue awaiting BLE/Nearby radio contact.",
        isConfirmedReceived = false,
    ),
    RELAYED_UNCONFIRMED(
        badgeLabel = "RELAYED VIA MESH (UNCONFIRMED)",
        detailDescription = "Forwarded to an intermediate mesh node; awaiting signed ACK receipt from contact.",
        isConfirmedReceived = false,
    ),
    VERIFIED_ACK_RECEIVED(
        badgeLabel = "DELIVERED • VERIFIED RECEIPT",
        detailDescription = "Signed Ed25519 ACK receipt verified from this contact's device.",
        isConfirmedReceived = true,
    ),
    BLOCKED_RF_SILENT_OR_UNVERIFIED(
        badgeLabel = "BLOCKED (VERIFY KEYS / RF-SILENT)",
        detailDescription = "Alert could not be transmitted because RF-Silent is active or peer SAS is unverified.",
        isConfirmedReceived = false,
    );

    companion object {
        fun fromDeliveryStateLabel(stateLabel: String?): AlertReceiptStatus {
            return when (stateLabel) {
                DeliveryState.DELIVERED.label -> VERIFIED_ACK_RECEIVED
                DeliveryState.RELAYED.label -> RELAYED_UNCONFIRMED
                DeliveryState.QUEUED.label -> QUEUED_OFFLINE
                else -> NONE
            }
        }
    }
}

data class TrustedContact(
    val peerIdHex: String,
    val displayName: String,
    val roleLabel: String = "Family",
    val ed25519PubHex: String,
    val x25519PubHex: String,
    val sasVerified: Boolean = true,
    val shareTripLocation: Boolean = true,
    val receiveEmergencyAlerts: Boolean = true,
    val addedAtMs: Long = System.currentTimeMillis(),
    val lastAlertMsgIdHex: String? = null,
    val lastAlertStatus: AlertReceiptStatus = AlertReceiptStatus.NONE,
    val lastAlertTimestampMs: Long = 0L,
) {
    val hasValidCryptoKeys: Boolean
        get() = peerIdHex.length == 16 &&
            ed25519PubHex.length == 64 &&
            x25519PubHex.length == 64
}

data class TripSafetySession(
    val isActive: Boolean = false,
    val destinationLabel: String = "",
    val etaMinutes: Int = 60,
    val checkInIntervalMinutes: Int = 30,
    val startedAtMs: Long = 0L,
    val etaEpochMs: Long = 0L,
    val shareLocationEnabled: Boolean = true,
    val lastBroadcastAtMs: Long = 0L,
    val lastStatusSummary: String = "No active trip shared.",
)

/**
 * Encodes and parses OpenFamily/Knit-style offline cryptographic invitations
 * (`aegis0://invite?id=...&ed=...&x=...&name=...` or `aegis0://peer?id=...&ed=...&x=...`)
 * so contacts can join a Trusted Circle completely offline via QR or copy/paste URI.
 */
object TrustedCircleInviteCodec {

    fun createInviteUri(
        identity: NodeIdentity,
        displayName: String = identity.shortCallsign(),
        roleHint: String = "Family",
    ): String {
        val cleanName = URLEncoder.encode(displayName.trim().ifBlank { identity.shortCallsign() }, "UTF-8")
        val cleanRole = URLEncoder.encode(roleHint.trim().ifBlank { "Family" }, "UTF-8")
        return "aegis0://invite?id=${identity.nodeIdHex}&ed=${identity.edPubHex}&x=${identity.xPubHex}&name=$cleanName&role=$cleanRole"
    }

    fun parseInviteUri(
        rawInvite: String,
        overrideName: String? = null,
        overrideRole: String? = null,
    ): Result<TrustedContact> = runCatching {
        val trimmed = rawInvite.trim()
        require(trimmed.startsWith("aegis0://invite") || trimmed.startsWith("aegis0://peer")) {
            "Invitation must start with aegis0://invite or aegis0://peer"
        }
        val queryPart = trimmed.substringAfter('?', "")
        require(queryPart.isNotBlank()) { "Invitation URI is missing key parameters." }

        val params = mutableMapOf<String, String>()
        queryPart.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = pair.substring(0, idx).trim().lowercase(Locale.ROOT)
                val v = URLDecoder.decode(pair.substring(idx + 1).trim(), "UTF-8")
                params[k] = v
            }
        }

        val idHex = params["id"]?.lowercase(Locale.ROOT).orEmpty()
        val edHex = params["ed"]?.lowercase(Locale.ROOT).orEmpty()
        val xHex = params["x"]?.lowercase(Locale.ROOT).orEmpty()

        require(idHex.length == 16 && idHex.all { it.isDigit() || it in 'a'..'f' }) {
            "Invalid 16-char node ID in invitation."
        }
        require(edHex.length == 64 && edHex.all { it.isDigit() || it in 'a'..'f' }) {
            "Invalid 32-byte Ed25519 public key in invitation."
        }
        require(xHex.length == 64 && xHex.all { it.isDigit() || it in 'a'..'f' }) {
            "Invalid 32-byte X25519 public key in invitation."
        }

        val resolvedName = overrideName?.trim()?.takeIf { it.isNotBlank() }
            ?: params["name"]?.trim()?.takeIf { it.isNotBlank() }
            ?: "AEGIS-${idHex.takeLast(4).uppercase(Locale.US)}"
        val resolvedRole = overrideRole?.trim()?.takeIf { it.isNotBlank() }
            ?: params["role"]?.trim()?.takeIf { it.isNotBlank() }
            ?: "Family"

        TrustedContact(
            peerIdHex = idHex,
            displayName = resolvedName.take(36),
            roleLabel = resolvedRole.take(24),
            ed25519PubHex = edHex,
            x25519PubHex = xHex,
            sasVerified = true,
            shareTripLocation = true,
            receiveEmergencyAlerts = true,
        )
    }

    fun encodeContactsJson(contacts: List<TrustedContact>): String {
        val arr = JSONArray()
        contacts.forEach { c ->
            arr.put(
                JSONObject().apply {
                    put("peerIdHex", c.peerIdHex)
                    put("displayName", c.displayName)
                    put("roleLabel", c.roleLabel)
                    put("ed25519PubHex", c.ed25519PubHex)
                    put("x25519PubHex", c.x25519PubHex)
                    put("sasVerified", c.sasVerified)
                    put("shareTripLocation", c.shareTripLocation)
                    put("receiveEmergencyAlerts", c.receiveEmergencyAlerts)
                    put("addedAtMs", c.addedAtMs)
                    c.lastAlertMsgIdHex?.let { put("lastAlertMsgIdHex", it) }
                    put("lastAlertStatus", c.lastAlertStatus.name)
                    put("lastAlertTimestampMs", c.lastAlertTimestampMs)
                },
            )
        }
        return arr.toString()
    }

    fun decodeContactsJson(rawJson: String?): List<TrustedContact> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val peerId = obj.optString("peerIdHex", "").lowercase(Locale.ROOT)
                    val edHex = obj.optString("ed25519PubHex", "").lowercase(Locale.ROOT)
                    val xHex = obj.optString("x25519PubHex", "").lowercase(Locale.ROOT)
                    if (peerId.length != 16) continue
                    val statusName = obj.optString("lastAlertStatus", AlertReceiptStatus.NONE.name)
                    val status = runCatching { AlertReceiptStatus.valueOf(statusName) }
                        .getOrDefault(AlertReceiptStatus.NONE)
                    add(
                        TrustedContact(
                            peerIdHex = peerId,
                            displayName = obj.optString("displayName", "AEGIS-${peerId.takeLast(4).uppercase(Locale.US)}"),
                            roleLabel = obj.optString("roleLabel", "Family"),
                            ed25519PubHex = edHex,
                            x25519PubHex = xHex,
                            sasVerified = obj.optBoolean("sasVerified", true),
                            shareTripLocation = obj.optBoolean("shareTripLocation", true),
                            receiveEmergencyAlerts = obj.optBoolean("receiveEmergencyAlerts", true),
                            addedAtMs = obj.optLong("addedAtMs", 0L),
                            lastAlertMsgIdHex = obj.optString("lastAlertMsgIdHex", "").takeIf { it.isNotBlank() },
                            lastAlertStatus = status,
                            lastAlertTimestampMs = obj.optLong("lastAlertTimestampMs", 0L),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encodeTripSessionJson(session: TripSafetySession?): String? {
        if (session == null || !session.isActive) return null
        return JSONObject().apply {
            put("isActive", session.isActive)
            put("destinationLabel", session.destinationLabel)
            put("etaMinutes", session.etaMinutes)
            put("checkInIntervalMinutes", session.checkInIntervalMinutes)
            put("startedAtMs", session.startedAtMs)
            put("etaEpochMs", session.etaEpochMs)
            put("shareLocationEnabled", session.shareLocationEnabled)
            put("lastBroadcastAtMs", session.lastBroadcastAtMs)
            put("lastStatusSummary", session.lastStatusSummary)
        }.toString()
    }

    fun decodeTripSessionJson(rawJson: String?): TripSafetySession {
        if (rawJson.isNullOrBlank()) return TripSafetySession()
        return runCatching {
            val obj = JSONObject(rawJson)
            if (!obj.optBoolean("isActive", false)) return TripSafetySession()
            TripSafetySession(
                isActive = true,
                destinationLabel = obj.optString("destinationLabel", ""),
                etaMinutes = obj.optInt("etaMinutes", 60),
                checkInIntervalMinutes = obj.optInt("checkInIntervalMinutes", 30),
                startedAtMs = obj.optLong("startedAtMs", 0L),
                etaEpochMs = obj.optLong("etaEpochMs", 0L),
                shareLocationEnabled = obj.optBoolean("shareLocationEnabled", true),
                lastBroadcastAtMs = obj.optLong("lastBroadcastAtMs", 0L),
                lastStatusSummary = obj.optString("lastStatusSummary", "Trip active"),
            )
        }.getOrDefault(TripSafetySession())
    }

    /**
     * Reconciles each trusted contact's `lastAlertMsgIdHex` against the live DTN message table.
     * Ensures a contact is marked `VERIFIED_ACK_RECEIVED` ONLY when `MeshMessageEntity.state == "Delivered"`.
     */
    fun reconcileReceiptStatuses(
        contacts: List<TrustedContact>,
        messages: List<MeshMessageEntity>,
    ): List<TrustedContact> {
        if (contacts.isEmpty()) return contacts
        val msgById = messages.associateBy { it.msgId }
        return contacts.map { contact ->
            val msgId = contact.lastAlertMsgIdHex ?: return@map contact
            val msg = msgById[msgId] ?: return@map contact
            val nextStatus = AlertReceiptStatus.fromDeliveryStateLabel(msg.state)
            if (nextStatus != AlertReceiptStatus.NONE && nextStatus != contact.lastAlertStatus) {
                contact.copy(lastAlertStatus = nextStatus)
            } else {
                contact
            }
        }
    }
}
