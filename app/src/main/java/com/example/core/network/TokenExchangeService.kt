package com.example.core.network

import android.content.Context
import android.util.Log
import com.example.core.auth.OAuthConstants
import com.example.core.auth.PendingOAuthSession
import com.example.core.security.EncryptedTokenStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val TAG = "TokenExchangeService"

data class InMemoryTokenBundle(
    val accessToken: String,
    val expiresAtEpochMs: Long,
    val scope: String = "",
    val username: String? = null,
    val expiryLabel: String? = null
) {
    val isExpired: Boolean
        get() = System.currentTimeMillis() >= expiresAtEpochMs - 60_000L
}

/**
 * Encrypted-backed token holder. Short-lived OAuth access tokens are cached in memory and
 * persisted encrypted via Android Keystore (AES-256-GCM) so users stay connected across restarts.
 * Refresh tokens and client secrets are NEVER embedded in the APK or stored in plaintext.
 */
object InMemoryTokenStore {
    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var _youTubeToken: InMemoryTokenBundle? = null

    @Volatile
    private var _instagramToken: InMemoryTokenBundle? = null

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (_youTubeToken == null) {
            _youTubeToken = EncryptedTokenStore.loadYouTubeToken(ctx)
        }
        if (_instagramToken == null) {
            _instagramToken = EncryptedTokenStore.loadInstagramToken(ctx)
        }
    }

    var youTubeToken: InMemoryTokenBundle?
        get() = _youTubeToken
        set(value) {
            _youTubeToken = value
            appContext?.let { EncryptedTokenStore.saveYouTubeToken(it, value) }
        }

    var instagramToken: InMemoryTokenBundle?
        get() = _instagramToken
        set(value) {
            _instagramToken = value
            appContext?.let { EncryptedTokenStore.saveInstagramToken(it, value) }
        }

    fun clearAll() {
        _youTubeToken = null
        _instagramToken = null
        appContext?.let { EncryptedTokenStore.clearAll(it) }
    }
}

