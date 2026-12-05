package com.nine.tools.core.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class SecureApiKeyStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("nine_tools_ai_vault", Context.MODE_PRIVATE)

    private val _hasKeyFlow = MutableStateFlow(false)
    val hasKeyFlow: StateFlow<Boolean> = _hasKeyFlow.asStateFlow()

    init {
        _hasKeyFlow.value = loadKey() != null
    }

    fun saveApiKey(rawKey: String) {
        val cleaned = sanitizeKey(rawKey)
        if (cleaned.isEmpty()) {
            deleteApiKey()
            return
        }

        val keystoreSaved = runCatching {
            encryptAndSaveWithKeystore(cleaned, resetOnFailure = true)
        }.isSuccess

        if (!keystoreSaved) {
            encryptAndSaveWithAppFallback(cleaned)
        }
        _hasKeyFlow.value = true
    }

    fun loadKey(): String? {
        val mode = prefs.getString(KEY_MODE, MODE_KEYSTORE)
        val encB64 = prefs.getString(KEY_CIPHERTEXT, null) ?: return null
        val ivB64 = prefs.getString(KEY_IV, null) ?: return null

        val primary = if (mode == MODE_FALLBACK) {
            decryptWithAppFallback(encB64, ivB64)
        } else {
            decryptWithKeystore(encB64, ivB64)
        }
        if (primary != null) return primary

        // Attempt secondary path in case mode flag migrated
        return if (mode == MODE_FALLBACK) {
            decryptWithKeystore(encB64, ivB64)
        } else {
            decryptWithAppFallback(encB64, ivB64)
        }
    }

    fun deleteApiKey() {
        prefs.edit()
            .remove(KEY_CIPHERTEXT)
            .remove(KEY_IV)
            .remove(KEY_MODE)
            .commit()
        _hasKeyFlow.value = false
    }

    fun getMaskedPreview(): String {
        val k = loadKey() ?: return ""
        return if (k.length <= 8) "••••••••" else "${k.take(4)}••••••••${k.takeLast(4)}"
    }

    private fun encryptAndSaveWithKeystore(cleaned: String, resetOnFailure: Boolean) {
        try {
            val secretKey = getOrCreateKeystoreSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(cleaned.toByteArray(Charsets.UTF_8))
            saveEncryptedPrefs(encrypted, iv, MODE_KEYSTORE)
        } catch (t: Throwable) {
            if (resetOnFailure) {
                runCatching {
                    val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                    if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS)
                }
                val secretKey = getOrCreateKeystoreSecretKey()
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, secretKey)
                val iv = cipher.iv
                val encrypted = cipher.doFinal(cleaned.toByteArray(Charsets.UTF_8))
                saveEncryptedPrefs(encrypted, iv, MODE_KEYSTORE)
            } else {
                throw t
            }
        }
    }

    private fun decryptWithKeystore(encB64: String, ivB64: String): String? = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val secretKey = ks.getKey(KEY_ALIAS, null) as? SecretKey ?: return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val spec = GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP))
        cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
        val plain = cipher.doFinal(Base64.decode(encB64, Base64.NO_WRAP))
        sanitizeKey(String(plain, Charsets.UTF_8)).takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun encryptAndSaveWithAppFallback(cleaned: String) {
        val secretKey = getOrCreateFallbackKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(cleaned.toByteArray(Charsets.UTF_8))
        saveEncryptedPrefs(encrypted, iv, MODE_FALLBACK)
    }

    private fun decryptWithAppFallback(encB64: String, ivB64: String): String? = runCatching {
        val keyFile = File(context.noBackupFilesDir, FALLBACK_KEY_FILE)
        if (!keyFile.exists()) return null
        val keyBytes = keyFile.readBytes()
        if (keyBytes.size != 32) return null
        val secretKey = SecretKeySpec(keyBytes, KeyProperties.KEY_ALGORITHM_AES)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val spec = GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP))
        cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
        val plain = cipher.doFinal(Base64.decode(encB64, Base64.NO_WRAP))
        sanitizeKey(String(plain, Charsets.UTF_8)).takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun saveEncryptedPrefs(encrypted: ByteArray, iv: ByteArray, mode: String) {
        prefs.edit()
            .putString(KEY_CIPHERTEXT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(KEY_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
            .putString(KEY_MODE, mode)
            .commit()
    }

    private fun getOrCreateKeystoreSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun getOrCreateFallbackKey(): SecretKey {
        val dir = context.noBackupFilesDir.apply { mkdirs() }
        val keyFile = File(dir, FALLBACK_KEY_FILE)
        val raw = if (keyFile.exists() && keyFile.length() == 32L) {
            keyFile.readBytes()
        } else {
            ByteArray(32).also {
                SecureRandom().nextBytes(it)
                keyFile.writeBytes(it)
            }
        }
        return SecretKeySpec(raw, KeyProperties.KEY_ALGORITHM_AES)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "nine_tools_gemini_key_aes"
        private const val FALLBACK_KEY_FILE = "nine_vault_k.bin"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_CIPHERTEXT = "enc_api_key"
        private const val KEY_IV = "enc_api_iv"
        private const val KEY_MODE = "enc_mode"
        private const val MODE_KEYSTORE = "keystore"
        private const val MODE_FALLBACK = "app_fallback"

        /**
         * Strips whitespace and invisible Unicode formatting/direction marks
         * (e.g. LRM/RLM/ZWNJ/BOM) pasted from mobile clipboards so HTTP headers
         * never throw IllegalArgumentException on invalid header characters.
         */
        fun sanitizeKey(raw: String): String =
            raw.filter { ch ->
                ch.code in 0x21..0x7E
            }
    }
}
