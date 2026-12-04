package com.example.mesh

import android.content.Context
import com.google.crypto.tink.subtle.ChaCha20Poly1305
import com.google.crypto.tink.subtle.Ed25519Sign
import com.google.crypto.tink.subtle.Ed25519Verify
import com.google.crypto.tink.subtle.Hkdf
import com.google.crypto.tink.subtle.X25519
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * AEGIS-0 Mesh Cryptography & Threat Model (§9.4):
 * - Protected:
 *   1. Authenticity & integrity of all mesh frames (Ed25519 64-byte signature over header+payload).
 *   2. Confidentiality & authentication of Direct messages (X25519 ECDH + HKDF-SHA256 + ChaCha20-Poly1305).
 *   3. Confidentiality of Group channel messages (shared-passphrase HKDF-SHA256 + ChaCha20-Poly1305).
 *   4. MitM resistance via QR / 6-digit Short Authentication String (SAS) out-of-band peer verification.
 * - NOT Protected (honest radio reality):
 *   1. Existence of RF transmissions (adversaries can DF / observe BLE/Wi-Fi Direct activity unless RF-Silent is ON).
 *   2. Traffic metadata (packet sizes, TTL decrements, timing, and public-channel/SOS plaintext).
 */
data class NodeIdentity(
    val nodeId: ByteArray,           // 8 bytes = SHA256(edPub)[0..7]
    val ed25519PrivateKey: ByteArray, // 32 bytes
    val ed25519PublicKey: ByteArray,  // 32 bytes
    val x25519PrivateKey: ByteArray,  // 32 bytes
    val x25519PublicKey: ByteArray,   // 32 bytes
) {
    val nodeIdHex: String get() = nodeId.toHexString()
    val edPubHex: String get() = ed25519PublicKey.toHexString()
    val xPubHex: String get() = x25519PublicKey.toHexString()

    fun shortCallsign(): String = "AEGIS-${nodeIdHex.takeLast(4).uppercase(Locale.US)}"

    fun qrSharePayload(): String =
        "aegis0://peer?id=$nodeIdHex&ed=$edPubHex&x=$xPubHex"
}

