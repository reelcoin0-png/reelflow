package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.VideoCall
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.core.network.InstagramUserMedia
import com.example.core.network.YouTubeTrendingShort
import com.example.data.local.LocalAppSettings
import com.example.data.model.PermissionStatus
import com.example.data.model.VideoPipelineItem
import com.example.data.model.VideoSource
import com.example.data.model.YOUTUBE_CATEGORIES
import com.example.ui.components.BadgeTone
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassPrimaryButton
import com.example.ui.components.GlassSecondaryButton
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalGlassTokens
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun DiscoverScreen(
    pipelineVideos: List<VideoPipelineItem>,
    trendingShorts: List<YouTubeTrendingShort>,
    isFetchingTrending: Boolean,
    youTubeConnected: Boolean,
    instagramConnected: Boolean,
    instagramMedia: List<InstagramUserMedia>,
    isFetchingInstagram: Boolean,
    settings: LocalAppSettings,
    onImportLocalVideo: (Uri, VideoSource) -> Unit,
    onAddManualEntry: (String, String, String, String, String, String) -> Unit,
    onFetchYouTubeTrending: (String?) -> Unit,
    onSaveTrending: (YouTubeTrendingShort) -> Unit,
    onFetchInstagramMedia: () -> Unit,
    onSaveInstagramMedia: (InstagramUserMedia) -> Unit,
    onConnectInstagram: () -> Unit,
    onOpenVideoDetail: (VideoPipelineItem) -> Unit,
    onAnalyzeVideo: (VideoPipelineItem) -> Unit,
    onConnectYouTube: () -> Unit,
    onToggleRegional: (Boolean, String) -> Unit,
    onShowMessage: (String) -> Unit,
    contentPadding: PaddingValues = PaddingValues(16.dp)
) {
    val context = LocalContext.current
    val glass = LocalGlassTokens.current

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var selectedLanguage by remember { mutableStateOf("All") }
    var showManualDialog by remember { mutableStateOf(false) }
    var showCameraExplain by remember { mutableStateOf(false) }
    var showLocationExplain by remember { mutableStateOf(false) }
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }

    // Zero-permission Android Photo Picker (Play Policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onImportLocalVideo(uri, VideoSource.LOCAL_DEVICE)
        }
    }

    // Video capture launcher via FileProvider
    val cameraVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { saved ->
        val uri = pendingCaptureUri
        if (saved && uri != null) {
            onImportLocalVideo(uri, VideoSource.CAMERA_CAPTURE)
        }
        pendingCaptureUri = null
    }

    val launchCameraCapture = {
        val dir = File(context.cacheDir, "captured_media").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.mp4")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        pendingCaptureUri = uri
        cameraVideoLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCameraCapture()
        else onShowMessage("Camera permission denied. You can still import videos using Photo Picker.")
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onToggleRegional(true, "Regional (IN)")
            onShowMessage("Optional regional discovery enabled.")
        } else {
            onToggleRegional(false, "Global")
            onShowMessage("Location skipped. Global discovery continues normally.")
        }
    }

    val categories = remember { listOf("All", "Entertainment", "Education", "Science & Technology", "Comedy", "Howto & Style") }
    val languages = remember { listOf("All", "English", "Hindi", "Spanish") }

    val filteredPipeline = remember(pipelineVideos, searchQuery, selectedCategory, selectedLanguage) {
        pipelineVideos.filter { item ->
            val matchesQuery = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.creatorName.contains(searchQuery, ignoreCase = true) ||
                item.aiTopic.contains(searchQuery, ignoreCase = true)
            val matchesCategory = selectedCategory == "All" ||
                item.category.equals(selectedCategory, ignoreCase = true) ||
                item.aiCategory.equals(selectedCategory, ignoreCase = true)
            val matchesLang = selectedLanguage == "All" ||
                item.language.contains(selectedLanguage, ignoreCase = true) ||
                item.aiLanguage.contains(selectedLanguage, ignoreCase = true)
            matchesQuery && matchesCategory && matchesLang
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("discover_screen"),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(
                    text = "AUTHORIZED DISCOVERY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Discover & Import",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        // Import & Capture Action Bar (Photo Picker + Camera + Authorized Link)
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                elevated = true,
                contentPadding = PaddingValues(16.dp)
            ) {
                Text(
                    text = "ADD AUTHORIZED CONTENT",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassPrimaryButton(
                        text = "Pick Video",
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        },
                        icon = Icons.Rounded.VideoFile,
                        modifier = Modifier.weight(1f),
                        testTag = "pick_video_button"
                    )
                    GlassSecondaryButton(
                        text = "Record",
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) launchCameraCapture() else showCameraExplain = true
                        },
                        icon = Icons.Rounded.Videocam,
                        modifier = Modifier.weight(1f),
                        testTag = "record_video_button"
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                GlassSecondaryButton(
                    text = "Add Authorized Link / Entry",
                    onClick = { showManualDialog = true },
                    icon = Icons.Rounded.Link,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "add_manual_link_button"
                )
            }
        }

        // Search & Filters
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search topic, title, or creator...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("discover_search_input")
            )
            Spacer(modifier = Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat, maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(languages) { lang ->
                    FilterChip(
                        selected = selectedLanguage == lang,
                        onClick = { selectedLanguage = lang },
                        label = { Text(lang, maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
                item {
                    FilterChip(
                        selected = settings.regionalFilterEnabled,
                        onClick = {
                            if (settings.regionalFilterEnabled) {
                                onToggleRegional(false, "Global")
                            } else {
                                showLocationExplain = true
                            }
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.LocationOn,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(if (settings.regionalFilterEnabled) settings.regionalHintLabel else "Region (Optional)") },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }

        // Official Instagram API Limitation Transparency Banner
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = glass.warning,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Instagram Public Discovery Limitation",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Meta's official API does not expose unrestricted public trending Reels or permit cookie/password scraping. Use authorized YouTube Trending, your device videos, or licensed creator submissions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Live YouTube Data API v3 Trending Section
        item {
            SectionHeader(
                title = "YouTube Trending API",
                subtitle = if (youTubeConnected) "Live data via YouTube Data API v3" else "Connect YouTube OAuth to load live trending videos",
                trailing = {
                    if (youTubeConnected) {
                        GlassSecondaryButton(
                            text = if (isFetchingTrending) "Loading..." else "Refresh",
                            onClick = { onFetchYouTubeTrending(null) },
                            icon = Icons.Rounded.Refresh,
                            enabled = !isFetchingTrending,
                            testTag = "refresh_youtube_trending"
                        )
                    }
                }
            )
            Spacer(modifier = Modifier.height(10.dp))

            if (!youTubeConnected) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "ReelsFlow never fabricates viral video stats. Connect your Google YouTube OAuth client in Settings to pull real trending data.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    GlassSecondaryButton(
                        text = "Connect YouTube Channel",
                        onClick = onConnectYouTube,
                        icon = Icons.Rounded.SmartDisplay,
                        testTag = "discover_connect_youtube_btn"
                    )
                }
            } else if (isFetchingTrending) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            } else if (trendingShorts.isEmpty()) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Tap Refresh to query YouTube Data API v3 for current popular videos.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(trendingShorts, key = { "yt_${it.videoId}" }) { short ->
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = short.thumbnailUrl,
                        contentDescription = short.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 72.dp, height = 96.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = short.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${short.channelTitle} · ${formatCompact(short.viewCount)} views · ${short.durationSeconds}s",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(text = "Rights Unverified", tone = BadgeTone.WARNING)
                            TextButton(
                                onClick = { onSaveTrending(short) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Save")
                            }
                        }
                    }
                }
            }
        }

        // Official Meta Instagram Graph API v21.0 (Authenticated User's Own Reels)
        item {
            Spacer(modifier = Modifier.height(4.dp))
            SectionHeader(
                title = "My Instagram Reels",
                subtitle = if (instagramConnected) "Official Meta Graph API v21.0 (your own media)" else "Connect official Meta OAuth to import your Reels",
                trailing = {
                    if (instagramConnected) {
                        GlassSecondaryButton(
                            text = if (isFetchingInstagram) "Loading..." else "Refresh",
                            onClick = onFetchInstagramMedia,
                            icon = Icons.Rounded.Refresh,
                            enabled = !isFetchingInstagram,
                            testTag = "refresh_instagram_reels"
                        )
                    }
                }
            )
            Spacer(modifier = Modifier.height(10.dp))

            if (!instagramConnected) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Connect via official Meta OAuth (requires your Meta App ID and HTTPS token-exchange backend). No cookies or passwords are ever collected.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    GlassSecondaryButton(
                        text = "Connect Instagram",
                        onClick = onConnectInstagram,
                        icon = Icons.Rounded.Link,
                        testTag = "discover_connect_instagram_btn"
                    )
                }
            } else if (isFetchingInstagram) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            } else if (instagramMedia.isEmpty()) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Tap Refresh to load Reels and videos from your connected Instagram account.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(instagramMedia, key = { "ig_${it.id}" }) { media ->
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 72.dp, height = 96.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!media.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = media.thumbnailUrl,
                                contentDescription = media.caption,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.VideoFile,
                                contentDescription = media.caption,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = media.caption,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${media.mediaType} · ${media.timestampIso.take(10).ifBlank { "Recent" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(text = "Own Account", tone = BadgeTone.CONNECTED)
                            TextButton(
                                onClick = { onSaveInstagramMedia(media) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("save_instagram_reel_${media.id}")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Save")
                            }
                        }
                    }
                }
            }
        }

        // Saved Discovery & Pipeline List
        item {
            Spacer(modifier = Modifier.height(4.dp))
            SectionHeader(
                title = "Your Discovery Queue",
                subtitle = "${filteredPipeline.size} video${if (filteredPipeline.size == 1) "" else "s"} ready for review or AI analysis"
            )
        }

        if (filteredPipeline.isEmpty()) {
            item {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(24.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VideoCall,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No videos in your queue yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap Pick Video to import a vertical clip from your device, or Record to capture a new Short.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filteredPipeline, key = { it.id }) { item ->
                DiscoveryPipelineCard(
                    item = item,
                    onClick = { onOpenVideoDetail(item) },
                    onAnalyze = { onAnalyzeVideo(item) }
                )
            }
        }
    }

    if (showManualDialog) {
        AddManualEntryDialog(
            onDismiss = { showManualDialog = false },
            onSave = { title, creator, url, cat, lang, notes ->
                showManualDialog = false
                onAddManualEntry(title, creator, url, cat, lang, notes)
            }
        )
    }

    if (showCameraExplain) {
        AlertDialog(
            onDismissRequest = { showCameraExplain = false },
            title = { Text("Camera Permission") },
            text = {
                Text("ReelsFlow needs Camera access only when you choose to record a video for your YouTube Shorts queue. It never activates in the background.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showCameraExplain = false
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }) { Text("Allow & Record") }
            },
            dismissButton = {
                TextButton(onClick = { showCameraExplain = false }) { Text("Not Now") }
            }
        )
    }

    if (showLocationExplain) {
        AlertDialog(
            onDismissRequest = { showLocationExplain = false },
            title = { Text("Optional Regional Trends") },
            text = {
                Text("Location is completely optional and is never stored or transmitted beyond filtering trending results by region. You can keep Global mode without granting location access.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showLocationExplain = false
                    locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                }) { Text("Enable") }
            },
            dismissButton = {
                TextButton(onClick = { showLocationExplain = false }) { Text("Stay Global") }
            }
        )
    }
}

