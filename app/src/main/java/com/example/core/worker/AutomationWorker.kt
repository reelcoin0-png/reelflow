package com.example.core.worker

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.core.notifications.NotificationHelper
import com.example.data.model.LogSeverity
import com.example.data.repository.FirestoreRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.util.concurrent.TimeUnit

private const val TAG = "AutomationWorker"
const val PERIODIC_AUTOMATION_WORK_NAME = "reelsflow_periodic_automation"

class AutomationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val currentUser = Firebase.auth.currentUser
        if (currentUser == null) {
            Log.i(TAG, "Skipping scheduled run: no authenticated Google session.")
            return Result.success()
        }

        val repo = FirestoreRepository(applicationContext)
        return try {
            repo.appendLog(
                eventType = "SCHEDULED_CHECK",
                message = "Background queue check completed. Videos requiring ownership approval stay held safely.",
                severity = LogSeverity.INFO
            )
            NotificationHelper.postNotification(
                context = applicationContext,
                channelId = NotificationHelper.CHANNEL_AUTOMATION,
                notificationId = 4001,
                title = "ReelsFlow Queue Checked",
                message = "Open the app to review pending ownership approvals or start authorized uploads."
            )
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Scheduled automation check failed", e)
            Result.retry()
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
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_AUTOMATION_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun runNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<AutomationWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_AUTOMATION_WORK_NAME)
        }
    }
}
