package com.example.mesh

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MeshProtocolTest {

    @Test
    fun `packet codec encode decode round-trip preserves all fields and Ed25519 signature`() {
        val alice = MeshCrypto.createEphemeral()
        val bob = MeshCrypto.createEphemeral()
        val payload = """{"ch":"direct","txt":"Spring dry, head east"}""".toByteArray(Charsets.UTF_8)

        val packet = alice.signPacket(
            MeshPacket(
                type = MeshPacketType.MSG,
                flags = MeshPacket.FLAG_DIRECT_ENC or MeshPacket.FLAG_REQUEST_ACK,
                ttl = 5,
                msgId = MeshPacket.newMsgId(),
                srcId = alice.identity.nodeId,
                dstId = bob.identity.nodeId,
                createdEpochSec = 1_764_672_000L,
                fragIndex = 0,
                fragCount = 1,
                payload = payload,
            ),
        )

        val wire = packet.encode()
        assertEquals(MeshPacket.HEADER_SIZE + payload.size + MeshPacket.SIGNATURE_SIZE, wire.size)

        val decoded = MeshPacket.decode(wire).getOrThrow()
        assertEquals(packet, decoded)
        assertTrue(alice.verifyPacket(decoded, alice.identity.ed25519PublicKey))

        // Flip 1 byte in payload -> signature check fails
        val tampered = decoded.copy(payload = payload.copyOf().apply { this[0] = (this[0].toInt() xor 0xFF).toByte() })
        assertFalse(alice.verifyPacket(tampered, alice.identity.ed25519PublicKey))
    }

    @Test
    fun `packet decode safely rejects malformed and fuzzed inputs without crashing`() {
        val malformedCases = listOf(
            ByteArray(0),
            ByteArray(111), // < MIN_PACKET_SIZE
            ByteArray(120) { 0x7F }, // invalid version 0x7F
            ByteArray(112).apply { this[0] = 1; this[1] = 99 }, // unknown type
            ByteArray(120).apply { this[0] = 1; this[1] = 1; this[45] = 0; this[44] = 0 }, // fragCount == 0
        )
        malformedCases.forEach { bytes ->
            assertTrue("Expected decode failure for ${bytes.size} bytes", MeshPacket.decode(bytes).isFailure)
        }

        val rng = Random(42)
        repeat(200) {
            val len = rng.nextInt(0, 260)
            val noise = rng.nextBytes(len)
            // Must never throw uncaught exception
            MeshPacket.decode(noise)
        }
    }

    @Test
    fun `fragmenter splits oversized payload reassembles out-of-order and expires after 60s`() {
        val alice = MeshCrypto.createEphemeral()
        val bigText = "AEGIS-0-RELAY-DATA-".repeat(22).toByteArray(Charsets.UTF_8) // > 400 bytes
        val base = MeshPacket(
            type = MeshPacketType.MSG,
            flags = MeshPacket.FLAG_HAS_LOCATION,
            ttl = 4,
            msgId = MeshPacket.newMsgId(),
            srcId = alice.identity.nodeId,
            dstId = MeshPacket.broadcastDstId(),
            createdEpochSec = 1_764_672_100L,
            fragIndex = 0,
            fragCount = 1,
            payload = bigText,
        )

        val fragments = FragmentReassembler.fragmentAndSign(
            basePacket = base,
            maxChunkPayloadBytes = 120,
            signer = alice::signBytes,
        )
        assertTrue(fragments.size >= 4)
        fragments.forEach { frag ->
            assertTrue(alice.verifyPacket(frag, alice.identity.ed25519PublicKey))
        }

        var clockMs = 1_000_000L
        val reassembler = FragmentReassembler(timeoutMs = 60_000L, nowProvider = { clockMs })

        // Feed fragments in reverse order
        for (i in fragments.lastIndex downTo 1) {
            assertNull(reassembler.acceptFragment(fragments[i]))
        }
        val completed = reassembler.acceptFragment(fragments[0])
        assertNotNull(completed)
        assertArrayEquals(bigText, completed!!.payload)

        // Verify 60s expiry purges incomplete buckets
        val incomplete = fragments.dropLast(1)
        incomplete.forEach { reassembler.acceptFragment(it) }
        assertEquals(1, reassembler.activeBucketCount())
        clockMs += 65_000L
        reassembler.purgeExpired()
        assertEquals(0, reassembler.activeBucketCount())
    }

    @Test
    fun `X25519 pairwise session, Group HKDF ChaCha20Poly1305, and 6-digit SAS match`() {
        val alice = MeshCrypto.createEphemeral()
        val bob = MeshCrypto.createEphemeral()

        // Symmetric 6-digit SAS comparison
        assertEquals(
            alice.shortAuthStringForPeer(bob.identity.ed25519PublicKey),
            bob.shortAuthStringForPeer(alice.identity.ed25519PublicKey),
        )

        // Pairwise X25519 + HKDF-SHA256 + ChaCha20-Poly1305
        val aliceSession = alice.derivePairwiseSessionKey(bob.identity.x25519PublicKey)
        val bobSession = bob.derivePairwiseSessionKey(alice.identity.x25519PublicKey)
        assertArrayEquals(aliceSession, bobSession)

        val secret = "Meet at ridge cache 04:30".toByteArray(Charsets.UTF_8)
        val cipher = alice.encryptChaCha20Poly1305(aliceSession, secret, bob.identity.nodeId)
        val plain = bob.decryptChaCha20Poly1305(bobSession, cipher, bob.identity.nodeId).getOrThrow()
        assertArrayEquals(secret, plain)

        // Group key encryption/decryption
        val groupKeyA = alice.deriveGroupKey("Sierra-Hotel-42")
        val groupKeyB = bob.deriveGroupKey("Sierra-Hotel-42")
        val gCipher = alice.encryptChaCha20Poly1305(groupKeyA, secret, "group".toByteArray())
        val gPlain = bob.decryptChaCha20Poly1305(groupKeyB, gCipher, "group".toByteArray()).getOrThrow()
        assertArrayEquals(secret, gPlain)
    }

    @Test
    fun `DTN Spray-and-Wait delivers across partitioned topology with zero loops and priority eviction`() {
        var nowMs = 10_000L
        val nodeA = MeshCrypto.createEphemeral()
        val nodeB = MeshCrypto.createEphemeral()
        val nodeC = MeshCrypto.createEphemeral()
        val nodeD = MeshCrypto.createEphemeral()

        val routerA = DtnRouter(nodeA.identity.nodeIdHex, maxStoreCapacity = 3, nowProvider = { nowMs })
        val routerB = DtnRouter(nodeB.identity.nodeIdHex, nowProvider = { nowMs })
        val routerC = DtnRouter(nodeC.identity.nodeIdHex, nowProvider = { nowMs })
        val routerD = DtnRouter(nodeD.identity.nodeIdHex, nowProvider = { nowMs })

        val msgPacket = nodeA.signPacket(
            MeshPacket(
                type = MeshPacketType.MSG,
                flags = MeshPacket.FLAG_DIRECT_ENC or MeshPacket.FLAG_REQUEST_ACK,
                ttl = 5,
                msgId = MeshPacket.newMsgId(),
                srcId = nodeA.identity.nodeId,
                dstId = nodeD.identity.nodeId,
                createdEpochSec = 100L,
                fragIndex = 0,
                fragCount = 1,
                payload = "Bridge out".toByteArray(),
            ),
        )
        routerA.enqueueOutbound(msgPacket, MessagePriorityRank.DIRECT, jitterMs = 0L)

        // Step 1: Partition 1 (A <-> B). C & D are disconnected.
        val forB = routerA.selectPacketsForPeer(nodeB.identity.nodeIdHex)
        assertEquals(1, forB.size)
        val decB = routerB.onIncomingPacket(forB[0].packet, nodeA.identity.nodeIdHex, jitterMs = 0L)
        assertTrue(decB is DtnRouter.IncomingDecision.Accepted)
        assertFalse((decB as DtnRouter.IncomingDecision.Accepted).deliveredToLocalUser)
        assertTrue(decB.queuedForRelay)
        routerA.markForwarded(forB[0].msgIdHex, nodeB.identity.nodeIdHex)

        // Loop protection: sending same packet back to A or again to B is suppressed
        assertTrue(routerA.onIncomingPacket(msgPacket, nodeB.identity.nodeIdHex) is DtnRouter.IncomingDecision.IgnoredDuplicate)
        assertTrue(routerA.selectPacketsForPeer(nodeB.identity.nodeIdHex).isEmpty())

        // Step 2: B moves into Partition 2 (B <-> C <-> D).
        nowMs += 5_000L
        val forC = routerB.selectPacketsForPeer(nodeC.identity.nodeIdHex)
        assertEquals(1, forC.size)
        val decC = routerC.onIncomingPacket(forC[0].packet, nodeB.identity.nodeIdHex, jitterMs = 0L)
        assertTrue(decC is DtnRouter.IncomingDecision.Accepted && decC.queuedForRelay)
        routerB.markForwarded(forC[0].msgIdHex, nodeC.identity.nodeIdHex)

        val forD = routerC.selectPacketsForPeer(nodeD.identity.nodeIdHex)
        assertEquals(1, forD.size)
        val decD = routerD.onIncomingPacket(forD[0].packet, nodeC.identity.nodeIdHex, jitterMs = 0L)
        assertTrue(decD is DtnRouter.IncomingDecision.Accepted)
        assertTrue((decD as DtnRouter.IncomingDecision.Accepted).deliveredToLocalUser)
        assertFalse(decD.queuedForRelay) // Destination reached -> stop forwarding

        // Step 3: Priority store eviction on routerA (maxStoreCapacity = 3): SOS evicts Public, never SOS
        val sosPacket = msgPacket.copy(type = MeshPacketType.SOS, msgId = MeshPacket.newMsgId(), flags = MeshPacket.FLAG_SOS_PRIORITY)
        val pub1 = msgPacket.copy(msgId = MeshPacket.newMsgId(), flags = 0)
        val pub2 = msgPacket.copy(msgId = MeshPacket.newMsgId(), flags = 0)
        routerA.enqueueOutbound(sosPacket, MessagePriorityRank.SOS)
        routerA.enqueueOutbound(pub1, MessagePriorityRank.PUBLIC)
        routerA.enqueueOutbound(pub2, MessagePriorityRank.PUBLIC)
        assertTrue(routerA.snapshot().any { it.msgIdHex == sosPacket.msgIdHex })
    }
}
