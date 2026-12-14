package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Android Keystore-backed AES-256-GCM credential storage for user-entered API keys
 * (such as an optional Cloud AI provider key or Places provider key).
 *
 * Keys are never hardcoded, never logged, and never written in plaintext.
 */
interface CredentialStore {
    fun saveSecret(alias: String, plaintext: String): Boolean
    fun getSecret(alias: String): String?
    fun deleteSecret(alias: String)
    fun hasSecret(alias: String): Boolean
    fun clearAll()
}

class SecureCredentialStore(context: Context) : CredentialStore {
    private val appContext = context.applicationContext
    private val prefs by lazy {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    override fun saveSecret(alias: String, plaintext: String): Boolean {
        val clean = plaintext.trim()
        if (clean.isEmpty()) {
            deleteSecret(alias)
            return true
        }
        return try {
            val secretKey = getOrCreateMasterKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(clean.toByteArray(StandardCharsets.UTF_8))

            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)

            val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
            prefs.edit().putString(keyFor(alias), encoded).apply()
            true
        } catch (_: Throwable) {
            false
        }
    }

    override fun getSecret(alias: String): String? {
        val encoded = prefs.getString(keyFor(alias), null) ?: return null
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 2) return null
            val ivLen = combined[0].toInt() and 0xFF
            if (combined.size <= 1 + ivLen) return null
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)

            val secretKey = getOrCreateMasterKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }

    override fun deleteSecret(alias: String) {
        prefs.edit().remove(keyFor(alias)).apply()
    }

    override fun hasSecret(alias: String): Boolean {
        return !prefs.getString(keyFor(alias), null).isNullOrEmpty()
    }

    override fun clearAll() {
        prefs.edit().clear().apply()
    }

    private fun keyFor(alias: String): String = "enc_$alias"

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS = "saarthi_master_aes_gcm_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val PREFS_NAME = "saarthi_keystore_vault"

        const val ALIAS_CLOUD_API_KEY = "cloud_ai_api_key"
        const val ALIAS_PLACES_API_KEY = "places_provider_api_key"
    }
}
