package com.example.core.auth

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.util.Log
import com.example.core.network.InMemoryTokenBundle
import com.example.core.network.InMemoryTokenStore
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

private const val TAG = "YouTubeAuthManager"

sealed interface YouTubeAuthLaunchResult {
    data class Authorized(val tokenBundle: InMemoryTokenBundle) : YouTubeAuthLaunchResult
    data class ResolutionRequired(val intentSender: IntentSender) : YouTubeAuthLaunchResult
    data class Error(val message: String) : YouTubeAuthLaunchResult
}

/**
 * Official Google Identity Services AuthorizationClient integration.
 * Uses the app's registered Android OAuth client from google-services.json
 * (package name + SHA-1) so users do NOT need to manually type a Client ID.
 * Requests youtube.upload and youtube.readonly as a separate authorization step
 * from Google Sign-In.
 */
object YouTubeAuthorizationManager {

    private val requiredScopes: List<Scope> = listOf(
        Scope("https://www.googleapis.com/auth/youtube.upload"),
        Scope("https://www.googleapis.com/auth/youtube.readonly")
    )

    private val revokeClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun requestYouTubeAccess(activity: Activity): YouTubeAuthLaunchResult {
        return try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(requiredScopes)
                .build()

            val result = Identity.getAuthorizationClient(activity)
                .authorize(request)
                .await()

            if (result.hasResolution()) {
                val pendingIntent = result.pendingIntent
                    ?: return YouTubeAuthLaunchResult.Error(
                        "Google returned a resolution state without a consent screen."
                    )
                YouTubeAuthLaunchResult.ResolutionRequired(pendingIntent.intentSender)
            } else {
                val token = result.accessToken
                if (token.isNullOrBlank()) {
                    YouTubeAuthLaunchResult.Error(
                        "Google did not return a YouTube access token. Ensure YouTube Data API v3 is enabled in Google Cloud Console."
                    )
                } else {
                    val bundle = InMemoryTokenBundle(
                        accessToken = token,
                        expiresAtEpochMs = System.currentTimeMillis() + 55 * 60 * 1000L,
                        scope = OAuthConstants.YOUTUBE_SCOPES
                    )
                    InMemoryTokenStore.youTubeToken = bundle
                    YouTubeAuthLaunchResult.Authorized(bundle)
                }
            }
        } catch (e: ApiException) {
            Log.e(TAG, "AuthorizationClient ApiException status=${e.statusCode}", e)
            YouTubeAuthLaunchResult.Error(friendlyAuthError(e))
        } catch (e: Exception) {
            Log.e(TAG, "YouTube native authorization failed", e)
            YouTubeAuthLaunchResult.Error(
                e.localizedMessage ?: "Failed to launch Google YouTube authorization."
            )
        }
    }

    fun parseAuthorizationIntent(context: Context, data: Intent?): Result<InMemoryTokenBundle> {
        if (data == null) {
            return Result.failure(IllegalStateException("YouTube authorization was cancelled."))
        }
        return try {
            val result = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (token.isNullOrBlank()) {
                Result.failure(
                    IllegalStateException(
                        "No access token granted. Confirm youtube.upload permission on the consent screen."
                    )
                )
            } else {
                val bundle = InMemoryTokenBundle(
                    accessToken = token,
                    expiresAtEpochMs = System.currentTimeMillis() + 55 * 60 * 1000L,
                    scope = OAuthConstants.YOUTUBE_SCOPES
                )
                InMemoryTokenStore.youTubeToken = bundle
                Result.success(bundle)
            }
        } catch (e: ApiException) {
            Log.e(TAG, "getAuthorizationResultFromIntent failed status=${e.statusCode}", e)
            Result.failure(IllegalStateException(friendlyAuthError(e)))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse YouTube auth intent", e)
            Result.failure(e)
        }
    }

    suspend fun clearCachedToken(context: Context) {
        val currentToken = InMemoryTokenStore.youTubeToken?.accessToken
        InMemoryTokenStore.youTubeToken = null
        if (!currentToken.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                try {
                    val body = FormBody.Builder()
                        .add("token", currentToken)
                        .build()
                    val request = Request.Builder()
                        .url("https://oauth2.googleapis.com/revoke")
                        .post(body)
                        .build()
                    revokeClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            Log.w(TAG, "OAuth token revoke returned HTTP ${response.code}")
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "clearCachedToken revoke warning: ${e.message}")
                }
            }
        }
    }

    private fun friendlyAuthError(e: ApiException): String {
        return when (e.statusCode) {
            10 -> "Google OAuth configuration error (DEVELOPER_ERROR). Verify package name & SHA-1 are registered and YouTube Data API v3 is enabled."
            16 -> "YouTube authorization denied or blocked by Google consent screen. Add this Gmail under Google Cloud Console (gen-lang-client-0578789862 → OAuth consent screen → Audience → Test users) or Publish & verify the app."
            7 -> "Network unavailable. Check your internet connection."
            else -> "YouTube authorization error (${e.statusCode}): ${e.localizedMessage ?: "Ensure YouTube Data API v3 & youtube.upload scope are enabled in Google Cloud Console."}"
        }
    }
}
