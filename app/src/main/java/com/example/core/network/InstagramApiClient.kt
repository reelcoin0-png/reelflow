package com.example.core.network

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val TAG = "InstagramApiClient"

data class InstagramAccountInfo(
    val id: String,
    val username: String,
    val accountType: String,
    val mediaCount: Int
)

data class InstagramUserMedia(
    val id: String,
    val caption: String,
    val mediaType: String,
    val mediaUrl: String?,
    val thumbnailUrl: String?,
    val permalink: String?,
    val timestampIso: String
)

/**
 * Official Meta Instagram Graph API v21.0 client.
 * Accesses ONLY the authenticated user's own account info and media after official OAuth.
 * Never scrapes cookies, passwords, or unauthorized public Reels of other creators.
 */
class InstagramApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun fetchProfile(accessToken: String): Result<InstagramAccountInfo> =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("https://graph.instagram.com/v21.0/me?fields=id,username,account_type,media_count")
                    .addHeader("Authorization", "Bearer $accessToken")
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(parseGraphError(response.code, body))
                    }
                    val json = JSONObject(body)
                    Result.success(
                        InstagramAccountInfo(
                            id = json.optString("id"),
                            username = json.optString("username", "creator"),
                            accountType = json.optString("account_type", "BUSINESS"),
                            mediaCount = json.optInt("media_count", 0)
                        )
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "fetchProfile failed", e)
                Result.failure(e)
            }
        }

    suspend fun fetchMyVideosAndReels(
        accessToken: String,
        limit: Int = 20
    ): Result<List<InstagramUserMedia>> = withContext(Dispatchers.IO) {
        try {
            val url =
                "https://graph.instagram.com/v21.0/me/media?fields=id,caption,media_type,media_url,thumbnail_url,permalink,timestamp&limit=$limit"
            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $accessToken")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(parseGraphError(response.code, body))
                }
                val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
                val items = mutableListOf<InstagramUserMedia>()
                for (i in 0 until data.length()) {
                    val obj = data.getJSONObject(i)
                    val type = obj.optString("media_type")
                    if (type.equals("VIDEO", ignoreCase = true) || type.equals("REELS", ignoreCase = true)) {
                        items.add(
                            InstagramUserMedia(
                                id = obj.optString("id"),
                                caption = obj.optString("caption", "Instagram Reel").ifBlank { "Instagram Reel" },
                                mediaType = type,
                                mediaUrl = obj.optString("media_url").ifBlank { null },
                                thumbnailUrl = obj.optString("thumbnail_url").ifBlank { null },
                                permalink = obj.optString("permalink").ifBlank { null },
                                timestampIso = obj.optString("timestamp")
                            )
                        )
                    }
                }
                Result.success(items)
            }
        } catch (e: Exception) {
            Log.e(TAG, "fetchMyVideosAndReels failed", e)
            Result.failure(e)
        }
    }

    private fun parseGraphError(code: Int, body: String): Exception {
        val msg = try {
            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
        } catch (_: Exception) {
            ""
        }
        return IOException(
            when (code) {
                401 -> "Instagram token expired. Please reconnect via official Meta OAuth."
                403 -> "Instagram permission denied: ${msg.ifBlank { "verify instagram_business_basic scope." }}"
                else -> "Instagram Graph API error ($code): ${msg.ifBlank { "unexpected response." }}"
            }
        )
    }
}
