package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ai.GeminiAiRepository
import com.example.core.auth.OAuthCallbackResult
import com.example.core.auth.OAuthConstants
import com.example.core.auth.OAuthSessionHolder
import com.example.core.auth.YouTubeAuthorizationManager
import com.example.core.java.HashtagSanitizer
import com.example.core.java.MediaFormatValidator
import com.example.core.java.YouTubeQuotaCalculator
import com.example.core.network.InMemoryTokenBundle
import com.example.core.network.InMemoryTokenStore
import com.example.core.network.InstagramApiClient
import com.example.core.network.InstagramUserMedia
import com.example.core.network.TokenExchangeService
import com.example.core.network.YouTubeApiClient
import com.example.core.network.YouTubeTrendingShort
import com.example.core.notifications.NotificationHelper
import com.example.core.worker.AutomationWorker
import com.example.data.local.AppPreferences
import com.example.data.local.LocalAppSettings
import com.example.data.local.ReelsFlowDatabase
import com.example.data.local.UploadHistoryEntity
import com.example.data.model.AutomationLog
import com.example.data.model.LogSeverity
import com.example.data.model.PermissionStatus
import com.example.data.model.PrivacyOption
import com.example.data.model.UserProfile
import com.example.data.model.VideoPipelineItem
import com.example.data.model.VideoPipelineStatus
import com.example.data.model.VideoSource
import com.example.data.repository.FirestoreRepository
import com.example.ui.theme.ThemeMode
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "MainViewModel"

data class DashboardStats(
    val discovered: Int = 0,
    val analyzed: Int = 0,
    val approved: Int = 0,
    val uploaded: Int = 0,
    val failed: Int = 0,
    val blocked: Int = 0
)

sealed interface AsyncBannerState {
    data object Idle : AsyncBannerState
    data class Info(val message: String) : AsyncBannerState
    data class Success(val message: String) : AsyncBannerState
    data class Error(val message: String) : AsyncBannerState
}

