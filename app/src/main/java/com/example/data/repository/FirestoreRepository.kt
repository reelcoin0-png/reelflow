package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.core.firebase.OperationType
import com.example.core.firebase.handleFirestoreError
import com.example.data.model.AutomationLog
import com.example.data.model.LogSeverity
import com.example.data.model.UserProfile
import com.example.data.model.VideoPipelineItem
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to continue.")

    private fun sanitizeDocId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)

    fun observeProfile(expectedUid: String): Flow<UserProfile?> = flow {
        require(expectedUid.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$expectedUid"
        emitAll(
            db.collection("users").document(expectedUid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == expectedUid) {
                        handleFirestoreError(fsError ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeVideos(expectedUid: String): Flow<List<VideoPipelineItem>> = flow {
        require(expectedUid.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$expectedUid/videos"
        emitAll(
            db.collection("users").document(expectedUid).collection("videos")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VideoPipelineItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == expectedUid) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeLogs(expectedUid: String): Flow<List<AutomationLog>> = flow {
        require(expectedUid.isNotBlank()) { "User ID must not be blank" }
        val path = "users/$expectedUid/logs"
        emitAll(
            db.collection("users").document(expectedUid).collection("logs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(50)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AutomationLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == expectedUid) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun getProfileOnce(expectedUid: String): UserProfile? {
        require(expectedUid.isNotBlank()) { "User ID must not be blank" }
        val snap = db.collection("users").document(expectedUid).get().await()
        return snap.toObject(
            UserProfile::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )
    }

    suspend fun listVideosOnce(expectedUid: String, limit: Long = 50L): List<VideoPipelineItem> {
        require(expectedUid.isNotBlank()) { "User ID must not be blank" }
        val snap = db.collection("users").document(expectedUid).collection("videos")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limit)
            .get()
            .await()
        return snap.toObjects(
            VideoPipelineItem::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )
    }

    suspend fun ensureUserProfile(
        email: String,
        displayName: String,
        photoUrl: String?
    ): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            docPath = ref.path
            val existing = ref.get().await()
            if (!existing.exists()) {
                val payload = mapOf<String, Any?>(
                    "userId" to uid,
                    "email" to email.take(254),
                    "displayName" to displayName.ifBlank { "Creator" }.take(100),
                    "photoUrl" to photoUrl?.take(500),
                    "googleConnected" to true,
                    "youtubeConnected" to false,
                    "instagramConnected" to false,
                    "automationEnabled" to false,
                    "automationPaused" to false,
                    "manualApprovalRequired" to true,
                    "defaultPrivacy" to "private",
                    "defaultCategoryId" to "22",
                    "lastActivityMessage" to "Google account connected.",
                    "lastActivityAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.set(payload).await()
            } else {
                val updates = mapOf<String, Any?>(
                    "email" to email.take(254),
                    "displayName" to displayName.ifBlank { "Creator" }.take(100),
                    "photoUrl" to photoUrl?.take(500),
                    "googleConnected" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProfileFields(fields: Map<String, Any?>): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            docPath = ref.path
            val payload = fields.toMutableMap().apply {
                remove("userId")
                remove("createdAt")
                remove("id")
                this["updatedAt"] = FieldValue.serverTimestamp()
            }.filterValues { it != null }
            ref.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun createVideoItem(item: VideoPipelineItem): Result<String> {
        var docPath = "users/unknown/videos"
        return try {
            val uid = requireUserId()
            val col = db.collection("users").document(uid).collection("videos")
            val docRef = if (item.id.isNotBlank()) col.document(sanitizeDocId(item.id)) else col.document()
            docPath = docRef.path
            val payload = mapOf<String, Any?>(
                "userId" to uid,
                "title" to item.title.ifBlank { "Untitled Video" }.take(150),
                "source" to item.source,
                "creatorName" to item.creatorName.take(120),
                "originalUrl" to item.originalUrl?.take(500)?.ifBlank { null },
                "localUriString" to item.localUriString?.take(600)?.ifBlank { null },
                "thumbnailUrl" to item.thumbnailUrl?.take(500)?.ifBlank { null },
                "category" to item.category.take(60),
                "language" to item.language.take(40),
                "durationSeconds" to item.durationSeconds.coerceIn(0L, 3600L),
                "viewCount" to item.viewCount.coerceAtLeast(0L),
                "likeCount" to item.likeCount.coerceAtLeast(0L),
                "permissionStatus" to item.permissionStatus,
                "ownershipConfirmed" to item.ownershipConfirmed,
                "hasThirdPartyMusic" to item.hasThirdPartyMusic,
                "hasThirdPartyFootage" to item.hasThirdPartyFootage,
                "licenseNotes" to item.licenseNotes.take(500),
                "status" to item.status,
                "aiTopic" to item.aiTopic.take(120),
                "aiCategory" to item.aiCategory.take(80),
                "aiLanguage" to item.aiLanguage.take(60),
                "aiQualityScore" to item.aiQualityScore.coerceIn(0L, 100L),
                "aiSuitability" to item.aiSuitability.take(80),
                "aiDuplicateRisk" to item.aiDuplicateRisk.take(80),
                "aiCopyrightRisk" to item.aiCopyrightRisk.take(80),
                "aiAudioSummary" to item.aiAudioSummary.take(400),
                "aiAnalysisNotes" to item.aiAnalysisNotes.take(1500),
                "generatedTitle" to item.generatedTitle.take(120),
                "generatedDescription" to item.generatedDescription.take(2000),
                "generatedHashtags" to item.generatedHashtags.take(500),
                "generatedKeywords" to item.generatedKeywords.take(500),
                "generatedCategory" to item.generatedCategory.take(80),
                "youtubePrivacy" to item.youtubePrivacy,
                "youtubeVideoId" to item.youtubeVideoId.take(64),
                "uploadProgress" to item.uploadProgress.coerceIn(0L, 100L),
                "errorMessage" to item.errorMessage.take(600),
                "discoveredAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateVideoFields(videoId: String, fields: Map<String, Any?>): Result<Unit> {
        var docPath = "users/unknown/videos/$videoId"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(videoId)
            val ref = db.collection("users").document(uid).collection("videos").document(safeId)
            docPath = ref.path
            val payload = fields.toMutableMap().apply {
                remove("userId")
                remove("createdAt")
                remove("discoveredAt")
                remove("source")
                remove("id")
                this["updatedAt"] = FieldValue.serverTimestamp()
            }.filterValues { it != null }
            ref.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteVideo(videoId: String): Result<Unit> {
        var docPath = "users/unknown/videos/$videoId"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(videoId)
            val ref = db.collection("users").document(uid).collection("videos").document(safeId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun appendLog(
        eventType: String,
        message: String,
        severity: LogSeverity,
        videoTitle: String? = null
    ): Result<Unit> {
        var docPath = "users/unknown/logs"
        return try {
            val uid = requireUserId()
            val logRef = db.collection("users").document(uid).collection("logs").document()
            docPath = logRef.path
            val payload = mapOf<String, Any?>(
                "userId" to uid,
                "eventType" to eventType.take(60),
                "message" to message.take(400),
                "severity" to severity.name,
                "videoTitle" to videoTitle?.take(150)?.ifBlank { null },
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            logRef.set(payload).await()
            db.collection("users").document(uid).update(
                mapOf(
                    "lastActivityMessage" to message.take(300),
                    "lastActivityAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteAllUserData(): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            val userDoc = db.collection("users").document(uid)
            docPath = userDoc.path

            val videos = userDoc.collection("videos").get().await()
            videos.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            val logs = userDoc.collection("logs").get().await()
            logs.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }

            userDoc.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
