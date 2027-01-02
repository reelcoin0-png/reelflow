package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.notifications.NotificationHelper
import com.example.data.local.LocalAppSettings
import com.example.data.model.PrivacyOption
import com.example.data.model.UserProfile
import com.example.ui.components.BadgeTone
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassPrimaryButton
import com.example.ui.components.GlassSecondaryButton
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.ThemeMode

@Composable
fun SettingsScreen(
    profile: UserProfile?,
    settings: LocalAppSettings,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSaveOAuthConfig: (String, String, String) -> Unit,
    onConnectYouTube: () -> Unit,
    onDisconnectYouTube: () -> Unit,
    onConnectInstagram: (String, String) -> Unit,
    onDisconnectInstagram: () -> Unit,
    onUpdateSchedule: (Int, Boolean) -> Unit,
    onUpdateUploadDefaults: (PrivacyOption, String, Boolean) -> Unit,
    onUpdateNotifications: (Boolean, Boolean, Boolean, Boolean, Boolean) -> Unit,
    onLogout: () -> Unit,
    onDeleteAllData: () -> Unit,
    onShowMessage: (String) -> Unit,
    isGuestMode: Boolean = false,
    onSignInGoogle: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp)
) {
    val context = LocalContext.current
    val glass = LocalGlassTokens.current

    var ytClientId by remember(settings.youtubeOAuthClientId) { mutableStateOf(settings.youtubeOAuthClientId) }
    var igAppId by remember(settings.instagramAppId) { mutableStateOf(settings.instagramAppId) }
    var backendUrl by remember(settings.oauthBackendBaseUrl) { mutableStateOf(settings.oauthBackendBaseUrl) }

    var scheduleMinutes by remember(settings.scheduleIntervalMinutes) { mutableStateOf(settings.scheduleIntervalMinutes) }
    var wifiOnly by remember(settings.wifiOnlyUpload) { mutableStateOf(settings.wifiOnlyUpload) }
    var defaultPrivacy by remember(profile?.defaultPrivacy) {
        mutableStateOf(PrivacyOption.fromApi(profile?.defaultPrivacy ?: "private"))
    }
    var manualApproval by remember(profile?.manualApprovalRequired) {
        mutableStateOf(profile?.manualApprovalRequired ?: true)
    }

    var nDiscovered by remember(settings.notifyDiscovered) { mutableStateOf(settings.notifyDiscovered) }
    var nAnalysis by remember(settings.notifyAnalysisComplete) { mutableStateOf(settings.notifyAnalysisComplete) }
    var nApproval by remember(settings.notifyApprovalRequired) { mutableStateOf(settings.notifyApprovalRequired) }
    var nUploads by remember(settings.notifyUploads) { mutableStateOf(settings.notifyUploads) }
    var nAuth by remember(settings.notifyAuthExpired) { mutableStateOf(settings.notifyAuthExpired) }

    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showTermsDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onShowMessage(if (granted) "Notifications enabled." else "Notification permission denied.")
    }

    val hasCamera = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val hasLocation = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val hasNotifs = NotificationHelper.hasNotificationPermission(context)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(
                    text = "SYSTEM & SECURITY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        // Theme Selection
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Monochrome black-and-white glass UI",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            label = { Text(mode.label) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("theme_chip_${mode.name.lowercase()}")
                        )
                    }
                }
            }
        }

        // Official OAuth Integrations (Zero hardcoded secrets)
        item {
            SectionHeader(
                title = "Connected Accounts & OAuth",
                subtitle = "No client secrets, passwords, or cookies are stored on device"
            )
            Spacer(modifier = Modifier.height(10.dp))
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("YouTube Data API v3", style = MaterialTheme.typography.titleSmall)
                    StatusPill(
                        text = if (profile?.youtubeConnected == true) "Connected" else "Not Connected",
                        tone = if (profile?.youtubeConnected == true) BadgeTone.CONNECTED else BadgeTone.WARNING
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Uses Google's official native Android OAuth (no manual Client ID needed) with separate youtube.upload & youtube.readonly permissions. Enable YouTube Data API v3 in Google Cloud Console.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = ytClientId,
                    onValueChange = { ytClientId = it },
                    label = { Text("Optional Custom OAuth Client ID (PKCE Override)") },
                    placeholder = { Text("Leave blank for native one-tap Google OAuth") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassPrimaryButton(
                        text = "Connect YouTube",
                        onClick = onConnectYouTube,
                        icon = Icons.Rounded.SmartDisplay,
                        modifier = Modifier.weight(1f),
                        testTag = "settings_connect_youtube_btn"
                    )
                    if (profile?.youtubeConnected == true) {
                        GlassSecondaryButton(
                            text = "Disconnect",
                            onClick = onDisconnectYouTube,
                            destructive = true
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Instagram (Official Meta OAuth)", style = MaterialTheme.typography.titleSmall)
                    StatusPill(
                        text = if (profile?.instagramConnected == true) "Connected" else "Not Connected",
                        tone = if (profile?.instagramConnected == true) BadgeTone.CONNECTED else BadgeTone.WARNING
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Ready-to-deploy HTTPS token-exchange server included in backend/instagram-oauth/ so your Meta App Secret stays strictly off this app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = igAppId,
                    onValueChange = { igAppId = it },
                    label = { Text("Meta / Instagram App ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = backendUrl,
                    onValueChange = { backendUrl = it },
                    label = { Text("HTTPS Backend Token Exchange URL") },
                    placeholder = { Text("https://your-backend.example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassSecondaryButton(
                        text = "Connect Instagram",
                        onClick = { onConnectInstagram(igAppId, backendUrl) },
                        icon = Icons.Rounded.Link,
                        modifier = Modifier.weight(1f),
                        testTag = "settings_connect_instagram_btn"
                    )
                    if (profile?.instagramConnected == true) {
                        GlassSecondaryButton(
                            text = "Disconnect",
                            onClick = onDisconnectInstagram,
                            destructive = true
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                GlassSecondaryButton(
                    text = "Save OAuth Configuration",
                    onClick = { onSaveOAuthConfig(ytClientId, igAppId, backendUrl) },
                    icon = Icons.Rounded.Key,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "save_oauth_config_btn"
                )
                Spacer(modifier = Modifier.height(6.dp))
                val igRedirectHint = if (backendUrl.trim().startsWith("https://")) {
                    "${backendUrl.trim().trimEnd('/')}/api/oauth/instagram/callback"
                } else {
                    "https://YOUR-BACKEND/api/oauth/instagram/callback"
                }
                Text(
                    text = "Meta Valid OAuth Redirect URI: $igRedirectHint",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "App Deep Link: reelsflow://oauth/instagram · YouTube PKCE: reelsflow://oauth/youtube",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Automation & Upload Defaults
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Text("Automation & Upload Defaults", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))
                Text("Check Interval", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 60, 180, 360).forEach { mins ->
                        FilterChip(
                            selected = scheduleMinutes == mins,
                            onClick = { scheduleMinutes = mins },
                            label = { Text(if (mins < 60) "${mins}m" else "${mins / 60}h") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                SettingToggleRow("Wi-Fi only background uploads", wifiOnly) { wifiOnly = it }
                SettingToggleRow("Require manual ownership approval", manualApproval) { manualApproval = it }

                Spacer(modifier = Modifier.height(8.dp))
                Text("Default YouTube Privacy", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrivacyOption.entries.forEach { opt ->
                        FilterChip(
                            selected = defaultPrivacy == opt,
                            onClick = { defaultPrivacy = opt },
                            label = { Text(opt.label) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                GlassSecondaryButton(
                    text = "Save Defaults & Schedule",
                    onClick = {
                        onUpdateSchedule(scheduleMinutes, wifiOnly)
                        onUpdateUploadDefaults(defaultPrivacy, profile?.defaultCategoryId ?: "22", manualApproval)
                    },
                    icon = Icons.Rounded.Save,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Notifications
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Notifications", style = MaterialTheme.typography.titleMedium)
                    if (!hasNotifs && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        TextButton(onClick = {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }) {
                            Icon(Icons.Rounded.Notifications, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Enable")
                        }
                    }
                }
                SettingToggleRow("Video discovered", nDiscovered) { nDiscovered = it }
                SettingToggleRow("AI analysis completed", nAnalysis) { nAnalysis = it }
                SettingToggleRow("Approval required", nApproval) { nApproval = it }
                SettingToggleRow("Upload started / success / failed", nUploads) { nUploads = it }
                SettingToggleRow("Authentication expired", nAuth) { nAuth = it }
                Spacer(modifier = Modifier.height(8.dp))
                GlassSecondaryButton(
                    text = "Save Notification Settings",
                    onClick = { onUpdateNotifications(nDiscovered, nAnalysis, nApproval, nUploads, nAuth) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Permissions Status
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Text("Android Permissions", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                PermissionRow("Photo Picker / SAF", "Zero-permission (Always safe)", true)
                PermissionRow("Internet & Network", "Install-time", true)
                PermissionRow("Camera (Video Capture)", "Only on user action", hasCamera)
                PermissionRow("Location (Regional Trends)", "Optional", hasLocation)
                PermissionRow("Notifications", "Runtime on Android 13+", hasNotifs)
            }
        }

        // Legal & Account Actions
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassSecondaryButton(
                        text = "Privacy Policy",
                        onClick = { showPrivacyDialog = true },
                        icon = Icons.Rounded.Policy,
                        modifier = Modifier.weight(1f)
                    )
                    GlassSecondaryButton(
                        text = "Terms",
                        onClick = { showTermsDialog = true },
                        icon = Icons.Rounded.Shield,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                if (isGuestMode) {
                    GlassPrimaryButton(
                        text = "Sign In with Google",
                        onClick = { onSignInGoogle?.invoke() },
                        icon = Icons.Rounded.Key,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "settings_signin_google_button"
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Local mode active — sign in with Google anytime to enable cloud sync.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    GlassSecondaryButton(
                        text = "Back to Sign-In Screen",
                        onClick = onLogout,
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "logout_button"
                    )
                } else {
                    GlassSecondaryButton(
                        text = "Log Out (${profile?.email?.ifBlank { "Google" } ?: "Google"})",
                        onClick = onLogout,
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "logout_button"
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    GlassSecondaryButton(
                        text = "Delete All Account Data",
                        onClick = { showDeleteConfirm = true },
                        icon = Icons.Rounded.DeleteForever,
                        destructive = true,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "delete_account_data_button"
                    )
                }
            }
        }
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text("Privacy Policy") },
            text = {
                Text("ReelsFlow stores your pipeline items, analysis reports, and upload statuses inside your isolated Firebase user path. OAuth refresh tokens and Meta/Google client secrets are never embedded in this APK or collected via cookies/passwords. Location access is optional and disabled by default.")
            },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) { Text("Close") }
            }
        )
    }

    if (showTermsDialog) {
        AlertDialog(
            onDismissRequest = { showTermsDialog = false },
            title = { Text("Terms & Conditions") },
            text = {
                Text("You are solely responsible for confirming ownership or publishing licenses for every video uploaded to YouTube Shorts. ReelsFlow blocks videos without explicit ownership verification and never downloads or republishes unauthorized third-party content.")
            },
            confirmButton = {
                TextButton(onClick = { showTermsDialog = false }) { Text("Close") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete All Account Data?") },
            text = {
                Text(
                    "This permanently deletes your ReelsFlow profile, video pipeline records, logs, and local history cache. This cannot be undone.",
                    color = glass.error
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDeleteAllData()
                }) { Text("Delete Everything", color = glass.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PermissionRow(
    title: String,
    detail: String,
    granted: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        StatusPill(
            text = if (granted) "Granted" else "Not Granted",
            tone = if (granted) BadgeTone.CONNECTED else BadgeTone.NEUTRAL
        )
    }
}
