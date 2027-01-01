package com.example.core.network

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.core.java.HashtagSanitizer
import com.example.data.model.VideoPipelineItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val TAG = "YouTubeApiClient"

data class YouTubeChannelInfo(
    val id: String,
    val title: String,
    val thumbnailUrl: String?
)

data class YouTubeTrendingShort(
    val videoId: String,
    val title: String,
    val channelTitle: String,
    val thumbnailUrl: String?,
    val viewCount: Long,
    val likeCount: Long,
    val categoryId: String,
    val durationSeconds: Long,
    val language: String
)

data class YouTubeUploadResult(
    val videoId: String,
    val title: String,
    val privacyStatus: String
)

/**
 * Real YouTube Data API v3 integration over HTTPS with resumable uploads.
 * Never fabricates channels, trending lists, or upload success IDs.
 */
class YouTubeApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    suspend fun fetchMyChannel(accessToken: String): Result<YouTubeChannelInfo> =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("https://www.googleapis.com/youtube/v3/channels?part=snippet&mine=true")
                    .addHeader("Authorization", "Bearer $accessToken")
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        return@withContext Result.failure(parseApiError(response.code, body))
                    }
                    val items = JSONObject(body).optJSONArray("items")
                    if (items == null || items.length() == 0) {
                        return@withContext Result.failure(
                            IllegalStateException("No YouTube channel found on this Google account.")
                        )
                    }
                    val first = items.getJSONObject(0)
                    val snippet = first.optJSONObject("snippet")
                    val thumb = snippet?.optJSONObject("thumbnails")
                        ?.optJSONObject("medium")?.optString("url")
                        ?: snippet?.optJSONObject("thumbnails")?.optJSONObject("default")?.optString("url")
                    Result.success(
                        YouTubeChannelInfo(
                            id = first.getString("id"),
                            title = snippet?.optString("title").orEmpty().ifBlank { "My Channel" },
                            thumbnailUrl = thumb?.ifBlank { null }
                        )
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "fetchMyChannel failed", e)
                Result.failure(e)
            }
        }

    suspend fun fetchTrendingShorts(
        accessToken: String,
        regionCode: String = "US",
        categoryId: String? = null,
        maxResults: Int = 15
    ): Result<List<YouTubeTrendingShort>> = withContext(Dispatchers.IO) {
        try {
            val urlBuilder = StringBuilder(
                "https://www.googleapis.com/youtube/v3/videos?part=snippet,statistics,contentDetails&chart=mostPopular&maxResults=$maxResults&regionCode=$regionCode"
            )
            if (!categoryId.isNullOrBlank()) {
                urlBuilder.append("&videoCategoryId=").append(Uri.encode(categoryId))
            }
            val request = Request.Builder()
                .url(urlBuilder.toString())
                .addHeader("Authorization", "Bearer $accessToken")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(parseApiError(response.code, body))
                }
                val items = JSONObject(body).optJSONArray("items") ?: JSONArray()
                val result = mutableListOf<YouTubeTrendingShort>()
                for (i in 0 until items.length()) {
                    val obj = items.getJSONObject(i)
                    val snippet = obj.optJSONObject("snippet") ?: continue
                    val stats = obj.optJSONObject("statistics")
                    val contentDetails = obj.optJSONObject("contentDetails")
                    val isoDuration = contentDetails?.optString("duration").orEmpty()
                    val seconds = parseIsoDurationSeconds(isoDuration)
                    val thumb = snippet.optJSONObject("thumbnails")
                        ?.optJSONObject("high")?.optString("url")
                        ?: snippet.optJSONObject("thumbnails")?.optJSONObject("medium")?.optString("url")
                    result.add(
                        YouTubeTrendingShort(
                            videoId = obj.getString("id"),
                            title = snippet.optString("title", "Untitled"),
                            channelTitle = snippet.optString("channelTitle", "Creator"),
                            thumbnailUrl = thumb?.ifBlank { null },
                            viewCount = stats?.optString("viewCount")?.toLongOrNull() ?: 0L,
                            likeCount = stats?.optString("likeCount")?.toLongOrNull() ?: 0L,
                            categoryId = snippet.optString("categoryId", "22"),
                            durationSeconds = seconds,
                            language = snippet.optString("defaultAudioLanguage")
                                .ifBlank { snippet.optString("defaultLanguage", "en") }
                        )
                    )
                }
                Result.success(result)
            }
        } catch (e: Exception) {
            Log.e(TAG, "fetchTrendingShorts failed", e)
            Result.failure(e)
        }
    }

    /**
     * Real YouTube Data API v3 Resumable Upload.
     * Step 1: POST metadata JSON to initiate resumable session URL.
     * Step 2: PUT video bytes from authorized ContentResolver URI with real progress updates.
     */
    suspend fun uploadShortResumable(
        context: Context,
        accessToken: String,
        item: VideoPipelineItem,
        videoUri: Uri,
        onProgress: (Int) -> Unit
    ): Result<YouTubeUploadResult> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(videoUri) ?: "video/mp4"
            val totalBytes = resolver.openAssetFileDescriptor(videoUri, "r")?.use { it.length } ?: -1L
            if (totalBytes <= 0L) {
                return@withContext Result.failure(
                    IllegalArgumentException("Selected video file could not be read or is empty.")
                )
            }

            val cleanTitle = HashtagSanitizer.sanitizeTitle(
                item.generatedTitle.ifBlank { item.title }
            )
            val descriptionWithTags = buildString {
                append(item.generatedDescription.trim())
                if (item.generatedHashtags.isNotBlank()) {
                    if (isNotEmpty()) append("\n\n")
                    append(HashtagSanitizer.sanitizeHashtags(item.generatedHashtags))
                }
            }
            val tagsArray = JSONArray().apply {
                item.generatedKeywords
                    .split(",")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .take(15)
                    .forEach { put(it) }
            }

            val metadataJson = JSONObject().apply {
                put("snippet", JSONObject().apply {
                    put("title", cleanTitle)
                    put("description", descriptionWithTags.take(4800))
                    put("tags", tagsArray)
                    put("categoryId", "22")
                })
                put("status", JSONObject().apply {
                    put("privacyStatus", item.youtubePrivacy)
                    put("selfDeclaredMadeForKids", false)
                })
            }

            // Step 1: Initiate resumable upload session
            val initRequest = Request.Builder()
                .url("https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status")
                .addHeader("Authorization", "Bearer $accessToken")
                .addHeader("X-Upload-Content-Type", mimeType)
                .addHeader("X-Upload-Content-Length", totalBytes.toString())
                .post(metadataJson.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()

            val uploadUrl = client.newCall(initRequest).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(parseApiError(response.code, body))
                }
                response.header("Location")
                    ?: return@withContext Result.failure(
                        IllegalStateException("YouTube did not return a resumable upload session URL.")
                    )
            }

            onProgress(5)

            // Step 2: Stream file bytes with progress reporting
            val streamingBody = object : RequestBody() {
                override fun contentType() = mimeType.toMediaType()
                override fun contentLength(): Long = totalBytes
                override fun writeTo(sink: BufferedSink) {
                    val input = resolver.openInputStream(videoUri)
                        ?: throw IOException("Unable to open video stream from device URI.")
                    input.use { stream ->
                        val buffer = ByteArray(64 * 1024)
                        var uploaded = 0L
                        var lastReported = 5
                        while (true) {
                            val read = stream.read(buffer)
                            if (read == -1) break
                            sink.write(buffer, 0, read)
                            uploaded += read
                            val pct = ((uploaded * 90L) / totalBytes).toInt().coerceIn(5, 95)
                            if (pct >= lastReported + 5 || pct == 95) {
                                lastReported = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }

            val uploadRequest = Request.Builder()
                .url(uploadUrl)
                .put(streamingBody)
                .build()

            client.newCall(uploadRequest).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(parseApiError(response.code, body))
                }
                val json = JSONObject(body)
                val returnedId = json.optString("id")
                if (returnedId.isBlank()) {
                    return@withContext Result.failure(
                        IllegalStateException("YouTube response did not contain a confirmed video ID.")
                    )
                }
                onProgress(100)
                val returnedPrivacy = json.optJSONObject("status")
                    ?.optString("privacyStatus")
                    ?.ifBlank { item.youtubePrivacy }
                    ?: item.youtubePrivacy
                Result.success(
                    YouTubeUploadResult(
                        videoId = returnedId,
                        title = json.optJSONObject("snippet")?.optString("title") ?: cleanTitle,
                        privacyStatus = returnedPrivacy
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Resumable upload failed", e)
            Result.failure(e)
        }
    }

    private fun parseApiError(statusCode: Int, body: String): Exception {
        val apiMessage = try {
            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
        } catch (_: Exception) {
            ""
        }
        val friendly = when (statusCode) {
            401 -> "YouTube authorization expired. Please reconnect your YouTube channel."
            403 -> if (apiMessage.contains("quota", ignoreCase = true)) {
                "YouTube Data API daily quota exceeded. Try again tomorrow."
            } else {
                "YouTube permission denied: ${apiMessage.ifBlank { "verify youtube.upload scope." }}"
            }
            400 -> "Invalid request or metadata: ${apiMessage.ifBlank { "check title/file format." }}"
            429 -> "Rate limit reached. Please retry in a moment."
            else -> "YouTube API error ($statusCode): ${apiMessage.ifBlank { "unexpected server response." }}"
        }
        return IOException(friendly)
    }

    private fun parseIsoDurationSeconds(iso: String): Long {
        val regex = Regex("PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?")
        val match = regex.matchEntire(iso) ?: return 0L
        val h = match.groupValues[1].toLongOrNull() ?: 0L
        val m = match.groupValues[2].toLongOrNull() ?: 0L
        val s = match.groupValues[3].toLongOrNull() ?: 0L
        return h * 3600 + m * 60 + s
    }
}