class MainViewModel(
    application: Application,
    private val currentUserId: String
) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val firestoreRepo by lazy { FirestoreRepository(appContext) }
    private val localDb = ReelsFlowDatabase.getInstance(appContext)
    private val prefs = AppPreferences(appContext)
    val isGuestMode: Boolean
        get() = currentUserId.isBlank() || Firebase.auth.currentUser == null
    private val geminiRepo = GeminiAiRepository()
    private val youTubeApi = YouTubeApiClient()
    private val instagramApi = InstagramApiClient()
    private val tokenService = TokenExchangeService()

    val localSettings: StateFlow<LocalAppSettings> = prefs.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = LocalAppSettings()
    )

    private val _profile = MutableStateFlow<UserProfile?>(null)
    val profile: StateFlow<UserProfile?> = _profile.asStateFlow()

    private val _videos = MutableStateFlow<List<VideoPipelineItem>>(emptyList())
    val videos: StateFlow<List<VideoPipelineItem>> = _videos.asStateFlow()

    private val _logs = MutableStateFlow<List<AutomationLog>>(emptyList())
    val logs: StateFlow<List<AutomationLog>> = _logs.asStateFlow()

    private val _stats = MutableStateFlow(DashboardStats())
    val stats: StateFlow<DashboardStats> = _stats.asStateFlow()

    private val _trendingShorts = MutableStateFlow<List<YouTubeTrendingShort>>(emptyList())
    val trendingShorts: StateFlow<List<YouTubeTrendingShort>> = _trendingShorts.asStateFlow()

    private val _isFetchingTrending = MutableStateFlow(false)
    val isFetchingTrending: StateFlow<Boolean> = _isFetchingTrending.asStateFlow()

    private val _instagramMedia = MutableStateFlow<List<InstagramUserMedia>>(emptyList())
    val instagramMedia: StateFlow<List<InstagramUserMedia>> = _instagramMedia.asStateFlow()

    private val _isFetchingInstagram = MutableStateFlow(false)
    val isFetchingInstagram: StateFlow<Boolean> = _isFetchingInstagram.asStateFlow()

    private val _isAnalyzing = MutableStateFlow(false)
    val isAnalyzing: StateFlow<Boolean> = _isAnalyzing.asStateFlow()

    private val _isGeneratingMeta = MutableStateFlow(false)
    val isGeneratingMeta: StateFlow<Boolean> = _isGeneratingMeta.asStateFlow()

    private val _isUploading = MutableStateFlow(false)
    val isUploading: StateFlow<Boolean> = _isUploading.asStateFlow()

    private val _banner = MutableStateFlow<AsyncBannerState>(AsyncBannerState.Idle)
    val banner: StateFlow<AsyncBannerState> = _banner.asStateFlow()

    private val _selectedVideoId = MutableStateFlow<String?>(null)
    val selectedVideoId: StateFlow<String?> = _selectedVideoId.asStateFlow()

    private var profileJob: Job? = null
    private var videosJob: Job? = null
    private var logsJob: Job? = null

    init {
        startObservingUserData()
    }

    private fun startObservingUserData() {
        val user = Firebase.auth.currentUser
        if (user == null || currentUserId.isBlank()) {
            // Guest / local mode: NEVER touch Firestore when unauthenticated.
            val igToken = InMemoryTokenStore.instagramToken?.takeUnless { it.isExpired }
            val ytToken = InMemoryTokenStore.youTubeToken?.takeUnless { it.isExpired }
            _profile.value = UserProfile(
                userId = "guest",
                email = "",
                displayName = "Guest Creator",
                googleConnected = false,
                youtubeConnected = ytToken != null,
                instagramConnected = igToken != null,
                instagramUsername = igToken?.username,
                instagramTokenExpiryLabel = igToken?.expiryLabel,
                manualApprovalRequired = true,
                defaultPrivacy = "private",
                lastActivityMessage = "Local mode active — sign in with Google anytime to sync."
            )
            return
        }

        viewModelScope.launch {
            firestoreRepo.ensureUserProfile(
                email = user.email.orEmpty(),
                displayName = user.displayName ?: "Creator",
                photoUrl = user.photoUrl?.toString()
            ).onFailure { err ->
                _banner.value = AsyncBannerState.Error(
                    err.localizedMessage ?: "Failed to sync account profile."
                )
            }
        }

        profileJob = viewModelScope.launch {
            firestoreRepo.observeProfile(currentUserId)
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    _banner.value = AsyncBannerState.Error(
                        (fsError ?: error).localizedMessage ?: "Profile sync interrupted."
                    )
                }
                .collect { _profile.value = it }
        }

        videosJob = viewModelScope.launch {
            firestoreRepo.observeVideos(currentUserId)
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    _banner.value = AsyncBannerState.Error(
                        (fsError ?: error).localizedMessage ?: "Video queue sync interrupted."
                    )
                }
                .collect { items ->
                    _videos.value = items
                    _stats.value = computeStats(items)
                    syncRoomCache(items)
                }
        }

        logsJob = viewModelScope.launch {
            firestoreRepo.observeLogs(currentUserId)
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                }
                .collect { _logs.value = it }
        }
    }

    private fun computeStats(items: List<VideoPipelineItem>): DashboardStats {
        return DashboardStats(
            discovered = items.size,
            analyzed = items.count { it.aiTopic.isNotBlank() || it.aiQualityScore > 0L },
            approved = items.count {
                it.statusEnum == VideoPipelineStatus.APPROVED ||
                    it.statusEnum == VideoPipelineStatus.QUEUED ||
                    it.statusEnum == VideoPipelineStatus.UPLOADED
            },
            uploaded = items.count { it.statusEnum == VideoPipelineStatus.UPLOADED },
            failed = items.count { it.statusEnum == VideoPipelineStatus.FAILED },
            blocked = items.count {
                it.statusEnum == VideoPipelineStatus.BLOCKED ||
                    it.permissionEnum == PermissionStatus.RESTRICTED_BLOCKED
            }
        )
    }

    private fun syncRoomCache(items: List<VideoPipelineItem>) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val entities = items.map { item ->
                    UploadHistoryEntity(
                        id = item.id,
                        userId = item.userId,
                        title = item.generatedTitle.ifBlank { item.title },
                        thumbnailUrl = item.thumbnailUrl,
                        localUriString = item.localUriString,
                        youtubeVideoId = item.youtubeVideoId,
                        status = item.status,
                        errorMessage = item.errorMessage,
                        updatedAtEpochMs = item.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                    )
                }
                localDb.uploadHistoryDao().upsertAll(entities)
            } catch (e: Exception) {
                Log.w(TAG, "Room cache sync skipped: ${e.message}")
            }
        }
    }

    fun selectVideo(videoId: String?) {
        _selectedVideoId.value = videoId
    }

    fun clearBanner() {
        _banner.value = AsyncBannerState.Idle
    }

    fun showInfo(message: String) {
        _banner.value = AsyncBannerState.Info(message)
    }

    fun showError(message: String) {
        _banner.value = AsyncBannerState.Error(message)
    }

    // --- Local vs Cloud Storage Helpers (never hit Firestore in Guest mode) ---
    private suspend fun persistProfileFields(fields: Map<String, Any?>): Result<Unit> {
        if (!isGuestMode) return firestoreRepo.updateProfileFields(fields)
        val cur = _profile.value ?: UserProfile(userId = "guest", displayName = "Guest Creator")
        _profile.value = cur.copy(
            youtubeConnected = (fields["youtubeConnected"] as? Boolean) ?: cur.youtubeConnected,
            youtubeChannelId = (fields["youtubeChannelId"] as? String) ?: cur.youtubeChannelId,
            youtubeChannelName = (fields["youtubeChannelName"] as? String) ?: cur.youtubeChannelName,
            youtubeChannelThumb = (fields["youtubeChannelThumb"] as? String) ?: cur.youtubeChannelThumb,
            instagramConnected = (fields["instagramConnected"] as? Boolean) ?: cur.instagramConnected,
            instagramUsername = (fields["instagramUsername"] as? String) ?: cur.instagramUsername,
            instagramTokenExpiryLabel = (fields["instagramTokenExpiryLabel"] as? String) ?: cur.instagramTokenExpiryLabel,
            automationEnabled = (fields["automationEnabled"] as? Boolean) ?: cur.automationEnabled,
            automationPaused = (fields["automationPaused"] as? Boolean) ?: cur.automationPaused,
            manualApprovalRequired = (fields["manualApprovalRequired"] as? Boolean) ?: cur.manualApprovalRequired,
            defaultPrivacy = (fields["defaultPrivacy"] as? String) ?: cur.defaultPrivacy,
            defaultCategoryId = (fields["defaultCategoryId"] as? String) ?: cur.defaultCategoryId
        )
        return Result.success(Unit)
    }

    private suspend fun recordEventLog(
        eventType: String,
        message: String,
        severity: LogSeverity,
        videoTitle: String? = null
    ) {
        if (!isGuestMode) {
            firestoreRepo.appendLog(eventType, message, severity, videoTitle)
            return
        }
        val entry = AutomationLog(
            id = "local_${System.currentTimeMillis()}_${_logs.value.size}",
            userId = "guest",
            eventType = eventType.take(60),
            message = message.take(400),
            severity = severity.name,
            videoTitle = videoTitle?.take(150)
        )
        _logs.value = (listOf(entry) + _logs.value).take(50)
        _profile.value = _profile.value?.copy(lastActivityMessage = message.take(300))
    }

    private suspend fun persistNewVideo(item: VideoPipelineItem): Result<String> {
        if (!isGuestMode) return firestoreRepo.createVideoItem(item)
        val localId = item.id.ifBlank { "local_vid_${System.currentTimeMillis()}" }
        val saved = item.copy(id = localId, userId = "guest")
        val next = listOf(saved) + _videos.value
        _videos.value = next
        _stats.value = computeStats(next)
        syncRoomCache(next)
        return Result.success(localId)
    }

    private suspend fun persistVideoFields(videoId: String, fields: Map<String, Any?>): Result<Unit> {
        if (!isGuestMode) return firestoreRepo.updateVideoFields(videoId, fields)
        val next = _videos.value.map { cur ->
            if (cur.id != videoId) cur else cur.copy(
                status = (fields["status"] as? String) ?: cur.status,
                ownershipConfirmed = (fields["ownershipConfirmed"] as? Boolean) ?: cur.ownershipConfirmed,
                hasThirdPartyMusic = (fields["hasThirdPartyMusic"] as? Boolean) ?: cur.hasThirdPartyMusic,
                hasThirdPartyFootage = (fields["hasThirdPartyFootage"] as? Boolean) ?: cur.hasThirdPartyFootage,
                permissionStatus = (fields["permissionStatus"] as? String) ?: cur.permissionStatus,
                licenseNotes = (fields["licenseNotes"] as? String) ?: cur.licenseNotes,
                aiTopic = (fields["aiTopic"] as? String) ?: cur.aiTopic,
                aiCategory = (fields["aiCategory"] as? String) ?: cur.aiCategory,
                aiLanguage = (fields["aiLanguage"] as? String) ?: cur.aiLanguage,
                aiQualityScore = (fields["aiQualityScore"] as? Number)?.toLong() ?: cur.aiQualityScore,
                aiSuitability = (fields["aiSuitability"] as? String) ?: cur.aiSuitability,
                aiDuplicateRisk = (fields["aiDuplicateRisk"] as? String) ?: cur.aiDuplicateRisk,
                aiCopyrightRisk = (fields["aiCopyrightRisk"] as? String) ?: cur.aiCopyrightRisk,
                aiAudioSummary = (fields["aiAudioSummary"] as? String) ?: cur.aiAudioSummary,
                aiAnalysisNotes = (fields["aiAnalysisNotes"] as? String) ?: cur.aiAnalysisNotes,
                generatedTitle = (fields["generatedTitle"] as? String) ?: cur.generatedTitle,
                generatedDescription = (fields["generatedDescription"] as? String) ?: cur.generatedDescription,
                generatedHashtags = (fields["generatedHashtags"] as? String) ?: cur.generatedHashtags,
                generatedKeywords = (fields["generatedKeywords"] as? String) ?: cur.generatedKeywords,
                generatedCategory = (fields["generatedCategory"] as? String) ?: cur.generatedCategory,
                youtubePrivacy = (fields["youtubePrivacy"] as? String) ?: cur.youtubePrivacy,
                youtubeVideoId = (fields["youtubeVideoId"] as? String) ?: cur.youtubeVideoId,
                uploadProgress = (fields["uploadProgress"] as? Number)?.toLong() ?: cur.uploadProgress,
                errorMessage = (fields["errorMessage"] as? String) ?: cur.errorMessage
            )
        }
        _videos.value = next
        _stats.value = computeStats(next)
        syncRoomCache(next)
        return Result.success(Unit)
    }

    private suspend fun removeVideo(videoId: String): Result<Unit> {
        if (!isGuestMode) return firestoreRepo.deleteVideo(videoId)
        val next = _videos.value.filterNot { it.id == videoId }
        _videos.value = next
        _stats.value = computeStats(next)
        return Result.success(Unit)
    }

    // --- Theme & Preferences ---
    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun updateNotifications(
        discovered: Boolean,
        analysis: Boolean,
        approval: Boolean,
        uploads: Boolean,
        authExpired: Boolean
    ) {
        viewModelScope.launch {
            prefs.updateNotificationPrefs(discovered, analysis, approval, uploads, authExpired)
        }
    }

    fun updateSchedule(minutes: Int, wifiOnly: Boolean) {
        viewModelScope.launch {
            prefs.setScheduleConfig(minutes, wifiOnly)
            if (_profile.value?.automationEnabled == true && _profile.value?.automationPaused == false) {
                AutomationWorker.schedulePeriodic(appContext, minutes, wifiOnly)
            }
            _banner.value = AsyncBannerState.Success("Schedule updated ($minutes min, Wi-Fi only: $wifiOnly).")
        }
    }

    fun saveOAuthClientConfig(youtubeClientId: String, instagramAppId: String, backendBaseUrl: String) {
        viewModelScope.launch {
            if (backendBaseUrl.isNotBlank() && !backendBaseUrl.trim().startsWith("https://")) {
                _banner.value = AsyncBannerState.Error("Backend token exchange URL must use HTTPS.")
                return@launch
            }
            prefs.saveOAuthConfig(youtubeClientId, instagramAppId, backendBaseUrl)
            _banner.value = AsyncBannerState.Success("OAuth configuration saved securely.")
        }
    }

    fun updateDefaultUploadPrefs(privacy: PrivacyOption, categoryId: String, manualApproval: Boolean) {
        viewModelScope.launch {
            persistProfileFields(
                mapOf(
                    "defaultPrivacy" to privacy.apiValue,
                    "defaultCategoryId" to categoryId,
                    "manualApprovalRequired" to manualApproval
                )
            ).onSuccess {
                _banner.value = AsyncBannerState.Success("Default upload settings saved.")
            }.onFailure { err ->
                _banner.value = AsyncBannerState.Error(err.localizedMessage ?: "Failed to save defaults.")
            }
        }
    }

    fun setRegionalFilter(enabled: Boolean, label: String) {
        viewModelScope.launch { prefs.setRegionalFilter(enabled, label) }
    }

    // --- OAuth Callback Handling ---
    fun handleOAuthCallback(callback: OAuthCallbackResult) {
        viewModelScope.launch {
            if (!callback.error.isNullOrBlank()) {
                val baseMsg = "${callback.provider.replaceFirstChar { it.uppercase() }} authorization denied: ${callback.errorDescription ?: callback.error}"
                val msg = if (callback.provider == "youtube" && callback.error.equals("access_denied", ignoreCase = true)) {
                    "$baseMsg. In Google Cloud Console (gen-lang-client-0578789862 → OAuth consent screen → Audience), add this Gmail to Test users or Publish & verify the app for all Gmail accounts."
                } else {
                    baseMsg
                }
                _banner.value = AsyncBannerState.Error(msg)
                recordEventLog("OAUTH_DENIED", msg, LogSeverity.WARNING)
                return@launch
            }
            val code = callback.code?.trim()?.removeSuffix("#_")
            if (code.isNullOrBlank()) {
                _banner.value = AsyncBannerState.Error("OAuth callback did not contain an authorization code.")
                return@launch
            }
            val session = OAuthSessionHolder.consumeIfStateMatches(callback.provider, callback.state)
            if (session == null) {
                _banner.value = AsyncBannerState.Error("OAuth security check failed (state mismatch or expired session). Please retry.")
                return@launch
            }

            if (callback.provider == "youtube") {
                _banner.value = AsyncBannerState.Info("Exchanging YouTube authorization code...")
                tokenService.exchangeYouTubeCodeWithPkce(code, session)
                    .onSuccess { tokenBundle ->
                        completeYouTubeConnection(tokenBundle.accessToken)
                    }
                    .onFailure { err ->
                        _banner.value = AsyncBannerState.Error(err.localizedMessage ?: "YouTube OAuth token exchange failed.")
                    }
            } else if (callback.provider == "instagram") {
                val backendUrl = localSettings.value.oauthBackendBaseUrl
                tokenService.exchangeInstagramCodeViaBackend(
                    backendBaseUrl = backendUrl,
                    code = code,
                    redirectUri = session.redirectUri,
                    state = session.state
                ).onSuccess { bundle ->
                    val resolvedUsername = if (bundle.username.isNullOrBlank()) {
                        instagramApi.fetchProfile(bundle.accessToken).getOrNull()?.username
                            ?: "Authorized Account"
                    } else {
                        bundle.username
                    }
                    persistProfileFields(
                        mapOf(
                            "instagramConnected" to true,
                            "instagramUsername" to resolvedUsername,
                            "instagramTokenExpiryLabel" to (bundle.expiryLabel ?: "Managed by backend")
                        )
                    )
                    recordEventLog(
                        "INSTAGRAM_CONNECTED",
                        "Connected Instagram via official Meta OAuth (@$resolvedUsername).",
                        LogSeverity.SUCCESS
                    )
                    _banner.value = AsyncBannerState.Success("Instagram connected (@$resolvedUsername).")
                    fetchMyInstagramReels()
                }.onFailure { err ->
                    _banner.value = AsyncBannerState.Error(err.localizedMessage ?: "Instagram token exchange failed.")
                }
            }
        }
    }

    fun onYouTubeAccessTokenGranted(tokenBundle: InMemoryTokenBundle) {
        viewModelScope.launch {
            InMemoryTokenStore.youTubeToken = tokenBundle
            completeYouTubeConnection(tokenBundle.accessToken)
        }
    }

    private suspend fun completeYouTubeConnection(accessToken: String) {
        _banner.value = AsyncBannerState.Info("Reading YouTube channel info...")
        youTubeApi.fetchMyChannel(accessToken)
            .onSuccess { channel ->
                prefs.addQuotaUsage(YouTubeQuotaCalculator.COST_CHANNELS_LIST)
                persistProfileFields(
                    mapOf(
                        "youtubeConnected" to true,
                        "youtubeChannelId" to channel.id,
                        "youtubeChannelName" to channel.title,
                        "youtubeChannelThumb" to channel.thumbnailUrl
                    )
                )
                recordEventLog(
                    "YOUTUBE_CONNECTED",
                    "Connected YouTube channel: ${channel.title} (${channel.id})",
                    LogSeverity.SUCCESS
                )
                _banner.value = AsyncBannerState.Success("YouTube connected: ${channel.title}")
            }
            .onFailure { err ->
                _banner.value = AsyncBannerState.Error(
                    err.localizedMessage ?: "Failed to read YouTube channel info."
                )
            }
    }

    fun disconnectYouTube() {
        viewModelScope.launch {
            YouTubeAuthorizationManager.clearCachedToken(appContext)
            _trendingShorts.value = emptyList()
            persistProfileFields(
                mapOf(
                    "youtubeConnected" to false,
                    "youtubeChannelId" to "",
                    "youtubeChannelName" to "",
                    "youtubeChannelThumb" to ""
                )
            )
            recordEventLog("YOUTUBE_DISCONNECTED", "Disconnected YouTube channel.", LogSeverity.INFO)
            _banner.value = AsyncBannerState.Info("YouTube channel disconnected.")
        }
    }

    fun disconnectInstagram() {
        viewModelScope.launch {
            val currentToken = InMemoryTokenStore.instagramToken?.accessToken
            val backendUrl = localSettings.value.oauthBackendBaseUrl
            tokenService.revokeInstagramTokenViaBackend(backendUrl, currentToken)
            InMemoryTokenStore.instagramToken = null
            _instagramMedia.value = emptyList()
            persistProfileFields(
                mapOf(
                    "instagramConnected" to false,
                    "instagramUsername" to "",
                    "instagramTokenExpiryLabel" to ""
                )
            )
            recordEventLog("INSTAGRAM_DISCONNECTED", "Disconnected Instagram account.", LogSeverity.INFO)
            _banner.value = AsyncBannerState.Info("Instagram disconnected.")
        }
    }

    // --- Automation Controls ---
    fun setAutomationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val s = localSettings.value
            if (enabled) {
                AutomationWorker.schedulePeriodic(appContext, s.scheduleIntervalMinutes, s.wifiOnlyUpload)
                persistProfileFields(
                    mapOf("automationEnabled" to true, "automationPaused" to false)
                )
                recordEventLog(
                    "AUTOMATION_STARTED",
                    "Automation started (every ${s.scheduleIntervalMinutes} min). Manual ownership approval remains enforced.",
                    LogSeverity.SUCCESS
                )
                _banner.value = AsyncBannerState.Success("Automation scheduled.")
            } else {
                AutomationWorker.cancelPeriodic(appContext)
                persistProfileFields(
                    mapOf("automationEnabled" to false, "automationPaused" to false)
                )
                recordEventLog("AUTOMATION_STOPPED", "Automation stopped.", LogSeverity.INFO)
                if (s.notifyUploads) {
                    NotificationHelper.postNotification(
                        appContext,
                        NotificationHelper.CHANNEL_AUTOMATION,
                        4002,
                        "Automation Stopped",
                        "Scheduled background checks have been stopped."
                    )
                }
                _banner.value = AsyncBannerState.Info("Automation stopped.")
            }
        }
    }

    fun toggleAutomationPause() {
        viewModelScope.launch {
            val currentlyPaused = _profile.value?.automationPaused ?: false
            val newPaused = !currentlyPaused
            if (newPaused) {
                AutomationWorker.cancelPeriodic(appContext)
            } else {
                val s = localSettings.value
                AutomationWorker.schedulePeriodic(appContext, s.scheduleIntervalMinutes, s.wifiOnlyUpload)
            }
            persistProfileFields(mapOf("automationPaused" to newPaused))
            val msg = if (newPaused) "Automation paused." else "Automation resumed."
            recordEventLog(if (newPaused) "AUTOMATION_PAUSED" else "AUTOMATION_RESUMED", msg, LogSeverity.INFO)
            _banner.value = AsyncBannerState.Info(msg)
        }
    }

    // --- Discovery & Video Import ---
    fun fetchYouTubeTrending(categoryId: String? = null) {
        val token = InMemoryTokenStore.youTubeToken
        if (token == null || token.isExpired) {
            _banner.value = AsyncBannerState.Error(
                "Connect your YouTube channel via OAuth first to query live YouTube trending data."
            )
            return
        }
        viewModelScope.launch {
            _isFetchingTrending.value = true
            val region = if (localSettings.value.regionalFilterEnabled) "IN" else "US"
            youTubeApi.fetchTrendingShorts(token.accessToken, regionCode = region, categoryId = categoryId)
                .onSuccess { list ->
                    prefs.addQuotaUsage(YouTubeQuotaCalculator.COST_VIDEOS_LIST)
                    _trendingShorts.value = list
                    recordEventLog(
                        "DISCOVERY_YOUTUBE",
                        "Fetched ${list.size} trending videos from YouTube Data API v3 ($region).",
                        LogSeverity.INFO
                    )
                    if (localSettings.value.notifyDiscovered && list.isNotEmpty()) {
                        NotificationHelper.postNotification(
                            appContext,
                            NotificationHelper.CHANNEL_AUTOMATION,
                            4010,
                            "Trending Videos Discovered",
                            "Loaded ${list.size} videos from YouTube Data API v3."
                        )
                    }
                }
                .onFailure { err ->
                    _banner.value = AsyncBannerState.Error(err.localizedMessage ?: "Failed to load YouTube trending feed.")
                    if (err.localizedMessage?.contains("expired", ignoreCase = true) == true &&
                        localSettings.value.notifyAuthExpired
                    ) {
                        NotificationHelper.postNotification(
                            appContext,
                            NotificationHelper.CHANNEL_AUTOMATION,
                            4019,
                            "Authentication Expired",
                            "Please reconnect your YouTube channel."
                        )
                    }
                }
            _isFetchingTrending.value = false
        }
    }

    fun saveTrendingToPipeline(short: YouTubeTrendingShort) {
        viewModelScope.launch {
            val defaultPrivacy = _profile.value?.defaultPrivacy ?: "private"
            val item = VideoPipelineItem(
                userId = currentUserId,
                title = short.title.take(150),
                source = VideoSource.YOUTUBE_TRENDING.name,
                creatorName = short.channelTitle.take(120),
                originalUrl = "https://youtube.com/shorts/${short.videoId}",
                thumbnailUrl = short.thumbnailUrl,
                category = short.categoryId,
                language = short.language.take(40),
                durationSeconds = short.durationSeconds.coerceIn(0L, 3600L),
                viewCount = short.viewCount,
                likeCount = short.likeCount,
                permissionStatus = PermissionStatus.UNVERIFIED.name,
                ownershipConfirmed = false,
                status = VideoPipelineStatus.DISCOVERED.name,
                youtubePrivacy = defaultPrivacy
            )
            persistNewVideo(item)
                .onSuccess { id ->
                    recordEventLog("VIDEO_SAVED", "Saved for review: ${short.title}", LogSeverity.INFO, short.title)
                    _selectedVideoId.value = id
                    _banner.value = AsyncBannerState.Success("Added to pipeline. Confirm rights before publishing.")
                }
                .onFailure { err ->
                    _banner.value = AsyncBannerState.Error(err.localizedMessage ?: "Failed to save video.")
                }
        }
    }

    fun fetchMyInstagramReels() {
        val currentToken = InMemoryTokenStore.instagramToken
        if (currentToken == null) {
            _banner.value = AsyncBannerState.Error(
                "Connect Instagram via official Meta OAuth first to load your Reels."
            )
            return
        }
        viewModelScope.launch {
            _isFetchingInstagram.value = true
            var activeToken = currentToken
            if (activeToken.isExpired) {
                val refreshed = tokenService.refreshInstagramTokenViaBackend(
                    backendBaseUrl = localSettings.value.oauthBackendBaseUrl,
                    currentAccessToken = activeToken.accessToken,
                    existingUsername = activeToken.username ?: _profile.value?.instagramUsername
                )
                if (refreshed.isSuccess) {
                    activeToken = refreshed.getOrThrow()
                    persistProfileFields(
                        mapOf("instagramTokenExpiryLabel" to (activeToken.expiryLabel ?: "Refreshed"))
                    )
                    recordEventLog(
                        "INSTAGRAM_REFRESHED",
                        "Refreshed Instagram OAuth session via HTTPS backend.",
                        LogSeverity.INFO
                    )
                } else {
                    InMemoryTokenStore.instagramToken = null
                    _banner.value = AsyncBannerState.Error(
                        "Instagram session expired. Please reconnect via official Meta OAuth."
                    )
                    if (localSettings.value.notifyAuthExpired) {
                        NotificationHelper.postNotification(
                            appContext,
                            NotificationHelper.CHANNEL_AUTOMATION,
                            4025,
                            "Instagram Session Expired",
                            "Please reconnect Instagram via official Meta OAuth."
                        )
                    }
                    _isFetchingInstagram.value = false
                    return@launch
                }
            }

            instagramApi.fetchMyVideosAndReels(activeToken.accessToken)
                .onSuccess { list ->
                    _instagramMedia.value = list
                    recordEventLog(
                        "DISCOVERY_INSTAGRAM",
                        "Loaded ${list.size} Reels/videos from your authorized Instagram account.",
                        LogSeverity.INFO
                    )
                    if (list.isEmpty()) {
                        _banner.value = AsyncBannerState.Info("No Reels or videos found on your connected Instagram account.")
                    }
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: "Failed to load your Instagram Reels."
                    if (msg.contains("expired", ignoreCase = true)) {
                        val retryRefresh = tokenService.refreshInstagramTokenViaBackend(
                            backendBaseUrl = localSettings.value.oauthBackendBaseUrl,
                            currentAccessToken = activeToken.accessToken,
                            existingUsername = activeToken.username ?: _profile.value?.instagramUsername
                        )
                        if (retryRefresh.isSuccess) {
                            val fresh = retryRefresh.getOrThrow()
                            persistProfileFields(
                                mapOf("instagramTokenExpiryLabel" to (fresh.expiryLabel ?: "Refreshed"))
                            )
                            instagramApi.fetchMyVideosAndReels(fresh.accessToken)
                                .onSuccess { list -> _instagramMedia.value = list }
                                .onFailure { retryErr ->
                                    _banner.value = AsyncBannerState.Error(retryErr.localizedMessage ?: msg)
                                }
                            _isFetchingInstagram.value = false
                            return@launch
                        }
                        InMemoryTokenStore.instagramToken = null
                        if (localSettings.value.notifyAuthExpired) {
                            NotificationHelper.postNotification(
                                appContext,
                                NotificationHelper.CHANNEL_AUTOMATION,
                                4025,
                                "Instagram Session Expired",
                                "Please reconnect Instagram via official Meta OAuth."
                            )
                        }
                    }
                    _banner.value = AsyncBannerState.Error(msg)
                }
            _isFetchingInstagram.value = false
        }
    }

    fun saveInstagramReelToPipeline(media: InstagramUserMedia) {
        viewModelScope.launch {
            val handle = _profile.value?.instagramUsername?.ifBlank { "me" } ?: "me"
            val title = media.caption.lineSequence().firstOrNull()?.trim()
                ?.ifBlank { "Instagram Reel" }?.take(150) ?: "Instagram Reel"
            val item = VideoPipelineItem(
                userId = currentUserId,
                title = title,
                source = VideoSource.INSTAGRAM_OFFICIAL.name,
                creatorName = "@$handle".take(120),
                originalUrl = media.permalink,
                thumbnailUrl = media.thumbnailUrl,
                category = "Entertainment",
                language = "English",
                permissionStatus = PermissionStatus.OWNED_CONFIRMED.name,
                ownershipConfirmed = true,
                licenseNotes = "Imported from user's own authorized Instagram account via official Meta Graph API.",
                status = VideoPipelineStatus.DISCOVERED.name,
                youtubePrivacy = _profile.value?.defaultPrivacy ?: "private"
            )
            persistNewVideo(item)
                .onSuccess { id ->
                    recordEventLog(
                        "INSTAGRAM_REEL_SAVED",
                        "Imported own Instagram Reel: $title",
                        LogSeverity.SUCCESS,
                        title
                    )
                    _selectedVideoId.value = id
                    _banner.value = AsyncBannerState.Success("Added your Instagram Reel to pipeline. Attach the video file to upload.")
                }
                .onFailure { err ->
                    _banner.value = AsyncBannerState.Error(err.localizedMessage ?: "Failed to save Instagram Reel.")
                }
        }
    }

    fun importLocalVideoUri(uri: Uri, source: VideoSource, customTitle: String? = null) {
        viewModelScope.launch {
            try {
                try {
                    appContext.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                    // Photo Picker URIs may be temporary grant-only; valid for immediate upload
                }

                val meta = withContext(Dispatchers.IO) { readVideoMetadata(uri) }
                val validation = MediaFormatValidator.validate(
                    meta.mimeType,
                    meta.sizeBytes,
                    meta.durationSeconds.toInt(),
                    meta.width,
                    meta.height
                )
                if (!validation.isAcceptable) {
                    _banner.value = AsyncBannerState.Error(validation.message)
                    return@launch
                }

                val title = (customTitle?.takeIf { it.isNotBlank() } ?: meta.displayName)
                    .substringBeforeLast(".")
                    .ifBlank { "Imported Short" }
                    .take(150)

                val item = VideoPipelineItem(
                    userId = currentUserId,
                    title = title,
                    source = source.name,
                    creatorName = _profile.value?.displayName ?: "You",
                    localUriString = uri.toString(),
                    category = "Entertainment",
                    language = "English",
                    durationSeconds = meta.durationSeconds.coerceIn(0L, 3600L),
                    permissionStatus = PermissionStatus.OWNED_CONFIRMED.name,
                    ownershipConfirmed = true,
                    licenseNotes = "Imported directly from user device.",
                    status = VideoPipelineStatus.DISCOVERED.name,
                    youtubePrivacy = _profile.value?.defaultPrivacy ?: "private",
                    errorMessage = if (validation.hasWarning) validation.message else ""
                )
                persistNewVideo(item)
                    .onSuccess { id ->
                        recordEventLog("VIDEO_IMPORTED", "Imported local video: $title", LogSeverity.SUCCESS, title)
                        _selectedVideoId.value = id
                        _banner.value = if (validation.hasWarning) {
                            AsyncBannerState.Info("Imported with note: ${validation.message}")
                        } else {
                            AsyncBannerState.Success("Video imported and ready for AI analysis.")
                        }
                    }
                    .onFailure { err ->
                        _banner.value = AsyncBannerState.Error(err.localizedMessage ?: "Failed to save imported video.")
                    }
            } catch (e: Exception) {
                _banner.value = AsyncBannerState.Error(e.localizedMessage ?: "Unable to read selected video.")
            }
        }
    }

    fun addManualAuthorizedEntry(title: String, creator: String, url: String, category: String, language: String, licenseNotes: String) {
        viewModelScope.launch {
            val cleanTitle = title.trim()
            if (cleanTitle.isEmpty()) {
                _banner.value = AsyncBannerState.Error("Please enter a video title.")
                return@launch
            }
            val cleanUrl = url.trim().let { u ->
                if (u.isEmpty() || u.startsWith("https://")) u else ""
            }
            if (url.isNotBlank() && cleanUrl.isEmpty()) {
                _banner.value = AsyncBannerState.Error("Only HTTPS links are allowed for authorized sources.")
                return@launch
            }
            val item = VideoPipelineItem(
                userId = currentUserId,
                title = cleanTitle.take(150),
                source = VideoSource.MANUAL_URL.name,
                creatorName = creator.trim().ifBlank { "Creator" }.take(120),
                originalUrl = cleanUrl.ifBlank { null },
                category = category.ifBlank { "Entertainment" }.take(60),
                language = language.ifBlank { "English" }.take(40),
                permissionStatus = PermissionStatus.UNVERIFIED.name,
                ownershipConfirmed = false,
                licenseNotes = licenseNotes.trim().take(500),
                status = VideoPipelineStatus.DISCOVERED.name,
                youtubePrivacy = _profile.value?.defaultPrivacy ?: "private"
            )
            persistNewVideo(item)
                .onSuccess { id ->
                    recordEventLog("MANUAL_ADDED", "Added authorized entry: $cleanTitle", LogSeverity.INFO, cleanTitle)
                    _selectedVideoId.value = id
                    _banner.value = AsyncBannerState.Success("Entry added. Run AI analysis or verify permissions.")
                }
                .onFailure { err ->
                    _banner.value = AsyncBannerState.Error(err.localizedMessage ?: "Failed to save video entry.")
                }
        }
    }

    // --- Gemini AI Analysis ---
    fun analyzeVideoWithAi(item: VideoPipelineItem) {
        if (item.statusEnum == VideoPipelineStatus.UPLOADED) return
        viewModelScope.launch {
            _isAnalyzing.value = true
            _banner.value = AsyncBannerState.Info("Analyzing with Gemini AI...")
            persistVideoFields(item.id, mapOf("status" to VideoPipelineStatus.ANALYZING.name))

            val thumbBitmap = withContext(Dispatchers.IO) { extractFrameBitmap(item.localUriString) }
            geminiRepo.analyzeVideo(item, thumbBitmap)
                .onSuccess { report ->
                    val nextStatus = when {
                        item.permissionEnum == PermissionStatus.RESTRICTED_BLOCKED ||
                            item.hasThirdPartyMusic ||
                            item.hasThirdPartyFootage -> VideoPipelineStatus.BLOCKED.name
                        else -> VideoPipelineStatus.ANALYZED.name
                    }
                    persistVideoFields(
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
                    recordEventLog(
                        "AI_ANALYZED",
                        "AI analysis completed (${report.qualityScore}/100): ${item.title}",
                        LogSeverity.SUCCESS,
                        item.title
                    )
                    if (localSettings.value.notifyAnalysisComplete) {
                        NotificationHelper.postNotification(
                            appContext,
                            NotificationHelper.CHANNEL_AUTOMATION,
                            4020,
                            "AI Analysis Completed",
                            "${item.title} — Quality ${report.qualityScore}/100. Review copyright status."
                        )
                    }
                    _banner.value = AsyncBannerState.Success("AI analysis complete. Verify rights before publishing.")
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: "Gemini AI analysis failed."
                    persistVideoFields(
                        item.id,
                        mapOf(
                            "status" to VideoPipelineStatus.FAILED.name,
                            "errorMessage" to msg.take(600)
                        )
                    )
                    recordEventLog("AI_ERROR", msg, LogSeverity.ERROR, item.title)
                    _banner.value = AsyncBannerState.Error(msg)
                }
            _isAnalyzing.value = false
        }
    }

    // --- Copyright & Permission Verification ---
    fun updateRightsVerification(
        item: VideoPipelineItem,
        ownershipConfirmed: Boolean,
        hasThirdPartyMusic: Boolean,
        hasThirdPartyFootage: Boolean,
        permissionStatus: PermissionStatus,
        licenseNotes: String
    ) {
        if (item.statusEnum == VideoPipelineStatus.UPLOADED) return
        viewModelScope.launch {
            val blocked = hasThirdPartyMusic ||
                hasThirdPartyFootage ||
                permissionStatus == PermissionStatus.RESTRICTED_BLOCKED ||
                !ownershipConfirmed
            val nextStatus = if (blocked) {
                VideoPipelineStatus.BLOCKED.name
            } else {
                VideoPipelineStatus.APPROVED.name
            }
            val effectivePerm = when {
                hasThirdPartyMusic || hasThirdPartyFootage -> PermissionStatus.RESTRICTED_BLOCKED.name
                else -> permissionStatus.name
            }
            persistVideoFields(
                item.id,
                mapOf(
                    "ownershipConfirmed" to ownershipConfirmed,
                    "hasThirdPartyMusic" to hasThirdPartyMusic,
                    "hasThirdPartyFootage" to hasThirdPartyFootage,
                    "permissionStatus" to effectivePerm,
                    "licenseNotes" to licenseNotes.take(500),
                    "status" to nextStatus
                )
            ).onSuccess {
                val msg = if (blocked) {
                    "Video blocked until rights/music concerns are cleared."
                } else {
                    "Ownership verified and approved for publishing."
                }
                recordEventLog(
                    if (blocked) "RIGHTS_BLOCKED" else "RIGHTS_APPROVED",
                    msg,
                    if (blocked) LogSeverity.WARNING else LogSeverity.SUCCESS,
                    item.title
                )
                _banner.value = if (blocked) AsyncBannerState.Info(msg) else AsyncBannerState.Success(msg)
            }.onFailure { err ->
                _banner.value = AsyncBannerState.Error(err.localizedMessage ?: "Failed to update verification status.")
            }
        }
    }

    // --- Gemini Metadata Generator ---
    fun generateMetadataWithAi(item: VideoPipelineItem) {
        if (item.statusEnum == VideoPipelineStatus.UPLOADED) return
        viewModelScope.launch {
            _isGeneratingMeta.value = true
            _banner.value = AsyncBannerState.Info("Generating YouTube Shorts metadata...")
            geminiRepo.generateMetadata(item)
                .onSuccess { meta ->
                    persistVideoFields(
                        item.id,
                        mapOf(
                            "generatedTitle" to meta.title,
                            "generatedDescription" to meta.description,
                            "generatedHashtags" to meta.hashtags,
                            "generatedKeywords" to meta.keywords,
                            "generatedCategory" to meta.category
                        )
                    )
                    recordEventLog(
                        "METADATA_GENERATED",
                        "Generated title, description & hashtags for ${item.title}",
                        LogSeverity.SUCCESS,
                        item.title
                    )
                    _banner.value = AsyncBannerState.Success("AI metadata generated and sanitized.")
                }
                .onFailure { err ->
                    _banner.value = AsyncBannerState.Error(err.localizedMessage ?: "Metadata generation failed.")
                }
            _isGeneratingMeta.value = false
        }
    }

    fun regenerateMetadataField(item: VideoPipelineItem, field: String) {
        if (item.statusEnum == VideoPipelineStatus.UPLOADED) return
        viewModelScope.launch {
            _isGeneratingMeta.value = true
            geminiRepo.regenerateSingleField(item, field)
                .onSuccess { value ->
                    val key = when (field) {
                        "title" -> "generatedTitle"
                        "description" -> "generatedDescription"
                        else -> "generatedHashtags"
                    }
                    persistVideoFields(item.id, mapOf(key to value))
                    _banner.value = AsyncBannerState.Success("Regenerated $field.")
                }
                .onFailure { err ->
                    _banner.value = AsyncBannerState.Error(err.localizedMessage ?: "Failed to regenerate $field.")
                }
            _isGeneratingMeta.value = false
        }
    }

    fun saveManualMetadata(
        item: VideoPipelineItem,
        title: String,
        description: String,
        hashtags: String,
        keywords: String,
        privacy: PrivacyOption
    ) {
        if (item.statusEnum == VideoPipelineStatus.UPLOADED) return
        viewModelScope.launch {
            persistVideoFields(
                item.id,
                mapOf(
                    "generatedTitle" to HashtagSanitizer.sanitizeTitle(title),
                    "generatedDescription" to description.take(2000),
                    "generatedHashtags" to HashtagSanitizer.sanitizeHashtags(hashtags),
                    "generatedKeywords" to keywords.take(500),
                    "youtubePrivacy" to privacy.apiValue
                )
            ).onSuccess {
                _banner.value = AsyncBannerState.Success("Metadata saved.")
            }.onFailure { err ->
                _banner.value = AsyncBannerState.Error(err.localizedMessage ?: "Failed to save metadata.")
            }
        }
    }

    // --- Real YouTube Shorts Upload ---
    fun uploadToYouTubeShorts(item: VideoPipelineItem) {
        if (!item.canPublish) {
            _banner.value = AsyncBannerState.Error(
                "Upload blocked: confirm ownership and ensure no third-party music/footage flags remain."
            )
            return
        }
        val uriStr = item.localUriString
        if (uriStr.isNullOrBlank()) {
            _banner.value = AsyncBannerState.Error(
                "Attach an authorized local video file from your device before uploading. We never download third-party reels."
            )
            return
        }
        val token = InMemoryTokenStore.youTubeToken
        if (token == null || token.isExpired) {
            _banner.value = AsyncBannerState.Error(
                "YouTube upload authorization is missing or expired. Reconnect your YouTube channel with the youtube.upload scope."
            )
            return
        }

        viewModelScope.launch {
            _isUploading.value = true
            persistVideoFields(
                item.id,
                mapOf(
                    "status" to VideoPipelineStatus.UPLOADING.name,
                    "uploadProgress" to 0L,
                    "errorMessage" to ""
                )
            )
            NotificationHelper.postNotification(
                appContext,
                NotificationHelper.CHANNEL_UPLOADS,
                4050,
                "Upload Started",
                "Uploading ${item.generatedTitle.ifBlank { item.title }} to YouTube Shorts..."
            )

            youTubeApi.uploadShortResumable(
                context = appContext,
                accessToken = token.accessToken,
                item = item,
                videoUri = Uri.parse(uriStr),
                onProgress = { pct ->
                    viewModelScope.launch {
                        persistVideoFields(
                            item.id,
                            mapOf("uploadProgress" to pct.toLong())
                        )
                    }
                }
            ).onSuccess { result ->
                prefs.addQuotaUsage(YouTubeQuotaCalculator.COST_VIDEO_UPLOAD)
                persistVideoFields(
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
                recordEventLog(
                    "UPLOAD_CONFIRMED",
                    "Published to YouTube Shorts (ID: ${result.videoId})",
                    LogSeverity.SUCCESS,
                    result.title
                )
                NotificationHelper.postNotification(
                    appContext,
                    NotificationHelper.CHANNEL_UPLOADS,
                    4051,
                    "YouTube Short Published",
                    "${result.title} is live (${result.privacyStatus}). ID: ${result.videoId}"
                )
                _banner.value = AsyncBannerState.Success("Confirmed upload! Video ID: ${result.videoId}")
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "YouTube upload failed."
                persistVideoFields(
                    item.id,
                    mapOf(
                        "status" to VideoPipelineStatus.FAILED.name,
                        "errorMessage" to msg.take(600)
                    )
                )
                recordEventLog("UPLOAD_FAILED", msg, LogSeverity.ERROR, item.title)
                NotificationHelper.postNotification(
                    appContext,
                    NotificationHelper.CHANNEL_UPLOADS,
                    4052,
                    "Upload Failed",
                    msg
                )
                _banner.value = AsyncBannerState.Error(msg)
            }
            _isUploading.value = false
        }
    }

    fun deleteVideoItem(item: VideoPipelineItem) {
        viewModelScope.launch {
            removeVideo(item.id)
                .onSuccess {
                    if (_selectedVideoId.value == item.id) _selectedVideoId.value = null
                    _banner.value = AsyncBannerState.Info("Removed from pipeline.")
                }
                .onFailure { err ->
                    _banner.value = AsyncBannerState.Error(err.localizedMessage ?: "Failed to delete record.")
                }
        }
    }

    fun deleteAccountData(onComplete: () -> Unit) {
        if (isGuestMode) {
            onComplete()
            return
        }
        viewModelScope.launch {
            AutomationWorker.cancelPeriodic(appContext)
            InMemoryTokenStore.clearAll()
            firestoreRepo.deleteAllUserData()
                .onSuccess {
                    withContext(Dispatchers.IO) {
                        localDb.uploadHistoryDao().clearForUser(currentUserId)
                    }
                    _banner.value = AsyncBannerState.Success("All cloud and local account data deleted.")
                    onComplete()
                }
                .onFailure { err ->
                    _banner.value = AsyncBannerState.Error(err.localizedMessage ?: "Could not delete all data.")
                }
        }
    }

    fun prepareSignOut() {
        profileJob?.cancel()
        videosJob?.cancel()
        logsJob?.cancel()
        _trendingShorts.value = emptyList()
        if (!isGuestMode) {
            _instagramMedia.value = emptyList()
            AutomationWorker.cancelPeriodic(appContext)
            InMemoryTokenStore.clearAll()
        }
    }

    private data class LocalVideoMeta(
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val durationSeconds: Long,
        val width: Int,
        val height: Int
    )

    private fun readVideoMetadata(uri: Uri): LocalVideoMeta {
        val resolver = appContext.contentResolver
        var displayName = "imported_video.mp4"
        var sizeBytes = 0L
        val mimeType = resolver.getType(uri) ?: "video/mp4"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                    if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
                }
            }
        var durationSec = 0L
        var width = 0
        var height = 0
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(appContext, uri)
            durationSec = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L) / 1000L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
        } catch (_: Exception) {
            // Best-effort metadata read
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
        return LocalVideoMeta(displayName, mimeType, sizeBytes, durationSec, width, height)
    }

    private fun extractFrameBitmap(uriString: String?): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        val uri = Uri.parse(uriString)
        return try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(appContext, uri)
            val rawFrame = retriever.getFrameAtTime(1_000_000L)
            retriever.release()
            rawFrame?.let {
                val maxDim = 512
                val scale = minOf(maxDim.toFloat() / it.width, maxDim.toFloat() / it.height, 1f)
                if (scale < 1f) {
                    Bitmap.createScaledBitmap(it, (it.width * scale).toInt(), (it.height * scale).toInt(), true)
                } else it
            }
        } catch (_: Exception) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val src = ImageDecoder.createSource(appContext.contentResolver, uri)
                    ImageDecoder.decodeBitmap(src)
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(appContext.contentResolver, uri)
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
