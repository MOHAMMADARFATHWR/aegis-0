package com.example.mesh

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class MeshPacketType(val code: Byte) {
    MSG(1),
    ACK(2),
    SOS(3),
    PEER_HELLO(4),
    KEY_ANNOUNCE(5);

    companion object {
        fun fromCode(code: Byte): MeshPacketType? = entries.firstOrNull { it.code == code }
    }
}

/**
 * Exact §9.2 Binary Mesh Packet Layout (112 bytes fixed framing + variable payload):
 * [ver:1][type:1][flags:1][ttl:1][msgId:16][srcId:8][dstId:8 (0 = broadcast)]
 * [created:8 (epoch s)][seq/frag:2][payloadLen:2][payload:N][sig:64]
 */
data class MeshPacket(
    val version: Byte = PROTOCOL_VERSION,
    val type: MeshPacketType,
    val flags: Int,
    val ttl: Int,
    val msgId: ByteArray,      // 16 bytes
    val srcId: ByteArray,      // 8 bytes
    val dstId: ByteArray,      // 8 bytes (all 0s = broadcast)
    val createdEpochSec: Long, // 8 bytes
    val fragIndex: Int,        // 0..255
    val fragCount: Int,        // 1..255
    val payload: ByteArray,
    val signature: ByteArray = ByteArray(SIGNATURE_SIZE), // 64 bytes Ed25519
) {
    init {
        require(msgId.size == MSG_ID_SIZE) { "msgId must be 16 bytes" }
        require(srcId.size == NODE_ID_SIZE) { "srcId must be 8 bytes" }
        require(dstId.size == NODE_ID_SIZE) { "dstId must be 8 bytes" }
        require(signature.size == SIGNATURE_SIZE) { "signature must be 64 bytes" }
        require(ttl in 0..255) { "ttl out of range" }
        require(fragCount in 1..255) { "fragCount must be 1..255" }
        require(fragIndex in 0 until fragCount) { "fragIndex must be < fragCount" }
    }

    val msgIdHex: String get() = msgId.toHexString()
    val srcIdHex: String get() = srcId.toHexString()
    val dstIdHex: String get() = dstId.toHexString()
    val isBroadcast: Boolean get() = dstId.all { it == 0.toByte() }

    /**
     * Exact bytes covered by the Ed25519 signature (header + payload, excluding 64B trailer).
     */
    fun signingBytes(): ByteArray {
        val buf = ByteBuffer.allocate(HEADER_SIZE + payload.size).order(ByteOrder.BIG_ENDIAN)
        buf.put(version)
        buf.put(type.code)
        buf.put((flags and 0xFF).toByte())
        buf.put((ttl and 0xFF).toByte())
        buf.put(msgId)
        buf.put(srcId)
        buf.put(dstId)
        buf.putLong(createdEpochSec)
        buf.put((fragIndex and 0xFF).toByte())
        buf.put((fragCount and 0xFF).toByte())
        buf.putShort((payload.size and 0xFFFF).toShort())
        buf.put(payload)
        return buf.array()
    }

    fun encode(): ByteArray {
        val body = signingBytes()
        return ByteArray(body.size + SIGNATURE_SIZE).apply {
            body.copyInto(this, 0)
            signature.copyInto(this, body.size)
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MeshPacket) return false
        return version == other.version &&
            type == other.type &&
            flags == other.flags &&
            ttl == other.ttl &&
            msgId.contentEquals(other.msgId) &&
            srcId.contentEquals(other.srcId) &&
            dstId.contentEquals(other.dstId) &&
            createdEpochSec == other.createdEpochSec &&
            fragIndex == other.fragIndex &&
            fragCount == other.fragCount &&
            payload.contentEquals(other.payload) &&
            signature.contentEquals(other.signature)
    }

    override fun hashCode(): Int {
        var result = version.toInt()
        result = 31 * result + type.hashCode()
        result = 31 * result + flags
        result = 31 * result + ttl
        result = 31 * result + msgId.contentHashCode()
        result = 31 * result + srcId.contentHashCode()
        result = 31 * result + dstId.contentHashCode()
        result = 31 * result + createdEpochSec.hashCode()
        result = 31 * result + fragIndex
        result = 31 * result + fragCount
        result = 31 * result + payload.contentHashCode()
        result = 31 * result + signature.contentHashCode()
        return result
    }

    companion object {
        const val PROTOCOL_VERSION: Byte = 1
        const val MSG_ID_SIZE = 16
        const val NODE_ID_SIZE = 8
        const val HEADER_SIZE = 48 // 1+1+1+1 + 16 + 8 + 8 + 8 + 2 + 2
        const val SIGNATURE_SIZE = 64
        const val MIN_PACKET_SIZE = HEADER_SIZE + SIGNATURE_SIZE // 112 bytes
        const val MAX_PAYLOAD_SIZE = 8192

        const val FLAG_HAS_LOCATION = 0x01
        const val FLAG_GROUP_ENC = 0x02
        const val FLAG_DIRECT_ENC = 0x04
        const val FLAG_SOS_PRIORITY = 0x08
        const val FLAG_REQUEST_ACK = 0x10
        const val FLAG_HIGH_PRIORITY = 0x20

        fun newMsgId(): ByteArray {
            val uuid = UUID.randomUUID()
            return ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN)
                .putLong(uuid.mostSignificantBits)
                .putLong(uuid.leastSignificantBits)
                .array()
        }

        fun broadcastDstId(): ByteArray = ByteArray(NODE_ID_SIZE)

        fun decode(raw: ByteArray): Result<MeshPacket> = runCatching {
            require(raw.size >= MIN_PACKET_SIZE) {
                "Packet truncated (${raw.size} < $MIN_PACKET_SIZE)"
            }
            val buf = ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN)
            val version = buf.get()
            require(version == PROTOCOL_VERSION) { "Unsupported version: $version" }

            val typeCode = buf.get()
            val type = MeshPacketType.fromCode(typeCode)
                ?: throw IllegalArgumentException("Unknown packet type: $typeCode")

            val flags = buf.get().toInt() and 0xFF
            val ttl = buf.get().toInt() and 0xFF

            val msgId = ByteArray(MSG_ID_SIZE).also { buf.get(it) }
            val srcId = ByteArray(NODE_ID_SIZE).also { buf.get(it) }
            val dstId = ByteArray(NODE_ID_SIZE).also { buf.get(it) }
            val createdEpochSec = buf.long
            val fragIndex = buf.get().toInt() and 0xFF
            val fragCount = buf.get().toInt() and 0xFF
            val payloadLen = buf.short.toInt() and 0xFFFF

            require(fragCount in 1..255) { "Invalid fragCount=$fragCount" }
            require(fragIndex < fragCount) { "fragIndex=$fragIndex >= fragCount=$fragCount" }
            require(payloadLen <= MAX_PAYLOAD_SIZE) { "Payload exceeds limit: $payloadLen" }
            val expectedTotal = HEADER_SIZE + payloadLen + SIGNATURE_SIZE
            require(raw.size == expectedTotal) {
                "Length mismatch: actual=${raw.size}, expected=$expectedTotal"
            }

            val payload = ByteArray(payloadLen).also { buf.get(it) }
            val sig = ByteArray(SIGNATURE_SIZE).also { buf.get(it) }

            MeshPacket(
                version = version,
                type = type,
                flags = flags,
                ttl = ttl,
                msgId = msgId,
                srcId = srcId,
                dstId = dstId,
                createdEpochSec = createdEpochSec,
                fragIndex = fragIndex,
                fragCount = fragCount,
                payload = payload,
                signature = sig,
            )
        }
    }
}

