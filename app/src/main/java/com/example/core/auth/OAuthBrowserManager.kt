package com.example.core.auth

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.browser.customtabs.CustomTabsIntent
import com.example.core.java.OAuthPkceHelper

private const val TAG = "OAuthBrowserManager"

object OAuthConstants {
    const val YOUTUBE_REDIRECT_URI = "reelsflow://oauth/youtube"
    const val INSTAGRAM_REDIRECT_URI = "reelsflow://oauth/instagram"

    // Separate OAuth scope explicitly required for YouTube Data API v3 upload & channel info
    const val YOUTUBE_SCOPES =
        "https://www.googleapis.com/auth/youtube.upload https://www.googleapis.com/auth/youtube.readonly"

    // Official Meta Instagram Graph / Basic API scopes (no cookies or password scraping)
    const val INSTAGRAM_SCOPES = "instagram_business_basic"

    const val GOOGLE_AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
    const val GOOGLE_TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
    const val INSTAGRAM_AUTH_ENDPOINT = "https://www.instagram.com/oauth/authorize"
}

data class PendingOAuthSession(
    val provider: String, // "youtube" or "instagram"
    val state: String,
    val codeVerifier: String,
    val clientId: String,
    val redirectUri: String
)

data class OAuthCallbackResult(
    val provider: String,
    val code: String?,
    val state: String?,
    val error: String?,
    val errorDescription: String?
)

/**
 * In-memory transient PKCE session store (never persists raw secrets or passwords to disk).
 */
object OAuthSessionHolder {
    @Volatile
    var pendingSession: PendingOAuthSession? = null

    fun consumeIfStateMatches(provider: String, returnedState: String?): PendingOAuthSession? {
        val current = pendingSession ?: return null
        if (current.provider != provider) return null
        if (!OAuthPkceHelper.constantTimeEquals(current.state, returnedState)) {
            Log.w(TAG, "OAuth CSRF state mismatch for provider=$provider")
            pendingSession = null
            return null
        }
        pendingSession = null
        return current
    }
}

object OAuthBrowserManager {

    fun launchYouTubeOAuth(context: Context, oauthClientId: String): Boolean {
        val cleanClientId = oauthClientId.trim()
        if (cleanClientId.isBlank()) return false

        val codeVerifier = OAuthPkceHelper.generateCodeVerifier()
        val codeChallenge = OAuthPkceHelper.generateCodeChallenge(codeVerifier)
        val state = OAuthPkceHelper.generateStateToken()

        OAuthSessionHolder.pendingSession = PendingOAuthSession(
            provider = "youtube",
            state = state,
            codeVerifier = codeVerifier,
            clientId = cleanClientId,
            redirectUri = OAuthConstants.YOUTUBE_REDIRECT_URI
        )

        val authUri = Uri.parse(OAuthConstants.GOOGLE_AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", cleanClientId)
            .appendQueryParameter("redirect_uri", OAuthConstants.YOUTUBE_REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", OAuthConstants.YOUTUBE_SCOPES)
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("state", state)
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent")
            .build()

        return openCustomTab(context, authUri)
    }

    fun buildInstagramRedirectUri(backendBaseUrl: String): String {
        val cleanBase = backendBaseUrl.trim().trimEnd('/')
        return if (cleanBase.startsWith("https://")) {
            "$cleanBase/api/oauth/instagram/callback"
        } else {
            OAuthConstants.INSTAGRAM_REDIRECT_URI
        }
    }

    fun launchInstagramOAuth(
        context: Context,
        metaAppId: String,
        backendBaseUrl: String
    ): Boolean {
        val cleanAppId = metaAppId.trim()
        val cleanBase = backendBaseUrl.trim().trimEnd('/')
        if (cleanAppId.isBlank() || !cleanBase.startsWith("https://")) return false

        val redirectUri = buildInstagramRedirectUri(cleanBase)
        val codeVerifier = OAuthPkceHelper.generateCodeVerifier()
        val state = OAuthPkceHelper.generateStateToken()

        OAuthSessionHolder.pendingSession = PendingOAuthSession(
            provider = "instagram",
            state = state,
            codeVerifier = codeVerifier,
            clientId = cleanAppId,
            redirectUri = redirectUri
        )

        val authUri = Uri.parse(OAuthConstants.INSTAGRAM_AUTH_ENDPOINT).buildUpon()
            .appendQueryParameter("client_id", cleanAppId)
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", OAuthConstants.INSTAGRAM_SCOPES)
            .appendQueryParameter("state", state)
            .build()

        return openCustomTab(context, authUri)
    }

    fun parseCallbackUri(uri: Uri?): OAuthCallbackResult? {
        if (uri == null || uri.scheme != "reelsflow" || uri.host != "oauth") return null
        val provider = uri.lastPathSegment?.lowercase() ?: return null
        if (provider != "youtube" && provider != "instagram") return null
        val cleanCode = uri.getQueryParameter("code")?.trim()?.removeSuffix("#_")
        return OAuthCallbackResult(
            provider = provider,
            code = cleanCode,
            state = uri.getQueryParameter("state")?.trim(),
            error = uri.getQueryParameter("error")?.trim(),
            errorDescription = uri.getQueryParameter("error_description")?.trim()
        )
    }

    private fun openCustomTab(context: Context, uri: Uri): Boolean {
        return try {
            val customTabsIntent = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
            customTabsIntent.launchUrl(context, uri)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open Custom Tab for OAuth", e)
            false
        }
    }
}