@Composable
private fun DiscoveryPipelineCard(
    item: VideoPipelineItem,
    onClick: () -> Unit,
    onAnalyze: () -> Unit
) {
    val dateStr = item.discoveredAt?.toDate()?.let {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(it)
    } ?: "Today"

    val permTone = when (item.permissionEnum) {
        PermissionStatus.OWNED_CONFIRMED, PermissionStatus.LICENSED_CONFIRMED -> BadgeTone.CONNECTED
        PermissionStatus.RESTRICTED_BLOCKED -> BadgeTone.ERROR
        PermissionStatus.UNVERIFIED -> BadgeTone.WARNING
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
        onClick = onClick,
        testTag = "video_item_card"
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 64.dp, height = 84.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(0.75.dp, LocalGlassTokens.current.cardBorder, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (!item.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.thumbnailUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.VideoFile,
                        contentDescription = item.title,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.generatedTitle.ifBlank { item.title },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "${item.sourceEnum.label} · ${item.creatorName.ifBlank { "Creator" }} · $dateStr",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(text = item.permissionEnum.label, tone = permTone)
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable(onClick = onAnalyze)
                            .heightIn(min = 36.dp)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (item.aiTopic.isBlank()) "Analyze" else "Review",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddManualEntryDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var creator by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(YOUTUBE_CATEGORIES.first().name) }
    var language by remember { mutableStateOf("English") }
    var licenseNotes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Authorized Video Entry") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Video Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = creator,
                    onValueChange = { creator = it },
                    label = { Text("Original Creator") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Source URL (HTTPS optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text("Category") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = language,
                        onValueChange = { language = it },
                        label = { Text("Language") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = licenseNotes,
                    onValueChange = { licenseNotes = it },
                    label = { Text("Ownership / License Proof Notes") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(title, creator, url, category, language, licenseNotes) }) {
                Text("Add to Queue")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun formatCompact(n: Long): String {
    return when {
        n >= 1_000_000 -> String.format(Locale.US, "%.1fM", n / 1_000_000.0)
        n >= 1_000 -> String.format(Locale.US, "%.1fK", n / 1_000.0)
        else -> n.toString()
    }
}
