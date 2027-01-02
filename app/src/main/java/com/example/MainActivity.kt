package com.example

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.auth.OAuthBrowserManager
import com.example.core.auth.OAuthCallbackResult
import com.example.core.auth.YouTubeAuthLaunchResult
import com.example.core.auth.YouTubeAuthorizationManager
import com.example.core.auth.findActivity
import com.example.core.auth.onGoogleSignInClicked
import com.example.core.auth.signOutFromGoogle
import com.example.core.firebase.FirebaseConfigGuard
import com.example.core.firebase.configureAppCheck
import com.example.core.network.InMemoryTokenStore
import com.example.core.notifications.NotificationHelper
import com.example.data.local.AppPreferences
import com.example.data.local.LocalAppSettings
import com.example.ui.components.GlassBackdrop
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.FirebaseSetupRequiredScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.PipelineDetailScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.ReelsFlowTheme
import com.example.ui.viewmodel.AsyncBannerState
import com.example.ui.viewmodel.MainViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

enum class AppTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    DASHBOARD("dashboard", "Dashboard", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    DISCOVER("discover", "Discover", Icons.Rounded.TravelExplore, Icons.Outlined.TravelExplore),
    HISTORY("history", "History", Icons.Rounded.History, Icons.Outlined.History),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

class MainActivity : ComponentActivity() {

    private val pendingOAuthCallback = MutableStateFlow<OAuthCallbackResult?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Verify real Firebase config before initializing App Check or accessing Firebase.auth
        val firebaseStatus = FirebaseConfigGuard.checkStatus(this)
        if (firebaseStatus.firebaseInitialized) {
            configureAppCheck(this, intent)
        }
        InMemoryTokenStore.init(applicationContext)
        NotificationHelper.ensureChannels(this)
        handleIncomingOAuthIntent(intent)

        enableEdgeToEdge()

        setContent {
            val prefs = remember { AppPreferences(applicationContext) }
            val localSettings by prefs.settingsFlow.collectAsStateWithLifecycle(
                initialValue = LocalAppSettings()
            )
            val oauthCallback by pendingOAuthCallback.collectAsStateWithLifecycle()

            ReelsFlowTheme(themeMode = localSettings.themeMode) {
                if (!firebaseStatus.isReady) {
                    FirebaseSetupRequiredScreen(status = firebaseStatus)
                } else {
                    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
                    var continueAsGuest by remember { mutableStateOf(false) }
                    var skipAutoPromptOnce by remember { mutableStateOf(false) }
                    DisposableEffect(Unit) {
                        val listener = FirebaseAuth.AuthStateListener { auth ->
                            currentUser = auth.currentUser
                            if (auth.currentUser != null) {
                                continueAsGuest = false
                                skipAutoPromptOnce = false
                            }
                        }
                        Firebase.auth.addAuthStateListener(listener)
                        onDispose { Firebase.auth.removeAuthStateListener(listener) }
                    }

                    if (currentUser == null && !continueAsGuest) {
                        AuthScreen(
                            onAuthSuccess = {
                                skipAutoPromptOnce = false
                                continueAsGuest = false
                                currentUser = Firebase.auth.currentUser
                            },
                            onSkip = {
                                skipAutoPromptOnce = true
                                continueAsGuest = true
                            },
                            allowAccountPickerFallback = !skipAutoPromptOnce
                        )
                    } else {
                        val uid = currentUser?.uid.orEmpty()
                        val sessionKey = uid.ifBlank { "guest" }
                        key(sessionKey) {
                            val vm: MainViewModel = viewModel(
                                key = sessionKey,
                                factory = object : ViewModelProvider.Factory {
                                    @Suppress("UNCHECKED_CAST")
                                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                        return MainViewModel(
                                            application = applicationContext as Application,
                                            currentUserId = uid
                                        ) as T
                                    }
                                }
                            )

                            LaunchedEffect(oauthCallback) {
                                oauthCallback?.let { cb ->
                                    vm.handleOAuthCallback(cb)
                                    pendingOAuthCallback.value = null
                                }
                            }

                            ReelsFlowAppShell(
                                viewModel = vm,
                                isGuestMode = uid.isBlank(),
                                onGoogleAuthSuccess = {
                                    skipAutoPromptOnce = false
                                    continueAsGuest = false
                                    currentUser = Firebase.auth.currentUser
                                },
                                onSignOut = {
                                    vm.prepareSignOut()
                                    skipAutoPromptOnce = true
                                    continueAsGuest = false
                                    currentUser = null
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingOAuthIntent(intent)
    }

    private fun handleIncomingOAuthIntent(intent: Intent?) {
        val parsed = OAuthBrowserManager.parseCallbackUri(intent?.data)
        if (parsed != null) {
            pendingOAuthCallback.value = parsed
        }
    }
}

@Composable
private fun ReelsFlowAppShell(
    viewModel: MainViewModel,
    isGuestMode: Boolean,
    onGoogleAuthSuccess: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val videos by viewModel.videos.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val settings by viewModel.localSettings.collectAsStateWithLifecycle()
    val trendingShorts by viewModel.trendingShorts.collectAsStateWithLifecycle()
    val isFetchingTrending by viewModel.isFetchingTrending.collectAsStateWithLifecycle()
    val instagramMedia by viewModel.instagramMedia.collectAsStateWithLifecycle()
    val isFetchingInstagram by viewModel.isFetchingInstagram.collectAsStateWithLifecycle()
    val isAnalyzing by viewModel.isAnalyzing.collectAsStateWithLifecycle()
    val isGeneratingMeta by viewModel.isGeneratingMeta.collectAsStateWithLifecycle()
    val isUploading by viewModel.isUploading.collectAsStateWithLifecycle()
    val banner by viewModel.banner.collectAsStateWithLifecycle()
    val selectedVideoId by viewModel.selectedVideoId.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(AppTab.DASHBOARD) }

    val selectedVideo = remember(videos, selectedVideoId) {
        videos.firstOrNull { it.id == selectedVideoId }
    }

    LaunchedEffect(banner) {
        if (banner is AsyncBannerState.Success || banner is AsyncBannerState.Info) {
            delay(4200)
            viewModel.clearBanner()
        }
    }

    val youtubeAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            YouTubeAuthorizationManager.parseAuthorizationIntent(context, result.data)
                .onSuccess { bundle -> viewModel.onYouTubeAccessTokenGranted(bundle) }
                .onFailure { err ->
                    viewModel.showError(err.localizedMessage ?: "YouTube authorization failed.")
                }
        } else {
            viewModel.showInfo("YouTube authorization cancelled.")
        }
    }

    val connectYouTubeAction: () -> Unit = {
        val customClientId = settings.youtubeOAuthClientId.trim()
        if (customClientId.isNotBlank()) {
            val launched = OAuthBrowserManager.launchYouTubeOAuth(context, customClientId)
            if (!launched) {
                viewModel.showError("Unable to open browser for YouTube OAuth.")
            }
        } else {
            val activity = context.findActivity()
            if (activity == null) {
                viewModel.showError("Unable to launch Google authorization from this context.")
            } else {
                scope.launch {
                    viewModel.showInfo("Opening Google YouTube authorization...")
                    when (val res = YouTubeAuthorizationManager.requestYouTubeAccess(activity)) {
                        is YouTubeAuthLaunchResult.Authorized -> {
                            viewModel.onYouTubeAccessTokenGranted(res.tokenBundle)
                        }
                        is YouTubeAuthLaunchResult.ResolutionRequired -> {
                            youtubeAuthLauncher.launch(
                                IntentSenderRequest.Builder(res.intentSender).build()
                            )
                        }
                        is YouTubeAuthLaunchResult.Error -> {
                            viewModel.showError(res.message)
                        }
                    }
                }
            }
        }
    }

    val launchInstagramConnect: (String, String) -> Unit = { rawAppId, rawBackendUrl ->
        val appId = rawAppId.trim()
        val backendUrl = rawBackendUrl.trim().trimEnd('/')
        when {
            appId.isBlank() || backendUrl.isBlank() -> {
                currentTab = AppTab.SETTINGS
                viewModel.showError(
                    "Enter your Meta App ID and HTTPS Backend URL in Settings first (no cookies or passwords)."
                )
            }
            !backendUrl.startsWith("https://") -> {
                currentTab = AppTab.SETTINGS
                viewModel.showError(
                    "Backend URL must start with https:// (Meta requires HTTPS for Instagram OAuth)."
                )
            }
            else -> {
                val launched = OAuthBrowserManager.launchInstagramOAuth(
                    context = context,
                    metaAppId = appId,
                    backendBaseUrl = backendUrl
                )
                if (!launched) {
                    viewModel.showError("Unable to open browser for Instagram OAuth.")
                }
            }
        }
    }

    val connectInstagramAction: () -> Unit = {
        launchInstagramConnect(settings.instagramAppId, settings.oauthBackendBaseUrl)
    }

    val signInWithGoogleAction: () -> Unit = {
        onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onGoogleAuthSuccess,
            onAuthError = { msg -> viewModel.showError(msg) },
            scope = scope,
            onAuthCancelled = { viewModel.showInfo("Google Sign-In cancelled.") }
        )
    }

    val glass = LocalGlassTokens.current

    GlassBackdrop {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWide = maxWidth >= 600.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (isWide) {
                    NavigationRail(
                        containerColor = glass.cardFill,
                        modifier = Modifier
                            .fillMaxHeight()
                            .border(width = 0.75.dp, color = glass.cardBorder)
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        Spacer(modifier = Modifier.height(16.dp))
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab && selectedVideo == null
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    viewModel.selectVideo(null)
                                    currentTab = tab
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                    indicatorColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.testTag("nav_rail_${tab.route}")
                            )
                        }
                    }
                }

                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        if (!isWide) {
                            NavigationBar(
                                containerColor = glass.cardElevatedFill,
                                tonalElevation = 0.dp,
                                windowInsets = WindowInsets.navigationBars,
                                modifier = Modifier.border(
                                    width = 0.75.dp,
                                    color = glass.cardBorder
                                )
                            ) {
                                AppTab.entries.forEach { tab ->
                                    val selected = currentTab == tab && selectedVideo == null
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = {
                                            viewModel.selectVideo(null)
                                            currentTab = tab
                                        },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label, maxLines = 1) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                            indicatorColor = MaterialTheme.colorScheme.primary
                                        ),
                                        modifier = Modifier.testTag("nav_bar_${tab.route}")
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .padding(bottom = innerPadding.calculateBottomPadding()),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        val contentModifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxSize()

                        val screenContentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = 28.dp
                        )

                        AnimatedContent(
                            targetState = selectedVideo?.id ?: currentTab.route,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            modifier = contentModifier,
                            label = "screen_transition"
                        ) { routeKey ->
                            val activeDetail = videos.firstOrNull { it.id == routeKey }
                            if (activeDetail != null) {
                                PipelineDetailScreen(
                                    item = activeDetail,
                                    isAnalyzing = isAnalyzing,
                                    isGeneratingMeta = isGeneratingMeta,
                                    isUploading = isUploading,
                                    youTubeConnected = profile?.youtubeConnected == true,
                                    onBack = { viewModel.selectVideo(null) },
                                    onRunAiAnalysis = { viewModel.analyzeVideoWithAi(it) },
                                    onSaveRightsCheck = { item, own, music, footage, perm, notes ->
                                        viewModel.updateRightsVerification(item, own, music, footage, perm, notes)
                                    },
                                    onGenerateMetadata = { viewModel.generateMetadataWithAi(it) },
                                    onRegenerateField = { item, field ->
                                        viewModel.regenerateMetadataField(item, field)
                                    },
                                    onSaveMetadata = { item, title, desc, tags, kw, priv ->
                                        viewModel.saveManualMetadata(item, title, desc, tags, kw, priv)
                                    },
                                    onAttachLocalFile = { uri, src ->
                                        viewModel.importLocalVideoUri(uri, src, activeDetail.title)
                                    },
                                    onUploadToYouTube = { viewModel.uploadToYouTubeShorts(it) },
                                    onDelete = { viewModel.deleteVideoItem(it) },
                                    contentPadding = screenContentPadding
                                )
                            } else {
                                when (currentTab) {
                                    AppTab.DASHBOARD -> DashboardScreen(
                                        profile = profile,
                                        stats = stats,
                                        logs = logs,
                                        settings = settings,
                                        onToggleAutomation = { viewModel.setAutomationEnabled(it) },
                                        onTogglePause = { viewModel.toggleAutomationPause() },
                                        onConnectInstagram = connectInstagramAction,
                                        onConnectYouTube = connectYouTubeAction,
                                        onOpenDiscover = { currentTab = AppTab.DISCOVER },
                                        onOpenHistory = { currentTab = AppTab.HISTORY },
                                        onOpenSettings = { currentTab = AppTab.SETTINGS },
                                        isGuestMode = isGuestMode,
                                        onSignInGoogle = signInWithGoogleAction,
                                        contentPadding = screenContentPadding
                                    )
                                    AppTab.DISCOVER -> DiscoverScreen(
                                        pipelineVideos = videos,
                                        trendingShorts = trendingShorts,
                                        isFetchingTrending = isFetchingTrending,
                                        youTubeConnected = profile?.youtubeConnected == true,
                                        instagramConnected = profile?.instagramConnected == true,
                                        instagramMedia = instagramMedia,
                                        isFetchingInstagram = isFetchingInstagram,
                                        settings = settings,
                                        onImportLocalVideo = { uri, src -> viewModel.importLocalVideoUri(uri, src) },
                                        onAddManualEntry = { t, c, u, cat, lang, n ->
                                            viewModel.addManualAuthorizedEntry(t, c, u, cat, lang, n)
                                        },
                                        onFetchYouTubeTrending = { catId -> viewModel.fetchYouTubeTrending(catId) },
                                        onSaveTrending = { viewModel.saveTrendingToPipeline(it) },
                                        onFetchInstagramMedia = { viewModel.fetchMyInstagramReels() },
                                        onSaveInstagramMedia = { viewModel.saveInstagramReelToPipeline(it) },
                                        onConnectInstagram = connectInstagramAction,
                                        onOpenVideoDetail = { viewModel.selectVideo(it.id) },
                                        onAnalyzeVideo = {
                                            viewModel.selectVideo(it.id)
                                            viewModel.analyzeVideoWithAi(it)
                                        },
                                        onConnectYouTube = connectYouTubeAction,
                                        onToggleRegional = { enabled, label ->
                                            viewModel.setRegionalFilter(enabled, label)
                                        },
                                        onShowMessage = { viewModel.showInfo(it) },
                                        contentPadding = screenContentPadding
                                    )
                                    AppTab.HISTORY -> HistoryScreen(
                                        videos = videos,
                                        onOpenDetail = { viewModel.selectVideo(it.id) },
                                        onRetryUpload = { viewModel.uploadToYouTubeShorts(it) },
                                        contentPadding = screenContentPadding
                                    )
                                    AppTab.SETTINGS -> SettingsScreen(
                                        profile = profile,
                                        settings = settings,
                                        onSetThemeMode = { viewModel.setThemeMode(it) },
                                        onSaveOAuthConfig = { yt, ig, url ->
                                            viewModel.saveOAuthClientConfig(yt, ig, url)
                                        },
                                        onConnectYouTube = connectYouTubeAction,
                                        onDisconnectYouTube = { viewModel.disconnectYouTube() },
                                        onConnectInstagram = { igId, url ->
                                            viewModel.saveOAuthClientConfig(settings.youtubeOAuthClientId, igId, url)
                                            launchInstagramConnect(igId, url)
                                        },
                                        onDisconnectInstagram = { viewModel.disconnectInstagram() },
                                        onUpdateSchedule = { mins, wifi -> viewModel.updateSchedule(mins, wifi) },
                                        onUpdateUploadDefaults = { priv, cat, manual ->
                                            viewModel.updateDefaultUploadPrefs(priv, cat, manual)
                                        },
                                        onUpdateNotifications = { d, a, ap, u, ae ->
                                            viewModel.updateNotifications(d, a, ap, u, ae)
                                        },
                                        onLogout = {
                                            viewModel.prepareSignOut()
                                            if (isGuestMode) {
                                                onSignOut()
                                            } else {
                                                signOutFromGoogle(credentialManager, scope, onSignOut)
                                            }
                                        },
                                        onDeleteAllData = {
                                            viewModel.deleteAccountData {
                                                signOutFromGoogle(credentialManager, scope, onSignOut)
                                            }
                                        },
                                        onShowMessage = { viewModel.showInfo(it) },
                                        isGuestMode = isGuestMode,
                                        onSignInGoogle = signInWithGoogleAction,
                                        contentPadding = screenContentPadding
                                    )
                                }
                            }
                        }

                        // Floating feedback banner
                        androidx.compose.animation.AnimatedVisibility(
                            visible = banner !is AsyncBannerState.Idle,
                            enter = slideInVertically { -it } + fadeIn(),
                            exit = slideOutVertically { -it } + fadeOut(),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .widthIn(max = 560.dp)
                        ) {
                            val (msg, accent) = when (val b = banner) {
                                is AsyncBannerState.Success -> b.message to glass.connected
                                is AsyncBannerState.Error -> b.message to glass.error
                                is AsyncBannerState.Info -> b.message to MaterialTheme.colorScheme.onSurface
                                AsyncBannerState.Idle -> "" to Color.Transparent
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(glass.cardElevatedFill)
                                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                    .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = accent,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { viewModel.clearBanner() },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Dismiss message",
                                        tint = accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
