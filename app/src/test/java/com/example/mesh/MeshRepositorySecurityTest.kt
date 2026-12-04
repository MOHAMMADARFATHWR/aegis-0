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
}