class TokenExchangeService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    /**
     * Exchanges an authorization code using RFC 7636 PKCE (public native Android client, no client secret).
     */
    suspend fun exchangeYouTubeCodeWithPkce(
        code: String,
        session: PendingOAuthSession
    ): Result<InMemoryTokenBundle> = withContext(Dispatchers.IO) {
        try {
            val form = FormBody.Builder()
                .add("client_id", session.clientId)
                .add("code", code)
                .add("code_verifier", session.codeVerifier)
                .add("grant_type", "authorization_code")
                .add("redirect_uri", session.redirectUri)
                .build()
            val request = Request.Builder()
                .url(OAuthConstants.GOOGLE_TOKEN_ENDPOINT)
                .post(form)
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errDesc = try {
                        JSONObject(body).optString("error_description")
                            .ifBlank { JSONObject(body).optString("error") }
                    } catch (_: Exception) { "" }
                    return@withContext Result.failure(
                        IOException(
                            "Google OAuth token exchange failed (${response.code}): ${
                                errDesc.ifBlank { "check Android/Web OAuth client configuration." }
                            }"
                        )
                    )
                }
                val json = JSONObject(body)
                val accessToken = json.optString("access_token")
                if (accessToken.isBlank()) {
                    return@withContext Result.failure(
                        IOException("OAuth response did not include an access token.")
                    )
                }
                val expiresIn = json.optLong("expires_in", 3600L)
                val bundle = InMemoryTokenBundle(
                    accessToken = accessToken,
                    expiresAtEpochMs = System.currentTimeMillis() + expiresIn * 1000L,
                    scope = json.optString("scope")
                )
                InMemoryTokenStore.youTubeToken = bundle
                Result.success(bundle)
            }
        } catch (e: Exception) {
            Log.e(TAG, "YouTube PKCE token exchange failed", e)
            Result.failure(e)
        }
    }

    /**
     * Exchanges Meta/Instagram authorization code ONLY via a user-configured HTTPS backend endpoint
     * so Meta App Secrets never enter the Android APK.
     */
    suspend fun exchangeInstagramCodeViaBackend(
        backendBaseUrl: String,
        code: String,
        redirectUri: String,
        state: String
    ): Result<InMemoryTokenBundle> = withContext(Dispatchers.IO) {
        val cleanBase = backendBaseUrl.trim().trimEnd('/')
        if (!cleanBase.startsWith("https://")) {
            return@withContext Result.failure(
                IllegalStateException(
                    "Instagram token exchange requires a secure HTTPS backend URL (Settings → API Integrations) so your Meta App Secret is never stored in the APK."
                )
            )
        }
        try {
            val cleanCode = code.trim().removeSuffix("#_")
            val payload = JSONObject().apply {
                put("code", cleanCode)
                put("redirectUri", redirectUri)
                put("state", state)
            }
            val request = Request.Builder()
                .url("$cleanBase/api/oauth/instagram/exchange")
                .post(payload.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val serverMsg = try {
                        JSONObject(body).optString("message")
                            .ifBlank { JSONObject(body).optString("error") }
                    } catch (_: Exception) { "" }
                    return@withContext Result.failure(
                        IOException(
                            "Backend Instagram token exchange returned HTTP ${response.code}" +
                                if (serverMsg.isNotBlank()) ": $serverMsg" else "."
                        )
                    )
                }
                val json = JSONObject(body)
                val token = json.optString("access_token")
                if (token.isBlank()) {
                    return@withContext Result.failure(
                        IOException("Backend response did not include an Instagram access token.")
                    )
                }
                val expiresIn = json.optLong("expires_in", 3600L)
                val bundle = InMemoryTokenBundle(
                    accessToken = token,
                    expiresAtEpochMs = System.currentTimeMillis() + expiresIn * 1000L,
                    username = json.optString("username").ifBlank { null },
                    expiryLabel = json.optString("expires_at_label").ifBlank { null }
                )
                InMemoryTokenStore.instagramToken = bundle
                Result.success(bundle)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Instagram backend token exchange failed", e)
            Result.failure(e)
        }
    }

    /**
     * Refreshes a long-lived Instagram Graph API token through the user's HTTPS backend.
     */
    suspend fun refreshInstagramTokenViaBackend(
        backendBaseUrl: String,
        currentAccessToken: String,
        existingUsername: String? = null
    ): Result<InMemoryTokenBundle> = withContext(Dispatchers.IO) {
        val cleanBase = backendBaseUrl.trim().trimEnd('/')
        if (!cleanBase.startsWith("https://")) {
            return@withContext Result.failure(
                IllegalStateException("HTTPS backend URL is required to refresh Instagram tokens.")
            )
        }
        try {
            val request = Request.Builder()
                .url("$cleanBase/api/oauth/instagram/refresh")
                .addHeader("Authorization", "Bearer $currentAccessToken")
                .post("{}".toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("Instagram token refresh failed (HTTP ${response.code}). Please reconnect Instagram.")
                    )
                }
                val json = JSONObject(body)
                val token = json.optString("access_token")
                if (token.isBlank()) {
                    return@withContext Result.failure(
                        IOException("Backend refresh response did not include an access token.")
                    )
                }
                val expiresIn = json.optLong("expires_in", 5_184_000L)
                val bundle = InMemoryTokenBundle(
                    accessToken = token,
                    expiresAtEpochMs = System.currentTimeMillis() + expiresIn * 1000L,
                    username = existingUsername,
                    expiryLabel = json.optString("expires_at_label").ifBlank { null }
                )
                InMemoryTokenStore.instagramToken = bundle
                Result.success(bundle)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Instagram backend token refresh failed", e)
            Result.failure(e)
        }
    }

    /**
     * Best-effort backend revoke signal when disconnecting Instagram.
     */
    suspend fun revokeInstagramTokenViaBackend(
        backendBaseUrl: String,
        currentAccessToken: String?
    ) = withContext(Dispatchers.IO) {
        val cleanBase = backendBaseUrl.trim().trimEnd('/')
        if (!cleanBase.startsWith("https://") || currentAccessToken.isNullOrBlank()) return@withContext
        try {
            val request = Request.Builder()
                .url("$cleanBase/api/oauth/instagram/revoke")
                .addHeader("Authorization", "Bearer $currentAccessToken")
                .post("{}".toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Instagram backend revoke returned HTTP ${response.code}")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Instagram backend revoke warning: ${e.message}")
        }
    }
}
