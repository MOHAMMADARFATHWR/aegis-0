package com.example.mesh

import java.util.LinkedHashMap

enum class DeliveryState(val label: String) {
    QUEUED("Queued"),
    RELAYED("Relayed"),
    DELIVERED("Delivered"),
    EXPIRED("Expired"),
}

enum class MessagePriorityRank(val weight: Int) {
    PUBLIC(1),
    GROUP(2),
    DIRECT(3),
    HIGH(4),
    SOS(5),
}

data class DtnEnvelope(
    val msgIdHex: String,
    val packet: MeshPacket,
    val priorityRank: MessagePriorityRank,
    val remainingSprayCopies: Int,
    val hopCount: Int,
    val deliveryState: DeliveryState,
    val createdAtMs: Long,
    val expiresAtMs: Long,
    val forwardedToPeers: MutableSet<String> = mutableSetOf(),
    val nextAttemptAfterMs: Long = 0L,
    /** Unique local queue key; ACKs share the acknowledged message ID on the wire. */
    val storageKey: String = msgIdHex,
)

/**
 * Bounded Spray-and-Wait DTN Router (§9.3):
 * - Default spray budget L = 4 copies, max TTL = 5 hops.
 * - Seen msgId LRU cache (capacity 2048) prevents loops and duplicate delivery.
 * - Priority store quota eviction: SOS > Direct > Group > Public.
 * - Message TTL expiry: 24h standard, 72h SOS.
 * - Jittered rebroadcast timestamps to avoid broadcast storms.
 */
