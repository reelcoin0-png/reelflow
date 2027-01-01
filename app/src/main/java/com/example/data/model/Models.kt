package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class VideoSource(val label: String) {
    LOCAL_DEVICE("Device Video"),
    CAMERA_CAPTURE("Camera Capture"),
    YOUTUBE_TRENDING("YouTube Trending"),
    INSTAGRAM_OFFICIAL("Instagram OAuth"),
    MANUAL_URL("Authorized Link");

    companion object {
        fun fromRaw(raw: String): VideoSource =
            entries.firstOrNull { it.name == raw } ?: LOCAL_DEVICE
    }
}

enum class PermissionStatus(val label: String) {
    UNVERIFIED("Needs Review"),
    OWNED_CONFIRMED("Owned"),
    LICENSED_CONFIRMED("Licensed"),
    RESTRICTED_BLOCKED("Blocked");

    companion object {
        fun fromRaw(raw: String): PermissionStatus =
            entries.firstOrNull { it.name == raw } ?: UNVERIFIED
    }
}

enum class VideoPipelineStatus(val label: String) {
    DISCOVERED("Discovered"),
    ANALYZING("Analyzing"),
    ANALYZED("Analyzed"),
    APPROVED("Approved"),
    QUEUED("Queued"),
    UPLOADING("Uploading"),
    UPLOADED("Uploaded"),
    FAILED("Failed"),
    BLOCKED("Blocked");

    companion object {
        fun fromRaw(raw: String): VideoPipelineStatus =
            entries.firstOrNull { it.name == raw } ?: DISCOVERED
    }
}

enum class LogSeverity(val label: String) {
    INFO("Info"),
    SUCCESS("Success"),
    WARNING("Warning"),
    ERROR("Error");

    companion object {
        fun fromRaw(raw: String): LogSeverity =
            entries.firstOrNull { it.name == raw } ?: INFO
    }
}

enum class PrivacyOption(val apiValue: String, val label: String) {
    PRIVATE("private", "Private"),
    UNLISTED("unlisted", "Unlisted"),
    PUBLIC("public", "Public");

    companion object {
        fun fromApi(raw: String): PrivacyOption =
            entries.firstOrNull { it.apiValue == raw } ?: PRIVATE
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val photoUrl: String? = null,
    val googleConnected: Boolean = true,
    val youtubeConnected: Boolean = false,
    val youtubeChannelId: String? = null,
    val youtubeChannelName: String? = null,
    val youtubeChannelThumb: String? = null,
    val instagramConnected: Boolean = false,
    val instagramUsername: String? = null,
    val instagramTokenExpiryLabel: String? = null,
    val automationEnabled: Boolean = false,
    val automationPaused: Boolean = false,
    val manualApprovalRequired: Boolean = true,
    val defaultPrivacy: String = "private",
    val defaultCategoryId: String = "22",
    val lastActivityMessage: String = "Ready to discover or import authorized videos.",
    @ServerTimestamp val lastActivityAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VideoPipelineItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val source: String = VideoSource.LOCAL_DEVICE.name,
    val creatorName: String = "",
    val originalUrl: String? = null,
    val localUriString: String? = null,
    val thumbnailUrl: String? = null,
    val category: String = "Entertainment",
    val language: String = "English",
    val durationSeconds: Long = 0L,
    val viewCount: Long = 0L,
    val likeCount: Long = 0L,
    val permissionStatus: String = PermissionStatus.UNVERIFIED.name,
    val ownershipConfirmed: Boolean = false,
    val hasThirdPartyMusic: Boolean = false,
    val hasThirdPartyFootage: Boolean = false,
    val licenseNotes: String = "",
    val status: String = VideoPipelineStatus.DISCOVERED.name,
    val aiTopic: String = "",
    val aiCategory: String = "",
    val aiLanguage: String = "",
    val aiQualityScore: Long = 0L,
    val aiSuitability: String = "",
    val aiDuplicateRisk: String = "",
    val aiCopyrightRisk: String = "",
    val aiAudioSummary: String = "",
    val aiAnalysisNotes: String = "",
    val generatedTitle: String = "",
    val generatedDescription: String = "",
    val generatedHashtags: String = "",
    val generatedKeywords: String = "",
    val generatedCategory: String = "",
    val youtubePrivacy: String = "private",
    val youtubeVideoId: String = "",
    val uploadProgress: Long = 0L,
    val errorMessage: String = "",
    @ServerTimestamp val discoveredAt: Timestamp? = null,
    val uploadedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val sourceEnum: VideoSource get() = VideoSource.fromRaw(source)
    val permissionEnum: PermissionStatus get() = PermissionStatus.fromRaw(permissionStatus)
    val statusEnum: VideoPipelineStatus get() = VideoPipelineStatus.fromRaw(status)
    val privacyEnum: PrivacyOption get() = PrivacyOption.fromApi(youtubePrivacy)

    val canPublish: Boolean
        get() = ownershipConfirmed &&
            !hasThirdPartyMusic &&
            !hasThirdPartyFootage &&
            permissionEnum != PermissionStatus.RESTRICTED_BLOCKED &&
            statusEnum != VideoPipelineStatus.UPLOADED
}

@Keep
@IgnoreExtraProperties
data class AutomationLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val eventType: String = "",
    val message: String = "",
    val severity: String = LogSeverity.INFO.name,
    val videoTitle: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val severityEnum: LogSeverity get() = LogSeverity.fromRaw(severity)
}

data class YouTubeCategoryOption(
    val id: String,
    val name: String
)

val YOUTUBE_CATEGORIES = listOf(
    YouTubeCategoryOption("22", "People & Blogs"),
    YouTubeCategoryOption("24", "Entertainment"),
    YouTubeCategoryOption("23", "Comedy"),
    YouTubeCategoryOption("28", "Science & Technology"),
    YouTubeCategoryOption("27", "Education"),
    YouTubeCategoryOption("26", "Howto & Style"),
    YouTubeCategoryOption("10", "Music"),
    YouTubeCategoryOption("17", "Sports"),
    YouTubeCategoryOption("20", "Gaming"),
    YouTubeCategoryOption("19", "Travel & Events")
)

data class AiAnalysisReport(
    val topic: String,
    val category: String,
    val language: String,
    val qualityScore: Int,
    val suitability: String,
    val duplicateRisk: String,
    val copyrightRisk: String,
    val audioSummary: String,
    val notes: String
)

data class GeneratedMetadata(
    val title: String,
    val description: String,
    val hashtags: String,
    val keywords: String,
    val category: String
)
