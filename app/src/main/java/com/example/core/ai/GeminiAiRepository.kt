package com.example.core.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.core.java.HashtagSanitizer
import com.example.data.model.AiAnalysisReport
import com.example.data.model.GeneratedMetadata
import com.example.data.model.VideoPipelineItem
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiAiRepository"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class GeminiAiRepository {

    private val analysisSchema = Schema.obj(
        properties = mapOf(
            "topic" to Schema.string(description = "Primary topic of the video"),
            "category" to Schema.string(description = "Best matching YouTube category"),
            "language" to Schema.string(description = "Detected primary language"),
            "qualityScore" to Schema.integer(description = "Overall Short-form quality score from 0 to 100"),
            "suitability" to Schema.string(description = "Content suitability label: High, Moderate, or Review Required"),
            "duplicateRisk" to Schema.string(description = "Duplicate or repost risk assessment"),
            "copyrightRisk" to Schema.string(description = "Potential copyright/music/footage concern level and caution"),
            "audioSummary" to Schema.string(description = "Estimated speech/audio profile based on provided info"),
            "notes" to Schema.string(description = "Concise actionable report reminding that AI cannot legally prove copyright ownership")
        )
    )

    private val metadataSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Accurate, non-misleading YouTube Shorts title under 90 characters"),
            "description" to Schema.string(description = "Clear, helpful YouTube Shorts description matching the video content"),
            "hashtags" to Schema.string(description = "Space-separated relevant hashtags including #Shorts"),
            "keywords" to Schema.string(description = "Comma-separated search keywords"),
            "category" to Schema.string(description = "Recommended YouTube category name")
        )
    )

    private fun buildJsonConfig(schema: Schema, level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = schema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun buildTextConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 1024
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryAnalysisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildJsonConfig(analysisSchema, ThinkingLevel.LOW)
        )
    }

    private val fallbackAnalysisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildJsonConfig(analysisSchema, ThinkingLevel.MINIMAL)
        )
    }

    private val primaryMetadataModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildJsonConfig(metadataSchema, ThinkingLevel.LOW)
        )
    }

    private val fallbackMetadataModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildJsonConfig(metadataSchema, ThinkingLevel.MINIMAL)
        )
    }

    private val primaryTextModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildTextConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackTextModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildTextConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; failing over to gemini-3.5-flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun analyzeVideo(
        item: VideoPipelineItem,
        thumbnailBitmap: Bitmap? = null
    ): Result<AiAnalysisReport> {
        val promptText = """
            You are a conservative YouTube Shorts content analyst inside ReelsFlow.
            Analyze the following authorized/discovered video metadata (and frame image if attached).
            Be honest and never claim copyright clearance or ownership.
            
            Title: ${item.title}
            Source: ${item.sourceEnum.label}
            Creator: ${item.creatorName.ifBlank { "Unknown" }}
            Category hint: ${item.category}
            Language hint: ${item.language}
            Duration (seconds): ${item.durationSeconds}
            Views: ${item.viewCount}
            Likes: ${item.likeCount}
            Ownership confirmed by user: ${item.ownershipConfirmed}
            Third-party music flagged: ${item.hasThirdPartyMusic}
            Third-party footage flagged: ${item.hasThirdPartyFootage}
            License notes: ${item.licenseNotes.ifBlank { "None provided" }}
            
            Evaluate topic, category, language, qualityScore (0-100), suitability, duplicateRisk,
            copyrightRisk, audioSummary (explicitly note if audio track is not directly attached),
            and concise actionable notes reminding the creator that manual ownership/licensing
            verification is mandatory before publishing.
        """.trimIndent()

        val input: Content = content {
            if (thumbnailBitmap != null) {
                image(thumbnailBitmap)
            }
            text(promptText)
        }

        return try {
            val rawJson = runWithFallback(primaryAnalysisModel, fallbackAnalysisModel) { model ->
                val sb = StringBuilder()
                model.generateContentStream(input).collect { chunk ->
                    chunk.text?.let { sb.append(it) }
                }
                sb.toString()
            }
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Gemini returned an empty analysis report."))
            }
            val json = JSONObject(rawJson)
            Result.success(
                AiAnalysisReport(
                    topic = json.optString("topic", item.category).take(120),
                    category = json.optString("category", item.category).take(80),
                    language = json.optString("language", item.language).take(60),
                    qualityScore = json.optInt("qualityScore", 70).coerceIn(0, 100),
                    suitability = json.optString("suitability", "Review Required").take(80),
                    duplicateRisk = json.optString("duplicateRisk", "Unknown — verify manually").take(80),
                    copyrightRisk = json.optString("copyrightRisk", "Review Required — AI cannot verify rights").take(80),
                    audioSummary = json.optString("audioSummary", "Audio track not directly inspected.").take(400),
                    notes = json.optString("notes", "Confirm ownership or license before publishing.").take(1500)
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI analysis timed out", e)
            Result.failure(Exception("AI analysis timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI analysis failed", e)
            Result.failure(e)
        }
    }

    suspend fun generateMetadata(item: VideoPipelineItem): Result<GeneratedMetadata> {
        val promptText = """
            Generate accurate, non-misleading YouTube Shorts metadata for this video.
            Never use clickbait, unrelated trending hashtags, or deceptive claims.
            
            Title: ${item.title}
            Topic: ${item.aiTopic.ifBlank { item.category }}
            Category: ${item.aiCategory.ifBlank { item.category }}
            Language: ${item.aiLanguage.ifBlank { item.language }}
            Duration: ${item.durationSeconds}s
            Creator: ${item.creatorName.ifBlank { "Creator" }}
            Analysis notes: ${item.aiAnalysisNotes.take(400)}
            
            Write:
            - title: engaging yet honest title <= 90 chars
            - description: concise, helpful summary with call-to-action
            - hashtags: relevant space-separated hashtags including #Shorts
            - keywords: comma-separated relevant keywords
            - category: matching YouTube category
        """.trimIndent()

        return try {
            val rawJson = runWithFallback(primaryMetadataModel, fallbackMetadataModel) { model ->
                val sb = StringBuilder()
                model.generateContentStream(promptText).collect { chunk ->
                    chunk.text?.let { sb.append(it) }
                }
                sb.toString()
            }
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Gemini returned empty metadata."))
            }
            val json = JSONObject(rawJson)
            Result.success(
                GeneratedMetadata(
                    title = HashtagSanitizer.sanitizeTitle(json.optString("title", item.title)),
                    description = json.optString("description", "").take(2000),
                    hashtags = HashtagSanitizer.sanitizeHashtags(json.optString("hashtags", "#Shorts")),
                    keywords = json.optString("keywords", "").take(500),
                    category = json.optString("category", item.category).take(80)
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Metadata generation timed out", e)
            Result.failure(Exception("Metadata generation timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Metadata generation failed", e)
            Result.failure(e)
        }
    }

    suspend fun regenerateSingleField(
        item: VideoPipelineItem,
        field: String // "title", "description", or "hashtags"
    ): Result<String> {
        val instruction = when (field) {
            "title" -> "Write ONLY one fresh, accurate, non-misleading YouTube Shorts title under 90 characters. No quotes, no preamble."
            "description" -> "Write ONLY a clean, helpful YouTube Shorts description (2-4 sentences). No preamble."
            else -> "Write ONLY 5 to 8 relevant space-separated hashtags starting with #Shorts. No preamble."
        }
        val prompt = """
            $instruction
            Video title: ${item.title}
            Topic: ${item.aiTopic.ifBlank { item.category }}
            Category: ${item.aiCategory.ifBlank { item.category }}
            Language: ${item.aiLanguage.ifBlank { item.language }}
            Current value: ${
            when (field) {
                "title" -> item.generatedTitle
                "description" -> item.generatedDescription
                else -> item.generatedHashtags
            }
        }
        """.trimIndent()

        return try {
            val raw = runWithFallback(primaryTextModel, fallbackTextModel) { model ->
                val sb = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    chunk.text?.let { sb.append(it) }
                }
                sb.toString().trim()
            }
            if (raw.isBlank()) {
                return Result.failure(IllegalStateException("Gemini returned an empty response."))
            }
            val cleaned = when (field) {
                "title" -> HashtagSanitizer.sanitizeTitle(raw)
                "hashtags" -> HashtagSanitizer.sanitizeHashtags(raw)
                else -> raw.take(2000)
            }
            Result.success(cleaned)
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("Regeneration timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Field regeneration failed for $field", e)
            Result.failure(e)
        }
    }
}
