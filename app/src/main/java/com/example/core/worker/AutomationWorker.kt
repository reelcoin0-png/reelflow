package com.example.core.worker

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.core.ai.GeminiAiRepository
import com.example.core.java.YouTubeQuotaCalculator
import com.example.core.network.InMemoryTokenStore
import com.example.core.network.YouTubeApiClient
import com.example.core.notifications.NotificationHelper
import com.example.data.local.AppPreferences
import com.example.data.model.LogSeverity
import com.example.data.model.PermissionStatus
import com.example.data.model.VideoPipelineStatus
import com.example.data.repository.FirestoreRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

private const val TAG = "AutomationWorker"
const val PERIODIC_AUTOMATION_WORK_NAME = "reelsflow_periodic_automation"
private const val MAX_AUTO_ANALYZE_PER_RUN = 2
private const val MAX_AUTO_UPLOAD_PER_RUN = 1

/**
 * Reliable, user-controlled background queue processor.
 * - Respects automationEnabled / automationPaused flags from Firestore.
 * - Runs Gemini metadata analysis on up to 2 unanalyzed DISCOVERED items.
 * - NEVER bypasses ownership/license verification or third-party music/footage flags.
 * - Only uploads explicitly approved/queued items (canPublish == true) with a local file
 *   and a valid, non-expired YouTube OAuth token restored from EncryptedTokenStore.
 */
class AutomationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!com.example.core.firebase.FirebaseConfigGuard.checkStatus(applicationContext).isReady) {
            Log.w(TAG, "Skipping scheduled run: Firebase config is missing.")
            return Result.success()
        }
        val currentUser = Firebase.auth.currentUser
        if (currentUser == null) {
            Log.i(TAG, "Skipping scheduled run: no authenticated Google session.")
            return Result.success()
        }

        InMemoryTokenStore.init(applicationContext)
        val repo = FirestoreRepository(applicationContext)
        val prefs = AppPreferences(applicationContext)
        val geminiRepo = GeminiAiRepository()
        val youTubeApi = YouTubeApiClient()

        return try {
            val profile = repo.getProfileOnce(currentUser.uid)
            if (profile == null || !profile.automationEnabled || profile.automationPaused) {
                Log.i(TAG, "Automation disabled or paused; skipping run.")
                return Result.success()
            }

            val settings = prefs.settingsFlow.first()
            val queue = repo.listVideosOnce(currentUser.uid, limit = 50L)

            var analyzedCount = 0
            var uploadedCount = 0
            var heldForApprovalCount = 0
            var skippedNoAuthCount = 0
            var failedCount = 0

            // 1. Analyze up to MAX_AUTO_ANALYZE_PER_RUN newly discovered metadata-only items
            val toAnalyze = queue
                .filter {
                    it.statusEnum == VideoPipelineStatus.DISCOVERED &&
                        it.aiTopic.isBlank() &&
                        it.aiQualityScore == 0L
                }
                .take(MAX_AUTO_ANALYZE_PER_RUN)

            for (item in toAnalyze) {
                repo.updateVideoFields(item.id, mapOf("status" to VideoPipelineStatus.ANALYZING.name))
                geminiRepo.analyzeVideo(item, thumbnailBitmap = null)
                    .onSuccess { report ->
                        val nextStatus = if (
                            item.permissionEnum == PermissionStatus.RESTRICTED_BLOCKED ||
                            item.hasThirdPartyMusic ||
                            item.hasThirdPartyFootage
                        ) {
                            VideoPipelineStatus.BLOCKED.name
                        } else {
                            VideoPipelineStatus.ANALYZED.name
                        }
                        repo.updateVideoFields(
                            item.id,
                            mapOf(
                                "status" to nextStatus,
                                "aiTopic" to report.topic,
                                "aiCategory" to report.category,
                                "aiLanguage" to report.language,
                                "aiQualityScore" to report.qualityScore.toLong(),
                                "aiSuitability" to report.suitability,
                                "aiDuplicateRisk" to report.duplicateRisk,
                                "aiCopyrightRisk" to report.copyrightRisk,
                                "aiAudioSummary" to report.audioSummary,
                                "aiAnalysisNotes" to report.notes,
                                "errorMessage" to ""
                            )
                        )
                        analyzedCount++
                    }
                    .onFailure { err ->
                        repo.updateVideoFields(
                            item.id,
                            mapOf(
                                "status" to VideoPipelineStatus.FAILED.name,
                                "errorMessage" to (err.localizedMessage ?: "Background AI analysis failed.").take(600)
                            )
                        )
                        failedCount++
                    }
            }

            // 2. Count videos held safely for manual ownership/copyright approval
            heldForApprovalCount = queue.count {
                it.statusEnum != VideoPipelineStatus.UPLOADED && !it.canPublish
            }

            // 3. Upload explicitly approved & queued items ONLY when rights verified + token valid
            val readyToUpload = queue
                .filter {
                    it.canPublish &&
                        !it.localUriString.isNullOrBlank() &&
                        (it.statusEnum == VideoPipelineStatus.APPROVED || it.statusEnum == VideoPipelineStatus.QUEUED)
                }
                .take(MAX_AUTO_UPLOAD_PER_RUN)

            val ytToken = InMemoryTokenStore.youTubeToken
            if (readyToUpload.isNotEmpty()) {
                if (ytToken == null || ytToken.isExpired) {
                    skippedNoAuthCount = readyToUpload.size
                    if (settings.notifyAuthExpired) {
                        NotificationHelper.postNotification(
                            context = applicationContext,
                            channelId = NotificationHelper.CHANNEL_AUTOMATION,
                            notificationId = 4019,
                            title = "YouTube Reconnect Needed",
                            message = "${readyToUpload.size} approved video(s) are waiting, but your YouTube upload token expired."
                        )
                    }
                } else {
                    for (item in readyToUpload) {
                        repo.updateVideoFields(
                            item.id,
                            mapOf(
                                "status" to VideoPipelineStatus.UPLOADING.name,
                                "uploadProgress" to 0L,
                                "errorMessage" to ""
                            )
                        )
                        youTubeApi.uploadShortResumable(
                            context = applicationContext,
                            accessToken = ytToken.accessToken,
                            item = item,
                            videoUri = Uri.parse(item.localUriString),
                            onProgress = { pct ->
                                // Best-effort non-blocking progress snapshot omitted inside synchronous callback
                                Log.d(TAG, "Background upload progress for ${item.id}: $pct%")
                            }
                        ).onSuccess { result ->
                            prefs.addQuotaUsage(YouTubeQuotaCalculator.COST_VIDEO_UPLOAD)
                            repo.updateVideoFields(
                                item.id,
                                mapOf(
                                    "status" to VideoPipelineStatus.UPLOADED.name,
                                    "youtubeVideoId" to result.videoId,
                                    "youtubePrivacy" to result.privacyStatus,
                                    "uploadProgress" to 100L,
                                    "uploadedAt" to FieldValue.serverTimestamp(),
                                    "errorMessage" to ""
                                )
                            )
                            uploadedCount++
                        }.onFailure { err ->
                            repo.updateVideoFields(
                                item.id,
                                mapOf(
                                    "status" to VideoPipelineStatus.FAILED.name,
                                    "errorMessage" to (err.localizedMessage ?: "Background upload failed.").take(600)
                                )
                            )
                            failedCount++
                        }
                    }
                }
            }

            val summary = buildString {
                append("Queue check done: ")
                append("$analyzedCount analyzed, $uploadedCount uploaded, ")
                append("$heldForApprovalCount held for manual approval")
                if (skippedNoAuthCount > 0) append(", $skippedNoAuthCount awaiting YouTube reconnect")
                if (failedCount > 0) append(", $failedCount failed")
                append(".")
            }
            repo.appendLog(
                eventType = "SCHEDULED_CHECK",
                message = summary,
                severity = if (failedCount > 0 || skippedNoAuthCount > 0) LogSeverity.WARNING else LogSeverity.INFO
            )
            if (settings.notifyUploads || settings.notifyApprovalRequired || settings.notifyAnalysisComplete) {
                NotificationHelper.postNotification(
                    context = applicationContext,
                    channelId = NotificationHelper.CHANNEL_AUTOMATION,
                    notificationId = 4001,
                    title = "ReelsFlow Queue Summary",
                    message = summary
                )
            }
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Scheduled automation run failed (attempt=$runAttemptCount)", e)
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    companion object {
        fun schedulePeriodic(
            context: Context,
            intervalMinutes: Int,
            wifiOnly: Boolean
        ) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val safeInterval = intervalMinutes.coerceAtLeast(15).toLong()
            val request = PeriodicWorkRequestBuilder<AutomationWorker>(
                safeInterval,
                TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_AUTOMATION_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun runNow(context: Context, wifiOnly: Boolean = false) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<AutomationWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_AUTOMATION_WORK_NAME)
        }
    }
}
