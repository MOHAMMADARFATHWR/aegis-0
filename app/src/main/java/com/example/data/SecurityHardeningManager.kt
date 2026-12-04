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
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class PinUnlockOutcome {
    NORMAL,
    DURESS,
    INVALID,
    LOCKED_OUT,
}

data class PanicWipeReport(val failures: List<String>) {
    val complete: Boolean get() = failures.isEmpty()
}

/**
 * Security & Privacy Hardening Manager (§7.7):
 * - PBKDF2-HMAC-SHA256 PIN verification with persistent, escalating lockout.
 * - Complete Panic Wipe: stops foreground mesh radio, destroys SQLCipher DB + Keystore wrapping key,
 *   deletes MeshCrypto identity, clears SharedPreferences/caches, and optionally removes provisioned packs.
 */
object SecurityHardeningManager {

    fun hashPin(pin: String, saltHex: String? = null): String {
        val cleanPin = pin.trim()
        require(cleanPin.length in 4..16) { "PIN must be 4–16 characters" }
        val salt = saltHex?.hexToBytes() ?: ByteArray(16).also { SecureRandom().nextBytes(it) }
        require(salt.size >= 16) { "PIN salt must contain at least 128 bits" }
        val derived = derivePinKey(cleanPin, salt)
        return "pbkdf2-sha256\$$PBKDF2_ITERATIONS\$${salt.toHex()}\$${derived.toHex()}"
    }

    fun verifyPinAgainstStored(pin: String, stored: String?): Boolean {
        if (stored.isNullOrBlank()) return false
        return runCatching {
            val fields = stored.split('$')
            if (fields.size == 4 && fields[0] == "pbkdf2-sha256") {
                val iterations = fields[1].toInt().also { require(it in MIN_ITERATIONS..MAX_ITERATIONS) }
                val salt = fields[2].hexToBytes()
                val expected = fields[3].hexToBytes()
                MessageDigest.isEqual(expected, derivePinKey(pin.trim(), salt, iterations))
            } else if (':' in stored) {
                // Existing PINs stay usable and are upgraded after a successful unlock.
                val salt = stored.substringBefore(':')
                val candidate = legacyHash(pin, salt)
                MessageDigest.isEqual(candidate.toByteArray(Charsets.UTF_8), stored.toByteArray(Charsets.UTF_8))
            } else false
        }.getOrDefault(false)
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
        resetPinThrottle(prefs)
    }

    fun clearPins(prefs: ShellPreferences) {
        prefs.setNormalPinHash(null)
        prefs.setDuressPinHash(null)
        prefs.setDuressVaultActive(false)
        resetPinThrottle(prefs)
    }

    fun evaluateUnlock(prefs: ShellPreferences, candidatePin: String): PinUnlockOutcome {
        if (System.currentTimeMillis() < prefs.getPinLockoutUntilMs()) return PinUnlockOutcome.LOCKED_OUT
        val duressHash = prefs.getDuressPinHash()
        if (verifyPinAgainstStored(candidatePin, duressHash)) {
            prefs.setDuressVaultActive(true)
            resetPinThrottle(prefs)
            if (!duressHash.orEmpty().startsWith("pbkdf2-sha256\$")) prefs.setDuressPinHash(hashPin(candidatePin))
            return PinUnlockOutcome.DURESS
        }
        val normalHash = prefs.getNormalPinHash()
        if (verifyPinAgainstStored(candidatePin, normalHash)) {
            prefs.setDuressVaultActive(false)
            resetPinThrottle(prefs)
            if (!normalHash.orEmpty().startsWith("pbkdf2-sha256\$")) prefs.setNormalPinHash(hashPin(candidatePin))
            return PinUnlockOutcome.NORMAL
        }
        val failed = (prefs.getPinFailedAttempts() + 1).coerceAtMost(MAX_FAILED_ATTEMPTS)
        prefs.setPinFailedAttempts(failed)
        val delayMs = (BASE_LOCKOUT_MS * (1L shl (failed - 1).coerceAtMost(8))).coerceAtMost(MAX_LOCKOUT_MS)
        prefs.setPinLockoutUntilMs(System.currentTimeMillis() + delayMs)
        return PinUnlockOutcome.INVALID
    }

    private fun resetPinThrottle(prefs: ShellPreferences) {
        prefs.setPinFailedAttempts(0)
        prefs.setPinLockoutUntilMs(0L)
    }

    private fun derivePinKey(pin: String, salt: ByteArray, iterations: Int = PBKDF2_ITERATIONS): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, HASH_BITS)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }

    private fun legacyHash(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256").apply {
            update("AEGIS0_PIN_V1:$salt:${pin.trim()}".toByteArray(Charsets.UTF_8))
        }.digest()
        return "$salt:${digest.toHex()}"
    }

    private fun String.hexToBytes(): ByteArray {
        require(length % 2 == 0 && all { it.digitToIntOrNull(16) != null })
        return chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private const val PBKDF2_ITERATIONS = 180_000
    private const val MIN_ITERATIONS = 100_000
    private const val MAX_ITERATIONS = 1_000_000
    private const val HASH_BITS = 256
    private const val BASE_LOCKOUT_MS = 2_000L
    private const val MAX_LOCKOUT_MS = 5 * 60_000L
    private const val MAX_FAILED_ATTEMPTS = 9

    suspend fun executePanicWipe(
        context: Context,
        prefs: ShellPreferences,
        provisioningRepo: ProvisioningRepository,
        wipeProvisionedModelsAndMaps: Boolean,
        beforeDeleteHook: suspend () -> Unit = {},
    ): PanicWipeReport = withContext(Dispatchers.IO) {
        val failures = mutableListOf<String>()
        suspend fun attempt(label: String, operation: suspend () -> Unit) {
            runCatching { operation() }.onFailure { failures += "$label: ${it.message ?: it.javaClass.simpleName}" }
        }
        suspend fun delete(label: String, file: File) {
            attempt(label) {
                if (file.exists()) check(file.deleteRecursively() && !file.exists()) { "could not delete ${file.absolutePath}" }
            }
        }

        attempt("Stop mesh radio") { context.stopService(Intent(context, MeshForegroundService::class.java)) }
        attempt("Stop manual indexing") { context.stopService(Intent(context, VaultIndexForegroundService::class.java)) }
        attempt("Stop model download") { context.stopService(Intent(context, GemmaDownloadService::class.java)) }
        attempt("Close agent") { beforeDeleteHook() }

        attempt("Encrypted database and key") { AegisDatabase.wipeAll(context) }
        attempt("Mesh identity") { check(MeshCrypto.wipeIdentity(context)) { "identity file could not be removed" } }
        MeshRepository.resetForWipe()
        ManualVaultRepository.resetForWipe()
        attempt("Preferences") { prefs.clearAll() }

        delete("Cache", context.cacheDir)
        delete("No-backup files", context.noBackupFilesDir)

        // Always wipe manual/intel user-side copies if stored in internal filesDir
        delete("Datastore", File(context.filesDir, "datastore"))

        if (wipeProvisionedModelsAndMaps) {
            val base = provisioningRepo.baseAssetDir()
            listOf("models", "maps", "intel", "manuals").forEach { sub ->
                delete("Provisioned $sub", File(base, sub))
            }
            val internalModels = File(context.filesDir, "models")
            if (internalModels.absoluteFile != File(base, "models").absoluteFile) delete("Internal models", internalModels)
        }
        PanicWipeReport(failures.toList())
    }
}
