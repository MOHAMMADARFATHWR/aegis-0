package com.example.mesh

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshRepositorySecurityTest {
    @Test
    fun `group message with missing passphrase fails without queueing plaintext`() = runBlocking {
        val repo = MeshRepository(MeshCrypto.createEphemeral(), db = null)

        val result = runCatching {
            repo.queueOutboundMessage(MeshChannel.GROUP, "private coordinates", "normal")
        }

        assertTrue(result.exceptionOrNull() is MeshSecurityException)
        assertTrue(repo.router.snapshot().isEmpty())
    }

    @Test
    fun `direct message to unverified or keyless peer fails without broadcast`() = runBlocking {
        val repo = MeshRepository(MeshCrypto.createEphemeral(), db = null)
        val peerId = "0123456789abcdef"

        val unverified = runCatching {
            repo.queueOutboundMessage(MeshChannel.DIRECT, "private coordinates", "normal", peerId)
        }
        assertTrue(unverified.exceptionOrNull() is MeshSecurityException)
        assertTrue(repo.router.snapshot().isEmpty())

        repo.verifyPeerOutOfBand(peerId, true)
        val missingKeys = runCatching {
            repo.queueOutboundMessage(MeshChannel.DIRECT, "private coordinates", "normal", peerId)
        }
        assertTrue(missingKeys.exceptionOrNull() is MeshSecurityException)
        assertTrue(repo.router.snapshot().isEmpty())
    }

    @Test
    fun `TrustedCircleInviteCodec creates and parses cryptographic invite URI and rejects invalid keys`() {
        val bobCrypto = MeshCrypto.createEphemeral()
        val inviteUri = TrustedCircleInviteCodec.createInviteUri(
            identity = bobCrypto.identity,
            displayName = "Bob Medic",
            roleHint = "Medic",
        )
        val parsed = TrustedCircleInviteCodec.parseInviteUri(inviteUri).getOrThrow()

        org.junit.Assert.assertEquals(bobCrypto.identity.nodeIdHex, parsed.peerIdHex)
        org.junit.Assert.assertEquals(bobCrypto.identity.edPubHex, parsed.ed25519PubHex)
        org.junit.Assert.assertEquals(bobCrypto.identity.xPubHex, parsed.x25519PubHex)
        org.junit.Assert.assertEquals("Bob Medic", parsed.displayName)
        org.junit.Assert.assertEquals("Medic", parsed.roleLabel)
        assertTrue(parsed.hasValidCryptoKeys)

        val invalidResult = TrustedCircleInviteCodec.parseInviteUri("aegis0://invite?id=1234&ed=abcd&x=ef01")
        assertTrue(invalidResult.isFailure)
    }

    @Test
    fun `Trusted Circle E2EE direct alert stays QUEUED_OFFLINE until verified Ed25519 ACK from recipient arrives`() = runBlocking {
        val aliceCrypto = MeshCrypto.createEphemeral()
        val bobCrypto = MeshCrypto.createEphemeral()
        val malloryCrypto = MeshCrypto.createEphemeral()

        val aliceRepo = MeshRepository(aliceCrypto, db = null)
        val bobRepo = MeshRepository(bobCrypto, db = null)

        val bobInvite = TrustedCircleInviteCodec.createInviteUri(bobCrypto.identity, "Bob Family", "Family")
        val bobContact = TrustedCircleInviteCodec.parseInviteUri(bobInvite).getOrThrow()
        val aliceInvite = TrustedCircleInviteCodec.createInviteUri(aliceCrypto.identity, "Alice Lead", "Team")
        val aliceContact = TrustedCircleInviteCodec.parseInviteUri(aliceInvite).getOrThrow()

        aliceRepo.registerTrustedContactKeys(bobContact)
        bobRepo.registerTrustedContactKeys(aliceContact)

        // Alice queues an encrypted direct emergency alert to Bob while offline
        val outboundEntity = aliceRepo.queueOutboundMessage(
            channel = MeshChannel.DIRECT,
            text = "[CIRCLE ALERT] Need extraction at ridge",
            priority = "sos",
            targetPeerIdHex = bobContact.peerIdHex,
            lat = 37.7749,
            lon = -122.4194,
            batteryPct = 84,
        )

        val initialContact = bobContact.copy(
            lastAlertMsgIdHex = outboundEntity.msgId,
            lastAlertStatus = AlertReceiptStatus.fromDeliveryStateLabel(outboundEntity.state),
        )
        // Must NOT claim delivery before a verified ACK receipt arrives
        org.junit.Assert.assertEquals(AlertReceiptStatus.QUEUED_OFFLINE, initialContact.lastAlertStatus)
        org.junit.Assert.assertFalse(initialContact.lastAlertStatus.isConfirmedReceived)

        val wirePacket = aliceRepo.router.snapshot().first().packet

        // Mallory attempts to spoof an ACK for Bob's direct packet — must be rejected by DtnRouter
        val spoofedAck = malloryCrypto.signPacket(
            MeshPacket(
                type = MeshPacketType.ACK,
                flags = 0,
                ttl = 4,
                msgId = wirePacket.msgId,
                srcId = malloryCrypto.identity.nodeId,
                dstId = aliceCrypto.identity.nodeId,
                createdEpochSec = System.currentTimeMillis() / 1000L,
                fragIndex = 0,
                fragCount = 1,
                payload = ByteArray(0),
            ),
        )
        aliceRepo.handleIncomingBytes(spoofedAck.encode(), malloryCrypto.identity.nodeIdHex, -70)
        val afterSpoof = TrustedCircleInviteCodec.reconcileReceiptStatuses(
            listOf(initialContact),
            listOf(aliceRepo.router.snapshot().first().let {
                outboundEntity.copy(state = it.deliveryState.label)
            }),
        ).first()
        org.junit.Assert.assertEquals(AlertReceiptStatus.QUEUED_OFFLINE, afterSpoof.lastAlertStatus)
        org.junit.Assert.assertFalse(afterSpoof.lastAlertStatus.isConfirmedReceived)

        // Bob receives the encrypted direct packet, decrypts it, and generates a signed Ed25519 ACK
        val signedAckFromBob = bobRepo.handleIncomingBytes(
            rawBytes = wirePacket.encode(),
            fromTransportPeerId = aliceCrypto.identity.nodeIdHex,
            rssiDbm = -58,
        )
        org.junit.Assert.assertNotNull("Bob must emit a signed ACK packet", signedAckFromBob)

        // Alice receives Bob's signed ACK
        aliceRepo.handleIncomingBytes(
            rawBytes = signedAckFromBob!!.encode(),
            fromTransportPeerId = bobCrypto.identity.nodeIdHex,
            rssiDbm = -58,
        )
        val envAfterAck = aliceRepo.router.snapshot().first { it.msgIdHex == outboundEntity.msgId }
        org.junit.Assert.assertEquals(DeliveryState.DELIVERED, envAfterAck.deliveryState)

        val verifiedContact = TrustedCircleInviteCodec.reconcileReceiptStatuses(
            listOf(initialContact),
            listOf(outboundEntity.copy(state = envAfterAck.deliveryState.label)),
        ).first()
        org.junit.Assert.assertEquals(AlertReceiptStatus.VERIFIED_ACK_RECEIVED, verifiedContact.lastAlertStatus)
        assertTrue(verifiedContact.lastAlertStatus.isConfirmedReceived)
    }

    @Test
    fun `Friend QR ID encodes and decodes across standard RGB, Night-Red, and CameraX YUV luminance and registers verified peer`() = runBlocking {
        val friendCrypto = MeshCrypto.createEphemeral()
        val localRepo = MeshRepository(MeshCrypto.createEphemeral(), db = null)

        // 1. Friend generates their Mesh QR ID payload
        val friendQrPayload = friendCrypto.identity.qrSharePayload()

        // 2. Render to standard QR pixels and decode with AegisQrDecoder
        val (stdPixels, stdDim) = com.example.ui.components.AegisQrDecoder.renderQrToRgbPixels(
            payload = friendQrPayload,
            sizePx = 420,
            nightRed = false,
        )
        val decodedStd = com.example.ui.components.AegisQrDecoder.decodeRgbPixels(stdPixels, stdDim, stdDim).getOrThrow()
        org.junit.Assert.assertEquals(friendQrPayload, decodedStd)

        // 3. Render to Night-Red QR pixels and decode with AegisQrDecoder
        val (nightPixels, nightDim) = com.example.ui.components.AegisQrDecoder.renderQrToRgbPixels(
            payload = friendQrPayload,
            sizePx = 420,
            nightRed = true,
        )
        val decodedNight = com.example.ui.components.AegisQrDecoder.decodeRgbPixels(nightPixels, nightDim, nightDim).getOrThrow()
        org.junit.Assert.assertEquals(friendQrPayload, decodedNight)

        // 4. Simulate CameraX YUV_420_888 luminance plane and decode with AegisQrDecoder.decodeYuvLuminance
        val yPlane = ByteArray(stdPixels.size) { idx ->
            val rgb = stdPixels[idx]
            val r = (rgb shr 16) and 0xFF
            ((r * 77 + ((rgb shr 8 and 0xFF) * 150) + ((rgb and 0xFF) * 29)) shr 8).toByte()
        }
        val decodedYuv = com.example.ui.components.AegisQrDecoder.decodeYuvLuminance(yPlane, stdDim, stdDim)
        org.junit.Assert.assertEquals(friendQrPayload, decodedYuv)

        // 5. Parse scanned QR payload and register friend's Ed25519 + X25519 keys into MeshRepository
        val scannedFriend = TrustedCircleInviteCodec.parseInviteUri(
            rawInvite = decodedStd,
            overrideName = "Kiran Friend",
            overrideRole = "Team",
        ).getOrThrow()
        localRepo.registerTrustedContactKeys(scannedFriend)

        val registeredPeer = localRepo.livePeers.value.first { it.peerId == friendCrypto.identity.nodeIdHex }
        assertTrue(registeredPeer.verified)
        org.junit.Assert.assertEquals("Kiran Friend", registeredPeer.displayName)
        org.junit.Assert.assertEquals(friendCrypto.identity.xPubHex, localRepo.getCachedX25519PubHex(registeredPeer.peerId))
    }
}

