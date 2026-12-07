package com.example.mesh

import android.content.Context
import com.example.data.db.AegisDatabase
import com.example.data.db.MeshMessageEntity
import com.example.data.db.MeshPeerEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

enum class MeshChannel(val wireName: String, val label: String) {
    PUBLIC("public", "Public"),
    GROUP("group", "Group"),
    DIRECT("direct", "Direct");

    companion object {
        fun fromWire(value: String): MeshChannel =
            entries.firstOrNull { it.wireName == value.lowercase() } ?: PUBLIC
    }
}

class MeshSecurityException(message: String) : IllegalStateException(message)

/**
 * Coordinates DTN queue, Tink encryption/signatures, peer key verification,
 * and SQLCipher-encrypted Room persistence (`mesh_message`, `mesh_peer`).
 */
class MeshRepository(
    val crypto: MeshCrypto,
    private val db: AegisDatabase?,
) {
    val router = DtnRouter(localNodeIdHex = crypto.identity.nodeIdHex)
    private val fragmentReassembler = FragmentReassembler()

    // Cached peer X25519 + Ed25519 public keys keyed by 16-char nodeIdHex
    private val peerKeyCache = ConcurrentHashMap<String, Pair<ByteArray, ByteArray>>() // nodeIdHex -> (edPub, xPub)
    private val verifiedPeerIds = ConcurrentHashMap.newKeySet<String>()

    private val _livePeers = MutableStateFlow<List<MeshPeerEntity>>(emptyList())
    val livePeers: StateFlow<List<MeshPeerEntity>> = _livePeers.asStateFlow()

    private val _localFallbackMessages = MutableStateFlow<List<MeshMessageEntity>>(emptyList())

    @Volatile
    private var groupPassphrase: String = ""

    @Volatile
    var onIncomingSosDetected: ((SosEmergencyPacket) -> Unit)? = null

    fun setGroupPassphrase(passphrase: String) {
        groupPassphrase = passphrase
    }

    fun getGroupPassphrase(): String = groupPassphrase

    fun observeMessages(): Flow<List<MeshMessageEntity>> {
        return db?.meshDao()?.observeMessages() ?: _localFallbackMessages.asStateFlow()
    }

    fun observePeers(): Flow<List<MeshPeerEntity>> {
        return db?.meshDao()?.observePeers() ?: _livePeers.asStateFlow()
    }

    suspend fun queueOutboundMessage(
        channel: MeshChannel,
        text: String,
        priority: String,
        targetPeerIdHex: String? = null,
        lat: Double? = null,
        lon: Double? = null,
        accuracyM: Float? = null,
        batteryPct: Int? = null,
    ): MeshMessageEntity {
        val cleanText = text.trim().take(240)
        if (cleanText.isEmpty()) throw MeshSecurityException("Message cannot be empty.")
        if (channel == MeshChannel.GROUP && groupPassphrase.length < MIN_GROUP_PASSPHRASE_CHARS) {
            throw MeshSecurityException("Group messages are blocked until a passphrase of at least $MIN_GROUP_PASSPHRASE_CHARS characters is configured.")
        }
        val requestedPeerId = targetPeerIdHex?.lowercase()
        if (channel == MeshChannel.DIRECT && requestedPeerId.isNullOrBlank()) {
            throw MeshSecurityException("Choose a verified peer before sending a direct message.")
        }
        if (channel == MeshChannel.DIRECT && requestedPeerId !in verifiedPeerIds) {
            throw MeshSecurityException("Direct message blocked: verify this peer using the shared authentication code first.")
        }
        if (channel == MeshChannel.DIRECT && (requestedPeerId == null || !peerKeyCache.containsKey(requestedPeerId))) {
            throw MeshSecurityException("Direct message blocked: this peer's encryption keys are unavailable. Rediscover the peer and verify its identity.")
        }
        val isSos = priority.equals("sos", ignoreCase = true)
        val payloadJson = JSONObject().apply {
            put("ch", channel.wireName)
            put("txt", cleanText)
            if (lat != null && lon != null) {
                put("lat", lat)
                put("lon", lon)
                accuracyM?.let { put("acc", it.toDouble()) }
            }
            if (isSos && batteryPct != null) {
                put("bat", batteryPct)
            }
        }.toString()
        val rawPayload = payloadJson.toByteArray(Charsets.UTF_8)

        var flags = 0
        if (priority.equals("high", ignoreCase = true)) flags = flags or MeshPacket.FLAG_HIGH_PRIORITY
        if (lat != null && lon != null) flags = flags or MeshPacket.FLAG_HAS_LOCATION
        if (isSos) flags = flags or MeshPacket.FLAG_SOS_PRIORITY

        var dstBytes = MeshPacket.broadcastDstId()
        val wirePayload: ByteArray = when (channel) {
            MeshChannel.GROUP -> {
                flags = flags or MeshPacket.FLAG_GROUP_ENC
                val key = crypto.deriveGroupKey(groupPassphrase)
                crypto.encryptChaCha20Poly1305(key, rawPayload, "group".toByteArray())
            }
            MeshChannel.DIRECT -> {
                val peerBytes = requestedPeerId?.hexToByteArrayOrNull(MeshPacket.NODE_ID_SIZE)
                val peerKeys = requestedPeerId?.let { peerKeyCache[it] }
                if (peerBytes == null || peerKeys == null) throw MeshSecurityException("Direct message blocked: peer key material is invalid.")
                dstBytes = peerBytes
                flags = flags or MeshPacket.FLAG_DIRECT_ENC or MeshPacket.FLAG_REQUEST_ACK
                val sessionKey = crypto.derivePairwiseSessionKey(peerKeys.second)
                crypto.encryptChaCha20Poly1305(sessionKey, rawPayload, peerBytes)
            }
            MeshChannel.PUBLIC -> {
                if (isSos) flags = flags or MeshPacket.FLAG_REQUEST_ACK
                rawPayload
            }
        }

        val packetType = if (isSos) MeshPacketType.SOS else MeshPacketType.MSG
        val rank = when {
            isSos -> MessagePriorityRank.SOS
            priority.equals("high", ignoreCase = true) -> MessagePriorityRank.HIGH
            channel == MeshChannel.DIRECT -> MessagePriorityRank.DIRECT
            channel == MeshChannel.GROUP -> MessagePriorityRank.GROUP
            else -> MessagePriorityRank.PUBLIC
        }

        val unsigned = MeshPacket(
            type = packetType,
            flags = flags,
            ttl = 5,
            msgId = MeshPacket.newMsgId(),
            srcId = crypto.identity.nodeId,
            dstId = dstBytes,
            createdEpochSec = System.currentTimeMillis() / 1000L,
            fragIndex = 0,
            fragCount = 1,
            payload = wirePayload,
        )
        val signed = crypto.signPacket(unsigned)
        val env = router.enqueueOutbound(signed, rank)

        val entity = MeshMessageEntity(
            msgId = env.msgIdHex,
            channel = channel.wireName,
            srcId = crypto.identity.nodeIdHex,
            dstId = signed.dstIdHex,
            payloadText = cleanText,
            ttl = env.packet.ttl,
            hopCount = env.hopCount,
            state = env.deliveryState.label,
            includeLocation = lat != null && lon != null,
            lat = lat,
            lon = lon,
            createdAtMs = env.createdAtMs,
            expiresAtMs = env.expiresAtMs,
        )
        persistMessage(entity)
        return entity
    }

    /**
     * Ingests a verified [SosEmergencyPacket] discovered out-of-band (e.g. Nearby Messages BLE beacon
     * in foreground or background) into the local DTN store & Room feed for Bluetooth mesh relay.
     */
    suspend fun ingestExternalSosPacket(sos: SosEmergencyPacket): MeshMessageEntity? {
        val msgIdBytes = sos.msgIdHex.hexToByteArrayOrNull(MeshPacket.MSG_ID_SIZE) ?: return null
        val srcIdBytes = sos.senderNodeIdHex.hexToByteArrayOrNull(MeshPacket.NODE_ID_SIZE) ?: return null
        if (sos.senderNodeIdHex == crypto.identity.nodeIdHex) return null
        if (router.hasSeen(sos.msgIdHex)) return null

        var flags = MeshPacket.FLAG_SOS_PRIORITY
        if (sos.lat != null && sos.lon != null) {
            flags = flags or MeshPacket.FLAG_HAS_LOCATION
        }
        val packet = MeshPacket(
            type = MeshPacketType.SOS,
            flags = flags,
            ttl = sos.ttl.coerceIn(1, 5),
            msgId = msgIdBytes,
            srcId = srcIdBytes,
            dstId = MeshPacket.broadcastDstId(),
            createdEpochSec = (sos.timestampMs / 1000L).coerceAtLeast(1L),
            fragIndex = 0,
            fragCount = 1,
            payload = sos.toMeshPayloadJson().toByteArray(Charsets.UTF_8),
        )
        val decision = router.onIncomingPacket(packet, fromPeerId = "nearby_messages")
        if (decision is DtnRouter.IncomingDecision.IgnoredDuplicate) return null

        val now = System.currentTimeMillis()
        val entity = MeshMessageEntity(
            msgId = sos.msgIdHex,
            channel = MeshChannel.PUBLIC.wireName,
            srcId = sos.senderNodeIdHex,
            dstId = MeshPacket.broadcastDstId().toHexString(),
            payloadText = sos.formatWireSummary(),
            ttl = sos.ttl.coerceIn(1, 5),
            hopCount = (sos.hopCount + 1).coerceAtLeast(1),
            state = DeliveryState.RELAYED.label,
            includeLocation = sos.lat != null && sos.lon != null,
            lat = sos.lat,
            lon = sos.lon,
            createdAtMs = sos.timestampMs,
            expiresAtMs = now + DtnRouter.SOS_TTL_MS,
        )
        persistMessage(entity)
        return entity
    }

    fun buildKeyAnnouncePacket(): MeshPacket {
        val body = JSONObject().apply {
            put("name", crypto.identity.shortCallsign())
            put("ed", crypto.identity.edPubHex)
            put("x", crypto.identity.xPubHex)
        }.toString().toByteArray(Charsets.UTF_8)

        return crypto.signPacket(
            MeshPacket(
                type = MeshPacketType.KEY_ANNOUNCE,
                flags = 0,
                ttl = 2,
                msgId = MeshPacket.newMsgId(),
                srcId = crypto.identity.nodeId,
                dstId = MeshPacket.broadcastDstId(),
                createdEpochSec = System.currentTimeMillis() / 1000L,
                fragIndex = 0,
                fragCount = 1,
                payload = body,
            ),
        )
    }

    suspend fun handleIncomingBytes(
        rawBytes: ByteArray,
        fromTransportPeerId: String,
        rssiDbm: Int,
    ): MeshPacket? {
        val decoded = MeshPacket.decode(rawBytes).getOrNull() ?: return null
        val assembled = fragmentReassembler.acceptFragment(decoded) ?: return null

        // Verify signature if sender's Ed25519 key is known
        val knownSenderKeys = peerKeyCache[assembled.srcIdHex]
        // Delivery receipts change durable message state and must be authenticated.
        // Unknown or invalid ACKs are dropped instead of being treated as delivery proof.
        if (assembled.type == MeshPacketType.ACK &&
            (knownSenderKeys == null || !crypto.verifyPacket(assembled, knownSenderKeys.first))) {
            return null
        }
        if (knownSenderKeys != null && !crypto.verifyPacket(assembled, knownSenderKeys.first)) {
            return null
        }

        if (assembled.type == MeshPacketType.KEY_ANNOUNCE || assembled.type == MeshPacketType.PEER_HELLO) {
            handleKeyAnnounce(assembled, rssiDbm)
            return null
        }

        val decision = router.onIncomingPacket(assembled, fromTransportPeerId)
        when (decision) {
            is DtnRouter.IncomingDecision.AckUpdated -> {
                updateMessageState(decision.msgIdHex, DeliveryState.DELIVERED.label, null)
                return null
            }
            DtnRouter.IncomingDecision.IgnoredDuplicate -> return null
            is DtnRouter.IncomingDecision.Accepted -> {
                if (decision.deliveredToLocalUser) {
                    val plaintextBytes = decryptIncomingPayload(assembled)
                    val parsed = plaintextBytes?.let { bytes ->
                        runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull()
                    }
                    if (parsed != null) {
                        val channel = parsed.optString("ch", "public")
                        val txt = parsed.optString("txt", "[Encrypted payload]")
                        val lat = if (parsed.has("lat")) parsed.optDouble("lat") else null
                        val lon = if (parsed.has("lon")) parsed.optDouble("lon") else null
                        val now = System.currentTimeMillis()
                        persistMessage(
                            MeshMessageEntity(
                                msgId = assembled.msgIdHex,
                                channel = channel,
                                srcId = assembled.srcIdHex,
                                dstId = assembled.dstIdHex,
                                payloadText = txt,
                                ttl = assembled.ttl,
                                hopCount = (5 - assembled.ttl).coerceAtLeast(1),
                                state = DeliveryState.DELIVERED.label,
                                includeLocation = lat != null && lon != null,
                                lat = lat,
                                lon = lon,
                                createdAtMs = assembled.createdEpochSec * 1000L,
                                expiresAtMs = now + DtnRouter.STANDARD_TTL_MS,
                            ),
                        )
                        if (assembled.type == MeshPacketType.SOS && assembled.srcIdHex != crypto.identity.nodeIdHex) {
                            val acc = if (parsed.has("acc") && !parsed.isNull("acc")) parsed.optDouble("acc").toFloat() else null
                            val sosPacket = SosEmergencyPacket(
                                msgIdHex = assembled.msgIdHex,
                                senderNodeIdHex = assembled.srcIdHex,
                                callsign = "AEGIS-${assembled.srcIdHex.takeLast(4).uppercase()}",
                                emergencyType = SosEmergencyType.fromWire(parsed.optString("sos_type", "")),
                                note = txt.take(120),
                                lat = lat,
                                lon = lon,
                                accuracyMeters = acc,
                                batteryPct = parsed.optInt("bat", 100).coerceIn(0, 100),
                                timestampMs = assembled.createdEpochSec * 1000L,
                                ttl = assembled.ttl.coerceIn(1, 5),
                                hopCount = (5 - assembled.ttl).coerceAtLeast(1),
                            )
                            onIncomingSosDetected?.invoke(sosPacket)
                        }
                    }

                    if ((assembled.flags and MeshPacket.FLAG_REQUEST_ACK) != 0) {
                        return crypto.signPacket(
                            MeshPacket(
                                type = MeshPacketType.ACK,
                                flags = 0,
                                ttl = 4,
                                msgId = assembled.msgId,
                                srcId = crypto.identity.nodeId,
                                dstId = assembled.srcId,
                                createdEpochSec = System.currentTimeMillis() / 1000L,
                                fragIndex = 0,
                                fragCount = 1,
                                payload = ByteArray(0),
                            ),
                        )
                    }
                }
                return null
            }
        }
    }

    private suspend fun handleKeyAnnounce(packet: MeshPacket, rssiDbm: Int) {
        val obj = runCatching { JSONObject(String(packet.payload, Charsets.UTF_8)) }.getOrNull() ?: return
        val edHex = obj.optString("ed", "")
        val xHex = obj.optString("x", "")
        val edPub = edHex.hexToByteArrayOrNull(32) ?: return
        val xPub = xHex.hexToByteArrayOrNull(32) ?: return
        if (!crypto.verifyPacket(packet, edPub)) return

        peerKeyCache[packet.srcIdHex] = edPub to xPub
        val displayName = obj.optString("name", "Node-${packet.srcIdHex.takeLast(4)}")
        val peer = MeshPeerEntity(
            peerId = packet.srcIdHex,
            displayName = displayName,
            publicKeyHex = edHex,
            verified = packet.srcIdHex in verifiedPeerIds,
            lastRssi = rssiDbm,
            lastSeenMs = System.currentTimeMillis(),
        )
        upsertPeer(peer)
    }

    private fun decryptIncomingPayload(packet: MeshPacket): ByteArray? {
        return when {
            (packet.flags and MeshPacket.FLAG_DIRECT_ENC) != 0 -> {
                val senderKeys = peerKeyCache[packet.srcIdHex] ?: return null
                val sessionKey = crypto.derivePairwiseSessionKey(senderKeys.second)
                crypto.decryptChaCha20Poly1305(sessionKey, packet.payload, packet.dstId).getOrNull()
            }
            (packet.flags and MeshPacket.FLAG_GROUP_ENC) != 0 -> {
                if (groupPassphrase.isBlank()) return null
                val groupKey = crypto.deriveGroupKey(groupPassphrase)
                crypto.decryptChaCha20Poly1305(groupKey, packet.payload, "group".toByteArray()).getOrNull()
            }
            else -> packet.payload
        }
    }

    suspend fun verifyPeerOutOfBand(peerId: String, verified: Boolean) {
        if (verified) verifiedPeerIds.add(peerId) else verifiedPeerIds.remove(peerId)
        val existing = _livePeers.value.firstOrNull { it.peerId == peerId } ?: return
        upsertPeer(existing.copy(verified = verified))
    }

    suspend fun registerTrustedContactKeys(contact: TrustedContact) {
        val peerId = contact.peerIdHex.lowercase()
        val edPub = contact.ed25519PubHex.hexToByteArrayOrNull(32)
        val xPub = contact.x25519PubHex.hexToByteArrayOrNull(32)
        if (edPub != null && xPub != null) {
            peerKeyCache[peerId] = edPub to xPub
        }
        if (contact.sasVerified) {
            verifiedPeerIds.add(peerId)
        } else {
            verifiedPeerIds.remove(peerId)
        }
        val existing = _livePeers.value.firstOrNull { it.peerId == peerId }
        val peer = MeshPeerEntity(
            peerId = peerId,
            displayName = contact.displayName,
            publicKeyHex = contact.ed25519PubHex.ifBlank { existing?.publicKeyHex.orEmpty() },
            verified = contact.sasVerified,
            lastRssi = existing?.lastRssi ?: -65,
            lastSeenMs = existing?.lastSeenMs ?: contact.addedAtMs,
        )
        upsertPeer(peer)
    }

    fun getCachedX25519PubHex(peerIdHex: String): String? {
        return peerKeyCache[peerIdHex.lowercase()]?.second?.toHexString()
    }

    fun shortAuthStringForPeer(peerPublicKeyHex: String): String? {
        val pub = peerPublicKeyHex.hexToByteArrayOrNull(32) ?: return null
        return crypto.shortAuthStringForPeer(pub)
    }

    suspend fun recordTransportPeers(peers: List<MeshPeerInfo>) {
        val now = System.currentTimeMillis()
        peers.forEach { info ->
            val current = _livePeers.value.firstOrNull { it.peerId == info.transportPeerId }
            val entity = MeshPeerEntity(
                peerId = info.transportPeerId,
                displayName = info.displayName,
                publicKeyHex = current?.publicKeyHex ?: "",
                verified = info.transportPeerId in verifiedPeerIds || (current?.verified == true),
                lastRssi = info.rssiDbm,
                lastSeenMs = now,
            )
            upsertPeer(entity)
        }
    }

    suspend fun updateMessageState(msgIdHex: String, newState: String, newHopCount: Int?) {
        val list = _localFallbackMessages.value.map { msg ->
            if (msg.msgId == msgIdHex) {
                msg.copy(state = newState, hopCount = newHopCount ?: msg.hopCount)
            } else {
                msg
            }
        }
        _localFallbackMessages.value = list
        val updated = list.firstOrNull { it.msgId == msgIdHex }
        if (updated != null) {
            runCatching { db?.meshDao()?.upsertMessage(updated) }
        }
    }

    private suspend fun persistMessage(entity: MeshMessageEntity) {
        _localFallbackMessages.value = listOf(entity) + _localFallbackMessages.value.filterNot { it.msgId == entity.msgId }
        runCatching { db?.meshDao()?.upsertMessage(entity) }
    }

    private suspend fun upsertPeer(peer: MeshPeerEntity) {
        _livePeers.value = (listOf(peer) + _livePeers.value.filterNot { it.peerId == peer.peerId })
            .sortedByDescending { it.lastSeenMs }
        runCatching { db?.meshDao()?.upsertPeer(peer) }
    }

    companion object {
        const val MIN_GROUP_PASSPHRASE_CHARS = 12
        @Volatile
        private var sharedInstance: MeshRepository? = null

        fun getOrCreate(context: Context): MeshRepository {
            return sharedInstance ?: synchronized(this) {
                sharedInstance ?: run {
                    val appCtx = context.applicationContext
                    val crypto = MeshCrypto.loadOrCreate(appCtx)
                    val db = runCatching { AegisDatabase.getInstance(appCtx) }.getOrNull()
                    MeshRepository(crypto, db).also { sharedInstance = it }
                }
            }
        }

        fun resetForWipe() {
            synchronized(this) {
                sharedInstance = null
            }
        }
    }
}