/**
 * BLE MTU Fragmenter & 60s Reassembly Buffer (§9.2).
 */
class FragmentReassembler(
    private val timeoutMs: Long = 60_000L,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    private data class Bucket(
        val firstSeenMs: Long,
        val fragCount: Int,
        val parts: MutableMap<Int, ByteArray> = mutableMapOf(),
        val template: MeshPacket,
    )

    private val buckets = ConcurrentHashMap<String, Bucket>()

    /**
     * Feeds a decoded fragment packet. Returns the reassembled single-frame MeshPacket
     * once all fragments arrive before the 60s expiry window, else null.
     */
    fun acceptFragment(packet: MeshPacket): MeshPacket? {
        purgeExpired()
        if (packet.fragCount == 1) return packet

        val key = "${packet.srcIdHex}:${packet.msgIdHex}:${packet.fragCount}"
        val bucket = buckets.getOrPut(key) {
            Bucket(
                firstSeenMs = nowProvider(),
                fragCount = packet.fragCount,
                template = packet,
            )
        }
        if ((nowProvider() - bucket.firstSeenMs) > timeoutMs) {
            buckets.remove(key)
            return null
        }
        bucket.parts[packet.fragIndex] = packet.payload
        if (bucket.parts.size < bucket.fragCount) return null

        buckets.remove(key)
        val totalLen = (0 until bucket.fragCount).sumOf { bucket.parts[it]?.size ?: return null }
        val assembled = ByteArray(totalLen)
        var offset = 0
        for (idx in 0 until bucket.fragCount) {
            val part = bucket.parts[idx] ?: return null
            part.copyInto(assembled, offset)
            offset += part.size
        }
        return bucket.template.copy(
            fragIndex = 0,
            fragCount = 1,
            payload = assembled,
        )
    }

    fun purgeExpired(nowMs: Long = nowProvider()) {
        val iter = buckets.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if ((nowMs - entry.value.firstSeenMs) > timeoutMs) {
                iter.remove()
            }
        }
    }

    fun activeBucketCount(): Int = buckets.size

    companion object {
        /**
         * Splits a large payload into MTU-friendly fragments and signs each fragment frame.
         */
        fun fragmentAndSign(
            basePacket: MeshPacket,
            maxChunkPayloadBytes: Int = 120,
            signer: (ByteArray) -> ByteArray,
        ): List<MeshPacket> {
            val fullPayload = basePacket.payload
            val safeChunk = maxChunkPayloadBytes.coerceAtLeast(32)
            if (fullPayload.size <= safeChunk) {
                val single = basePacket.copy(fragIndex = 0, fragCount = 1)
                val sig = signer(single.signingBytes())
                return listOf(single.copy(signature = sig))
            }
            val chunks = fullPayload.asSequence().chunked(safeChunk).toList()
            require(chunks.size <= 255) { "Message too large for BLE mesh fragmentation (${chunks.size} chunks)" }
            return chunks.mapIndexed { idx, byteList ->
                val part = basePacket.copy(
                    fragIndex = idx,
                    fragCount = chunks.size,
                    payload = byteList.toByteArray(),
                )
                part.copy(signature = signer(part.signingBytes()))
            }
        }
    }
}

fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }

fun String.hexToByteArrayOrNull(expectedSize: Int? = null): ByteArray? {
    val clean = trim().lowercase()
    if (clean.length % 2 != 0) return null
    if (expectedSize != null && clean.length != expectedSize * 2) return null
    return runCatching {
        ByteArray(clean.length / 2) { idx ->
            clean.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
    }.getOrNull()
}