class DtnRouter(
    private val localNodeIdHex: String,
    private val maxStoreCapacity: Int = 256,
    private val maxSeenIds: Int = 2048,
    private val defaultSprayCopies: Int = 4,
    private val maxTtlHops: Int = 5,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    private val store = LinkedHashMap<String, DtnEnvelope>()

    // Access-ordered LRU set of seen msgIdHex strings
    private val seenLru = object : LinkedHashMap<String, Long>(maxSeenIds, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
            size > maxSeenIds
    }

    @Synchronized
    fun enqueueOutbound(
        packet: MeshPacket,
        priority: MessagePriorityRank,
        jitterMs: Long = 0L,
    ): DtnEnvelope {
        val now = nowProvider()
        val ttlWindowMs = if (priority == MessagePriorityRank.SOS) SOS_TTL_MS else STANDARD_TTL_MS
        val boundedPacket = packet.copy(ttl = packet.ttl.coerceIn(1, maxTtlHops))
        seenLru[boundedPacket.msgIdHex] = now

        val envelope = DtnEnvelope(
            msgIdHex = boundedPacket.msgIdHex,
            packet = boundedPacket,
            priorityRank = priority,
            remainingSprayCopies = defaultSprayCopies,
            hopCount = 0,
            deliveryState = DeliveryState.QUEUED,
            createdAtMs = now,
            expiresAtMs = now + ttlWindowMs,
            nextAttemptAfterMs = now + jitterMs,
        )
        insertWithQuota(envelope)
        return envelope
    }

    @Synchronized
    fun onIncomingPacket(
        packet: MeshPacket,
        fromPeerId: String,
        jitterMs: Long = 150L,
    ): IncomingDecision {
        val now = nowProvider()
        purgeExpiredLocked(now)

        if (packet.type == MeshPacketType.ACK) {
            val targetIdHex = packet.msgIdHex
            val isForUs = packet.dstIdHex.equals(localNodeIdHex, ignoreCase = true)
            val existing = if (isForUs) store[targetIdHex] else null
            if (existing != null) {
                val validRecipientAck = existing.packet.isBroadcast ||
                    packet.srcIdHex.equals(existing.packet.dstIdHex, ignoreCase = true)
                if (!validRecipientAck) {
                    return IncomingDecision.IgnoredDuplicate
                }
                store[targetIdHex] = existing.copy(deliveryState = DeliveryState.DELIVERED)
                return IncomingDecision.AckUpdated(targetIdHex)
            }
            if (isForUs || packet.ttl <= 1) return IncomingDecision.IgnoredDuplicate

            // ACKs reuse the original message ID, so keep them under a distinct local key.
            val ackKey = "ack:${packet.msgIdHex}:${packet.srcIdHex}:${packet.dstIdHex}"
            if (store.containsKey(ackKey)) return IncomingDecision.IgnoredDuplicate
            val forwarded = packet.copy(ttl = (packet.ttl - 1).coerceAtMost(maxTtlHops))
            insertWithQuota(
                DtnEnvelope(
                    msgIdHex = forwarded.msgIdHex,
                    packet = forwarded,
                    priorityRank = MessagePriorityRank.SOS,
                    remainingSprayCopies = defaultSprayCopies,
                    hopCount = (maxTtlHops - forwarded.ttl).coerceAtLeast(1),
                    deliveryState = DeliveryState.RELAYED,
                    createdAtMs = now,
                    expiresAtMs = now + SOS_TTL_MS,
                    forwardedToPeers = mutableSetOf(fromPeerId),
                    nextAttemptAfterMs = now + jitterMs,
                    storageKey = ackKey,
                ),
            )
            return IncomingDecision.Accepted(false, true, packet)
        }

        if (seenLru.containsKey(packet.msgIdHex)) {
            return IncomingDecision.IgnoredDuplicate
        }
        seenLru[packet.msgIdHex] = now

        val isForUs = packet.dstIdHex == localNodeIdHex || packet.isBroadcast
        val shouldForward = packet.ttl > 1 && !(packet.dstIdHex == localNodeIdHex && !packet.isBroadcast)

        if (shouldForward) {
            val forwardedTtl = (packet.ttl - 1).coerceAtMost(maxTtlHops)
            val priority = inferPriority(packet)
            val ttlWindowMs = if (priority == MessagePriorityRank.SOS) SOS_TTL_MS else STANDARD_TTL_MS
            val sprayCopies = ((defaultSprayCopies / 2).coerceAtLeast(1))
            val env = DtnEnvelope(
                msgIdHex = packet.msgIdHex,
                packet = packet.copy(ttl = forwardedTtl),
                priorityRank = priority,
                remainingSprayCopies = sprayCopies,
                hopCount = (maxTtlHops - forwardedTtl).coerceAtLeast(1),
                deliveryState = DeliveryState.RELAYED,
                createdAtMs = now,
                expiresAtMs = now + ttlWindowMs,
                forwardedToPeers = mutableSetOf(fromPeerId),
                nextAttemptAfterMs = now + jitterMs,
            )
            insertWithQuota(env)
        }

        return IncomingDecision.Accepted(
            deliveredToLocalUser = isForUs,
            queuedForRelay = shouldForward,
            packet = packet,
        )
    }

    /**
     * Returns packets ready to forward to [peerId] right now under Spray-and-Wait rules.
     */
    @Synchronized
    fun selectPacketsForPeer(peerId: String): List<DtnEnvelope> {
        val now = nowProvider()
        purgeExpiredLocked(now)
        return store.values
            .filter { env ->
                env.deliveryState != DeliveryState.DELIVERED &&
                    env.deliveryState != DeliveryState.EXPIRED &&
                    env.remainingSprayCopies > 0 &&
                    env.packet.ttl > 0 &&
                    now >= env.nextAttemptAfterMs &&
                    peerId !in env.forwardedToPeers
            }
            .sortedByDescending { it.priorityRank.weight }
    }

    @Synchronized
    fun markForwarded(msgIdHex: String, peerId: String): DtnEnvelope? {
        val existing = store[msgIdHex] ?: store.values.firstOrNull { it.msgIdHex == msgIdHex && peerId !in it.forwardedToPeers } ?: return null
        existing.forwardedToPeers.add(peerId)
        val newCopies = (existing.remainingSprayCopies - 1).coerceAtLeast(0)
        val newState = if (existing.deliveryState == DeliveryState.DELIVERED) {
            DeliveryState.DELIVERED
        } else {
            DeliveryState.RELAYED
        }
        val updated = existing.copy(
            remainingSprayCopies = newCopies,
            deliveryState = newState,
        )
        store[existing.storageKey] = updated
        return updated
    }

    @Synchronized
    fun snapshot(): List<DtnEnvelope> {
        purgeExpiredLocked(nowProvider())
        return store.values.sortedByDescending { it.createdAtMs }
    }

    @Synchronized
    fun hasSeen(msgIdHex: String): Boolean = seenLru.containsKey(msgIdHex)

    @Synchronized
    fun purgeExpired(nowMs: Long = nowProvider()) {
        purgeExpiredLocked(nowMs)
    }

    private fun purgeExpiredLocked(nowMs: Long) {
        val iter = store.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (nowMs >= entry.value.expiresAtMs) {
                iter.remove()
            }
        }
    }

    private fun insertWithQuota(envelope: DtnEnvelope) {
        if (!store.containsKey(envelope.storageKey) && store.size >= maxStoreCapacity) {
            // Evict lowest priority, oldest created first (§9.3 SOS > Direct > Group > Public)
            val victim = store.values.minWithOrNull(
                compareBy<DtnEnvelope> { it.priorityRank.weight }.thenBy { it.createdAtMs },
            )
            if (victim != null) {
                store.remove(victim.storageKey)
            }
        }
        store[envelope.storageKey] = envelope
    }

    private fun inferPriority(packet: MeshPacket): MessagePriorityRank {
        return when {
            packet.type == MeshPacketType.SOS ||
                (packet.flags and MeshPacket.FLAG_SOS_PRIORITY) != 0 -> MessagePriorityRank.SOS
            (packet.flags and MeshPacket.FLAG_HIGH_PRIORITY) != 0 -> MessagePriorityRank.HIGH
            (packet.flags and MeshPacket.FLAG_DIRECT_ENC) != 0 -> MessagePriorityRank.DIRECT
            (packet.flags and MeshPacket.FLAG_GROUP_ENC) != 0 -> MessagePriorityRank.GROUP
            else -> MessagePriorityRank.PUBLIC
        }
    }

    sealed interface IncomingDecision {
        data class Accepted(
            val deliveredToLocalUser: Boolean,
            val queuedForRelay: Boolean,
            val packet: MeshPacket,
        ) : IncomingDecision

        data class AckUpdated(val msgIdHex: String) : IncomingDecision
        data object IgnoredDuplicate : IncomingDecision
    }

    companion object {
        const val STANDARD_TTL_MS = 24L * 60L * 60L * 1000L
        const val SOS_TTL_MS = 72L * 60L * 60L * 1000L
    }
}
