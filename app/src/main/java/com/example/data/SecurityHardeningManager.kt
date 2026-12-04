package com.example.data

import android.content.Context
import android.content.Intent
import com.example.data.db.AegisDatabase
import com.example.mesh.MeshCrypto
import com.example.mesh.MeshForegroundService
import com.example.mesh.MeshRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom

enum class PinUnlockOutcome {
    NORMAL,
    DURESS,
    INVALID,
}

/**
 * Security & Privacy Hardening Manager (§7.7):
 * - Salted SHA-256 PIN verification for optional App Lock & Duress/Decoy Vault mode.
 * - Complete Panic Wipe: stops foreground mesh radio, destroys SQLCipher DB + Keystore wrapping key,
 *   deletes MeshCrypto identity, clears SharedPreferences/caches, and optionally removes provisioned packs.
 */
object SecurityHardeningManager {

    fun hashPin(pin: String, saltHex: String? = null): String {
        val cleanPin = pin.trim()
        require(cleanPin.length in 4..16) { "PIN must be 4–16 characters" }
        val salt = saltHex ?: ByteArray(8).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        val digest = MessageDigest.getInstance("SHA-256").apply {
            update("AEGIS0_PIN_V1:$salt:$cleanPin".toByteArray(Charsets.UTF_8))
        }.digest()
        val hashHex = digest.joinToString("") { "%02x".format(it) }
        return "$salt:$hashHex"
    }

    fun verifyPinAgainstStored(pin: String, stored: String?): Boolean {
        if (stored.isNullOrBlank() || ':' !in stored) return false
        val salt = stored.substringBefore(':')
        val candidate = runCatching { hashPin(pin, salt) }.getOrNull() ?: return false
        return MessageDigest.isEqual(
            candidate.toByteArray(Charsets.UTF_8),
            stored.toByteArray(Charsets.UTF_8),
        )
    }

    fun configurePins(
        prefs: ShellPreferences,
        normalPin: String,
        duressPin: String?,
    ) {
        val cleanNormal = normalPin.trim()
        require(cleanNormal.length in 4..16) { "Normal PIN must be 4–16 characters" }
        val cleanDuress = duressPin?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanDuress != null) {
            require(cleanDuress.length in 4..16) { "Duress PIN must be 4–16 characters" }
            require(cleanDuress != cleanNormal) { "Duress PIN must differ from Normal PIN" }
        }
        prefs.setNormalPinHash(hashPin(cleanNormal))
        prefs.setDuressPinHash(cleanDuress?.let { hashPin(it) })
        prefs.setDuressVaultActive(false)
    }

    fun clearPins(prefs: ShellPreferences) {
        prefs.setNormalPinHash(null)
        prefs.setDuressPinHash(null)
        prefs.setDuressVaultActive(false)
    }

    fun evaluateUnlock(prefs: ShellPreferences, candidatePin: String): PinUnlockOutcome {
        val duressHash = prefs.getDuressPinHash()
        if (verifyPinAgainstStored(candidatePin, duressHash)) {
            prefs.setDuressVaultActive(true)
            return PinUnlockOutcome.DURESS
        }
        val normalHash = prefs.getNormalPinHash()
        if (verifyPinAgainstStored(candidatePin, normalHash)) {
            prefs.setDuressVaultActive(false)
            return PinUnlockOutcome.NORMAL
        }
        return PinUnlockOutcome.INVALID
    }

    suspend fun executePanicWipe(
        context: Context,
        prefs: ShellPreferences,
        provisioningRepo: ProvisioningRepository,
        wipeProvisionedModelsAndMaps: Boolean,
        beforeDeleteHook: suspend () -> Unit = {},
    ) = withContext(Dispatchers.IO) {
        runCatching { beforeDeleteHook() }
        runCatching { context.stopService(Intent(context, MeshForegroundService::class.java)) }
        runCatching { context.stopService(Intent(context, VaultIndexForegroundService::class.java)) }
        runCatching { context.stopService(Intent(context, GemmaDownloadService::class.java)) }

        runCatching { AegisDatabase.wipeAll(context) }
        runCatching { MeshCrypto.wipeIdentity(context) }
        MeshRepository.resetForWipe()
        ManualVaultRepository.resetForWipe()
        runCatching { prefs.clearAll() }

        runCatching { context.cacheDir?.deleteRecursively() }
        runCatching { context.noBackupFilesDir?.deleteRecursively() }

        // Always wipe manual/intel user-side copies if stored in internal filesDir
        runCatching { File(context.filesDir, "datastore").deleteRecursively() }

        if (wipeProvisionedModelsAndMaps) {
            val base = provisioningRepo.baseAssetDir()
            listOf("models", "maps", "intel", "manuals").forEach { sub ->
                runCatching { File(base, sub).deleteRecursively() }
            }
            runCatching { provisioningRepo.modelDirectory().deleteRecursively() }
        }
    }
}
