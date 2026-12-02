package com.example.data.db

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Generates a 32-byte random SQLCipher passphrase and wraps it with an
 * Android Keystore AES-256-GCM key so the key never rests in plaintext (§7.3).
 */
class KeystorePassphraseManager(private val context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("aegis_keystore_blob", Context.MODE_PRIVATE)

    @Synchronized
    fun getOrCreatePassphrase(): ByteArray {
        val existingCipher = prefs.getString(KEY_WRAPPED_CIPHERTEXT, null)
        val existingIv = prefs.getString(KEY_WRAPPED_IV, null)
        if (existingCipher != null && existingIv != null) {
            val decrypted = runCatching {
                unwrap(
                    Base64.decode(existingCipher, Base64.NO_WRAP),
                    Base64.decode(existingIv, Base64.NO_WRAP),
                )
            }.getOrNull()
            if (decrypted != null && decrypted.size == 32) {
                return decrypted
            }
        }

        val rawPassphrase = ByteArray(32).apply { SecureRandom().nextBytes(this) }
        val (wrapped, iv) = wrap(rawPassphrase)
        prefs.edit()
            .putString(KEY_WRAPPED_CIPHERTEXT, Base64.encodeToString(wrapped, Base64.NO_WRAP))
            .putString(KEY_WRAPPED_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
            .commit()
        return rawPassphrase
    }

    @Synchronized
    fun wipeWrappedPassphrase() {
        prefs.edit().clear().commit()
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(KEYSTORE_ALIAS)) {
                ks.deleteEntry(KEYSTORE_ALIAS)
            }
        }
    }

    private fun getOrCreateKeystoreKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun wrap(plaintext: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKeystoreKey())
        return cipher.doFinal(plaintext) to cipher.iv
    }

    private fun unwrap(ciphertext: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKeystoreKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEYSTORE_ALIAS = "aegis0_sqlcipher_master_key"
        const val KEY_WRAPPED_CIPHERTEXT = "wrapped_cipher"
        const val KEY_WRAPPED_IV = "wrapped_iv"
    }
}
