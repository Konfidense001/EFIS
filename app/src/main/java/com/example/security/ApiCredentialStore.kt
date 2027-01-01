package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.efisApiVault by preferencesDataStore(name = "efis_api_vault")

data class StoredApiConfig(
    val providerId: String,
    val apiKey: String,
    val enabled: Boolean,
    val customEndpoint: String = ""
)

/**
 * On-device API credential vault encrypted with Android Keystore AES-256-GCM.
 * Credentials are never logged, never stored in plaintext, and never synced to Firestore.
 */
class ApiCredentialStore(private val context: Context) {

    private val keyAlias = "efis_api_vault_master_key_v1"

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + ct.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ct, 0, combined, iv.size, ct.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Exception) {
            ""
        }
    }

    private fun decrypt(encoded: String): String {
        if (encoded.isEmpty()) return ""
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= 12) return ""
            val iv = combined.copyOfRange(0, 12)
            val ct = combined.copyOfRange(12, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun loadConfig(providerId: String, defaultEnabled: Boolean): StoredApiConfig {
        val prefs = context.efisApiVault.data.first()
        val encKey = prefs[stringPreferencesKey("key_$providerId")].orEmpty()
        val encUrl = prefs[stringPreferencesKey("url_$providerId")].orEmpty()
        val enabled = prefs[booleanPreferencesKey("enabled_$providerId")] ?: defaultEnabled
        return StoredApiConfig(
            providerId = providerId,
            apiKey = decrypt(encKey),
            enabled = enabled,
            customEndpoint = decrypt(encUrl)
        )
    }

    suspend fun saveCredential(providerId: String, apiKey: String, customEndpoint: String = "") {
        val encKey = encrypt(apiKey.trim())
        val encUrl = encrypt(customEndpoint.trim())
        context.efisApiVault.edit { prefs ->
            prefs[stringPreferencesKey("key_$providerId")] = encKey
            if (customEndpoint.isNotBlank()) {
                prefs[stringPreferencesKey("url_$providerId")] = encUrl
            }
        }
    }

    suspend fun clearCredential(providerId: String) {
        context.efisApiVault.edit { prefs ->
            prefs.remove(stringPreferencesKey("key_$providerId"))
            prefs.remove(stringPreferencesKey("url_$providerId"))
            prefs[booleanPreferencesKey("enabled_$providerId")] = false
        }
    }

    suspend fun setEnabled(providerId: String, enabled: Boolean) {
        context.efisApiVault.edit { prefs ->
            prefs[booleanPreferencesKey("enabled_$providerId")] = enabled
        }
    }
}
