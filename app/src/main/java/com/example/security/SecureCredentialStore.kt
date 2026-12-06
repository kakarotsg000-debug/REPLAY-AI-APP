package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class CredentialSlot(val prefKey: String, val label: String) {
    EXTERNAL_AI_KEY("ext_ai_api_key", "Compatible AI Provider Key"),
    EXTERNAL_TTS_KEY("ext_tts_api_key", "External TTS Voice API Key"),
    EXTERNAL_SEARCH_KEY("ext_search_api_key", "External Web Search API Key")
}

data class ExternalProviderSettings(
    val aiBaseUrl: String = "https://api.openai.com/v1",
    val aiModel: String = "gpt-4o-mini",
    val ttsEndpointUrl: String = "https://api.openai.com/v1/audio/speech",
    val ttsModel: String = "tts-1",
    val ttsVoice: String = "onyx",
    val searchEndpointUrl: String = "https://api.tavily.com/search",
    val hasAiKey: Boolean = false,
    val hasTtsKey: Boolean = false,
    val hasSearchKey: Boolean = false
)

/**
 * Encrypts user-supplied third-party API keys using Android Keystore AES-256-GCM.
 * Keys are never written to plaintext logs, Firestore, or conversational memories.
 */
class SecureCredentialStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existingKey = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existingKey != null) return existingKey

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun saveSecret(slot: CredentialSlot, rawSecret: String): Boolean {
        val trimmed = rawSecret.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(trimmed.toByteArray(StandardCharsets.UTF_8))
            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
            val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
            prefs.edit().putString(slot.prefKey, encoded).apply()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to encrypt credential for ${slot.name}", e)
            false
        }
    }

    fun readSecret(slot: CredentialSlot): String? {
        val encoded = prefs.getString(slot.prefKey, null) ?: return null
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 2) return null
            val ivLength = combined[0].toInt() and 0xFF
            if (ivLength <= 0 || combined.size <= 1 + ivLength) return null
            val iv = combined.copyOfRange(1, 1 + ivLength)
            val ciphertext = combined.copyOfRange(1 + ivLength, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decrypt credential for ${slot.name}", e)
            null
        }
    }

    fun removeSecret(slot: CredentialSlot) {
        prefs.edit().remove(slot.prefKey).apply()
    }

    fun hasSecret(slot: CredentialSlot): Boolean {
        return !prefs.getString(slot.prefKey, null).isNullOrBlank()
    }

    fun saveEndpointConfig(
        aiBaseUrl: String,
        aiModel: String,
        ttsEndpointUrl: String,
        ttsModel: String,
        ttsVoice: String,
        searchEndpointUrl: String
    ) {
        prefs.edit()
            .putString(KEY_AI_BASE_URL, aiBaseUrl.trim().ifBlank { "https://api.openai.com/v1" })
            .putString(KEY_AI_MODEL, aiModel.trim().ifBlank { "gpt-4o-mini" })
            .putString(KEY_TTS_URL, ttsEndpointUrl.trim().ifBlank { "https://api.openai.com/v1/audio/speech" })
            .putString(KEY_TTS_MODEL, ttsModel.trim().ifBlank { "tts-1" })
            .putString(KEY_TTS_VOICE, ttsVoice.trim().ifBlank { "onyx" })
            .putString(KEY_SEARCH_URL, searchEndpointUrl.trim().ifBlank { "https://api.tavily.com/search" })
            .apply()
    }

    fun getProviderSettings(): ExternalProviderSettings {
        return ExternalProviderSettings(
            aiBaseUrl = prefs.getString(KEY_AI_BASE_URL, "https://api.openai.com/v1") ?: "https://api.openai.com/v1",
            aiModel = prefs.getString(KEY_AI_MODEL, "gpt-4o-mini") ?: "gpt-4o-mini",
            ttsEndpointUrl = prefs.getString(KEY_TTS_URL, "https://api.openai.com/v1/audio/speech") ?: "https://api.openai.com/v1/audio/speech",
            ttsModel = prefs.getString(KEY_TTS_MODEL, "tts-1") ?: "tts-1",
            ttsVoice = prefs.getString(KEY_TTS_VOICE, "onyx") ?: "onyx",
            searchEndpointUrl = prefs.getString(KEY_SEARCH_URL, "https://api.tavily.com/search") ?: "https://api.tavily.com/search",
            hasAiKey = hasSecret(CredentialSlot.EXTERNAL_AI_KEY),
            hasTtsKey = hasSecret(CredentialSlot.EXTERNAL_TTS_KEY),
            hasSearchKey = hasSecret(CredentialSlot.EXTERNAL_SEARCH_KEY)
        )
    }

    companion object {
        private const val TAG = "SecureCredentialStore"
        private const val PREFS_NAME = "replay_secure_vault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "replay_api_vault_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        private const val KEY_AI_BASE_URL = "cfg_ai_base_url"
        private const val KEY_AI_MODEL = "cfg_ai_model"
        private const val KEY_TTS_URL = "cfg_tts_url"
        private const val KEY_TTS_MODEL = "cfg_tts_model"
        private const val KEY_TTS_VOICE = "cfg_tts_voice"
        private const val KEY_SEARCH_URL = "cfg_search_url"
    }
}
