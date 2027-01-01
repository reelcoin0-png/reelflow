package com.example.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import com.example.core.network.InMemoryTokenBundle
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val TAG = "EncryptedTokenStore"
private const val ANDROID_KEYSTORE = "AndroidKeyStore"
private const val KEY_ALIAS = "reelsflow_oauth_token_key_v1"
private const val PREFS_NAME = "reelsflow_secure_tokens"
private const val KEY_YOUTUBE_BLOB = "yt_token_blob"
private const val KEY_INSTAGRAM_BLOB = "ig_token_blob"
private const val GCM_TAG_BITS = 128

/**
 * Hardware-backed Android Keystore (AES-256-GCM) vault for short-lived OAuth access tokens.
 * Client secrets and plaintext refresh tokens are NEVER stored here or in the APK.
 */
object EncryptedTokenStore {

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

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

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + cipherBytes.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        require(ivLen in 12..16 && combined.size > 1 + ivLen) { "Corrupt encrypted token blob" }
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }

    fun saveYouTubeToken(context: Context, bundle: InMemoryTokenBundle?) {
        save(context, KEY_YOUTUBE_BLOB, bundle)
    }

    fun loadYouTubeToken(context: Context): InMemoryTokenBundle? = load(context, KEY_YOUTUBE_BLOB)

    fun saveInstagramToken(context: Context, bundle: InMemoryTokenBundle?) {
        save(context, KEY_INSTAGRAM_BLOB, bundle)
    }

    fun loadInstagramToken(context: Context): InMemoryTokenBundle? = load(context, KEY_INSTAGRAM_BLOB)

    fun clearAll(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    private fun save(context: Context, key: String, bundle: InMemoryTokenBundle?) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (bundle == null) {
            prefs.edit().remove(key).apply()
            return
        }
        try {
            val json = JSONObject().apply {
                put("accessToken", bundle.accessToken)
                put("expiresAtEpochMs", bundle.expiresAtEpochMs)
                put("scope", bundle.scope)
                bundle.username?.let { put("username", it) }
                bundle.expiryLabel?.let { put("expiryLabel", it) }
            }.toString()
            prefs.edit().putString(key, encrypt(json)).apply()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to encrypt token for $key", e)
        }
    }

    private fun load(context: Context, key: String): InMemoryTokenBundle? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val blob = prefs.getString(key, null) ?: return null
        return try {
            val json = JSONObject(decrypt(blob))
            val token = json.optString("accessToken")
            if (token.isBlank()) return null
            InMemoryTokenBundle(
                accessToken = token,
                expiresAtEpochMs = json.optLong("expiresAtEpochMs", 0L),
                scope = json.optString("scope"),
                username = json.optString("username").ifBlank { null },
                expiryLabel = json.optString("expiryLabel").ifBlank { null }
            )
        } catch (e: Exception) {
            Log.w(TAG, "Clearing unreadable encrypted token for $key", e)
            prefs.edit().remove(key).apply()
            null
        }
    }
}