class MeshCrypto private constructor(
    val identity: NodeIdentity,
) {
    private val signer = Ed25519Sign(identity.ed25519PrivateKey)

    fun signBytes(data: ByteArray): ByteArray = signer.sign(data)

    fun signPacket(packet: MeshPacket): MeshPacket =
        packet.copy(signature = signer.sign(packet.signingBytes()))

    fun verifyPacket(packet: MeshPacket, senderEd25519Pub: ByteArray): Boolean {
        if (senderEd25519Pub.size != 32) return false
        return runCatching {
            Ed25519Verify(senderEd25519Pub).verify(packet.signature, packet.signingBytes())
            true
        }.getOrDefault(false)
    }

    fun deriveGroupKey(passphrase: String): ByteArray {
        val salt = "AEGIS0_GROUP_SALT_V1".toByteArray(Charsets.UTF_8)
        val info = "aegis0-group-chacha20poly1305".toByteArray(Charsets.UTF_8)
        return Hkdf.computeHkdf(
            "HMACSHA256",
            passphrase.toByteArray(Charsets.UTF_8),
            salt,
            info,
            32,
        )
    }

    fun derivePairwiseSessionKey(peerX25519Pub: ByteArray): ByteArray {
        require(peerX25519Pub.size == 32) { "X25519 public key must be 32 bytes" }
        val sharedSecret = X25519.computeSharedSecret(identity.x25519PrivateKey, peerX25519Pub)
        // Sort public keys lexicographically so both peers derive the identical HKDF info tag
        val first = if (identity.x25519PublicKey.toHexString() <= peerX25519Pub.toHexString()) {
            identity.x25519PublicKey
        } else {
            peerX25519Pub
        }
        val second = if (first.contentEquals(identity.x25519PublicKey)) {
            peerX25519Pub
        } else {
            identity.x25519PublicKey
        }
        val info = "aegis0-noise-x25519".toByteArray(Charsets.UTF_8) + first + second
        return Hkdf.computeHkdf(
            "HMACSHA256",
            sharedSecret,
            "AEGIS0_NOISE_V1".toByteArray(Charsets.UTF_8),
            info,
            32,
        )
    }

    fun encryptChaCha20Poly1305(
        key32: ByteArray,
        plaintext: ByteArray,
        associatedData: ByteArray = ByteArray(0),
    ): ByteArray {
        return ChaCha20Poly1305(key32).encrypt(plaintext, associatedData)
    }

    fun decryptChaCha20Poly1305(
        key32: ByteArray,
        ciphertext: ByteArray,
        associatedData: ByteArray = ByteArray(0),
    ): Result<ByteArray> = runCatching {
        ChaCha20Poly1305(key32).decrypt(ciphertext, associatedData)
    }

    /**
     * Symmetric 6-digit Short Authentication String (SAS) for out-of-band peer verification.
     */
    fun shortAuthStringForPeer(peerEd25519Pub: ByteArray): String {
        val sorted = listOf(identity.ed25519PublicKey, peerEd25519Pub).sortedBy { it.toHexString() }
        val digest = MessageDigest.getInstance("SHA-256").apply {
            update(sorted[0])
            update(sorted[1])
        }.digest()
        val num = ((digest[0].toInt() and 0xFF) shl 16) or
            ((digest[1].toInt() and 0xFF) shl 8) or
            (digest[2].toInt() and 0xFF)
        return String.format(Locale.US, "%06d", num % 1_000_000)
    }

    companion object {
        private const val IDENTITY_FILE = "aegis_mesh_identity_v1.bin"

        fun createEphemeral(): MeshCrypto {
            val edPair = Ed25519Sign.KeyPair.newKeyPair()
            val xPriv = X25519.generatePrivateKey()
            val xPub = X25519.publicFromPrivate(xPriv)
            val nodeId = deriveNodeId(edPair.publicKey)
            return MeshCrypto(
                NodeIdentity(
                    nodeId = nodeId,
                    ed25519PrivateKey = edPair.privateKey,
                    ed25519PublicKey = edPair.publicKey,
                    x25519PrivateKey = xPriv,
                    x25519PublicKey = xPub,
                ),
            )
        }

        fun loadOrCreate(context: Context): MeshCrypto {
            val file = File(context.filesDir, IDENTITY_FILE)
            val wrappingKey = com.example.data.db.KeystorePassphraseManager(context).getOrCreatePassphrase()

            if (file.exists()) {
                try {
                    val stored = file.readBytes()
                    val plain = if (stored.size == IDENTITY_PLAINTEXT_SIZE + IDENTITY_TAG_SIZE) {
                        ChaCha20Poly1305(wrappingKey).decrypt(stored, IDENTITY_FILE.toByteArray())
                    } else {
                        throw IllegalStateException("Legacy plaintext mesh identity is blocked. Existing identity was preserved; use recovery or an intentional panic wipe to rotate it.")
                    }
                    require(plain.size == IDENTITY_PLAINTEXT_SIZE) { "Invalid decrypted identity length" }
                    val edPriv = plain.copyOfRange(0, 32)
                    val edPub = plain.copyOfRange(32, 64)
                    val xPriv = plain.copyOfRange(64, 96)
                    val xPub = plain.copyOfRange(96, 128)
                    return MeshCrypto(
                        NodeIdentity(
                            nodeId = deriveNodeId(edPub),
                            ed25519PrivateKey = edPriv,
                            ed25519PublicKey = edPub,
                            x25519PrivateKey = xPriv,
                            x25519PublicKey = xPub,
                        ),
                    )
                } catch (error: Throwable) {
                    throw IllegalStateException("Could not unlock the existing AEGIS mesh identity. It was preserved and no replacement identity was created.", error)
                }
            }
            val created = createEphemeral()
            val tempFile = File(file.parentFile, "$IDENTITY_FILE.part")
            try {
                val out = ByteArray(IDENTITY_PLAINTEXT_SIZE)
                created.identity.ed25519PrivateKey.copyInto(out, 0)
                created.identity.ed25519PublicKey.copyInto(out, 32)
                created.identity.x25519PrivateKey.copyInto(out, 64)
                created.identity.x25519PublicKey.copyInto(out, 96)
                val encrypted = ChaCha20Poly1305(wrappingKey).encrypt(out, IDENTITY_FILE.toByteArray())
                tempFile.outputStream().use { stream ->
                    stream.write(encrypted)
                    stream.flush()
                    stream.fd.sync()
                }
                check(tempFile.renameTo(file)) { "Could not atomically persist encrypted mesh identity" }
                out.fill(0)
            } catch (error: Throwable) {
                tempFile.delete()
                throw IllegalStateException("Could not safely persist the encrypted mesh identity. Mesh cryptography is unavailable.", error)
            }
            return created
        }

        fun wipeIdentity(context: Context): Boolean {
            val file = File(context.filesDir, IDENTITY_FILE)
            if (file.exists() && !file.delete()) return false
            return !file.exists()
        }

        fun deriveNodeId(ed25519PublicKey: ByteArray): ByteArray {
            val sha = MessageDigest.getInstance("SHA-256").digest(ed25519PublicKey)
            return sha.copyOfRange(0, MeshPacket.NODE_ID_SIZE)
        }

        private const val IDENTITY_PLAINTEXT_SIZE = 128
        private const val IDENTITY_TAG_SIZE = 16
    }
}
