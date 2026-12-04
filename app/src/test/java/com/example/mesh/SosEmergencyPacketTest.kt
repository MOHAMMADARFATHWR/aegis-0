package com.example.mesh

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SosEmergencyPacketTest {

    @Test
    fun `wire bytes round-trip preserves all emergency packet fields`() {
        val msgId = "0123456789abcdef0123456789abcdef"
        val senderId = "fedcba9876543210"
        val packet = SosEmergencyPacket(
            msgIdHex = msgId,
            senderNodeIdHex = senderId,
            callsign = "AEGIS-3210",
            emergencyType = SosEmergencyType.MEDICAL,
            note = "Hiker ankle fracture near ridge",
            lat = 39.23726,
            lon = -123.15003,
            accuracyMeters = 6.5f,
            batteryPct = 42,
            timestampMs = 1_764_672_000_000L,
            ttl = 5,
            hopCount = 1,
        )

        val wireBytes = packet.toWireBytes()
        val decoded = SosEmergencyPacket.fromWireBytes(wireBytes).getOrThrow()

        assertEquals(SosEmergencyPacket.PROTOCOL_TAG, decoded.packetTag)
        assertEquals(msgId, decoded.msgIdHex)
        assertEquals(senderId, decoded.senderNodeIdHex)
        assertEquals("AEGIS-3210", decoded.callsign)
        assertEquals(SosEmergencyType.MEDICAL, decoded.emergencyType)
        assertEquals("Hiker ankle fracture near ridge", decoded.note)
        assertEquals(39.23726, decoded.lat!!, 0.00001)
        assertEquals(-123.15003, decoded.lon!!, 0.00001)
        assertEquals(6.5f, decoded.accuracyMeters!!, 0.1f)
        assertEquals(42, decoded.batteryPct)
        assertEquals(5, decoded.ttl)
        assertEquals(1, decoded.hopCount)
        assertTrue(decoded.formatWireSummary().startsWith("[SOS:MEDICAL]"))
    }

    @Test
    fun `fromWireBytes rejects wrong protocol tags, bad ids, and oversized payloads`() {
        val badTag = """{"tag":"OTHER","id":"0123456789abcdef0123456789abcdef","src":"fedcba9876543210"}"""
        val badMsgId = """{"tag":"AEGIS_SOS_V1","id":"short","src":"fedcba9876543210"}"""
        val badSrcId = """{"tag":"AEGIS_SOS_V1","id":"0123456789abcdef0123456789abcdef","src":"xyz"}"""
        val empty = ByteArray(0)
        val tooLarge = ByteArray(5000) { 'a'.code.toByte() }

        assertTrue(SosEmergencyPacket.fromWireBytes(badTag.toByteArray()).isFailure)
        assertTrue(SosEmergencyPacket.fromWireBytes(badMsgId.toByteArray()).isFailure)
        assertTrue(SosEmergencyPacket.fromWireBytes(badSrcId.toByteArray()).isFailure)
        assertTrue(SosEmergencyPacket.fromWireBytes(empty).isFailure)
        assertTrue(SosEmergencyPacket.fromWireBytes(tooLarge).isFailure)
    }

    @Test
    fun `fromWireBytes discards out-of-range coordinates instead of crashing`() {
        val invalidCoordsJson = """
            {"tag":"AEGIS_SOS_V1","id":"0123456789abcdef0123456789abcdef","src":"fedcba9876543210","et":"TRAPPED","n":"Pinned","lat":145.0,"lon":-220.0}
        """.trimIndent()
        val parsed = SosEmergencyPacket.fromWireBytes(invalidCoordsJson.toByteArray()).getOrThrow()

        assertEquals(SosEmergencyType.TRAPPED, parsed.emergencyType)
        assertNull(parsed.lat)
        assertNull(parsed.lon)
    }

    @Test
    fun `fromSosPayload populates defaults and Nearby message type stays within 16 chars`() {
        assertTrue(SosEmergencyPacket.NEARBY_MESSAGE_TYPE.length <= 16)

        val payload = SosPayload(
            nodeIdHex = "0011223344556677",
            timestampMs = 1_700_000_000_000L,
            lat = 37.422,
            lon = -122.084,
            accuracyMeters = 8f,
            fixAgeSeconds = 2L,
            batteryPct = 71,
            note = "   ",
        )
        val packet = SosEmergencyPacket.fromSosPayload(
            payload = payload,
            callsign = "AEGIS-6677",
            emergencyType = SosEmergencyType.RESCUE_NEEDED,
        )

        assertEquals(SosEmergencyType.RESCUE_NEEDED, packet.emergencyType)
        assertEquals(SosEmergencyType.RESCUE_NEEDED.defaultNote, packet.note)
        assertEquals(71, packet.batteryPct)
        assertTrue(packet.toMeshPayloadJson().contains("RESCUE"))
    }

    @Test
    fun `ingestExternalSosPacket queues remote SOS in DTN store, deduplicates, and ignores self`() = runBlocking {
        val localRepo = MeshRepository(MeshCrypto.createEphemeral(), db = null)
        val remoteIdentity = MeshCrypto.createEphemeral().identity

        val remoteSos = SosEmergencyPacket(
            msgIdHex = "aaaaaaaaaaaaaaaabbbbbbbbbbbbbbbb",
            senderNodeIdHex = remoteIdentity.nodeIdHex,
            callsign = remoteIdentity.shortCallsign(),
            emergencyType = SosEmergencyType.TRAPPED,
            note = "Rockfall blocking trail",
            lat = 39.20,
            lon = -123.10,
            batteryPct = 28,
        )

        val ingested = localRepo.ingestExternalSosPacket(remoteSos)
        assertNotNull(ingested)
        assertTrue(ingested!!.payloadText.contains("[SOS:TRAPPED]"))
        assertTrue(localRepo.router.hasSeen(remoteSos.msgIdHex))

        // Duplicate Nearby Messages discovery must be ignored
        assertNull(localRepo.ingestExternalSosPacket(remoteSos))

        // Self-originated SOS beacon heard back must be ignored
        val selfSos = remoteSos.copy(
            msgIdHex = "ccccccccccccccccdddddddddddddddd",
            senderNodeIdHex = localRepo.crypto.identity.nodeIdHex,
        )
        assertNull(localRepo.ingestExternalSosPacket(selfSos))
    }
}
