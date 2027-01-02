package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.java.YouTubeQuotaCalculator
import com.example.data.local.LocalAppSettings
import com.example.data.model.AutomationLog
import com.example.data.model.LogSeverity
import com.example.data.model.UserProfile
import com.example.ui.components.BadgeTone
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassIconBadge
import com.example.ui.components.GlassPrimaryButton
import com.example.ui.components.GlassSecondaryButton
import com.example.ui.components.MetricGlassTile
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.viewmodel.DashboardStats
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun DashboardScreen(
    profile: UserProfile?,
    stats: DashboardStats,
    logs: List<AutomationLog>,
    settings: LocalAppSettings,
    onToggleAutomation: (Boolean) -> Unit,
    onTogglePause: () -> Unit,
    onConnectInstagram: () -> Unit,
    onConnectYouTube: () -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    isGuestMode: Boolean = false,
    onSignInGoogle: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp)
) {
    val glass = LocalGlassTokens.current
    val automationEnabled = profile?.automationEnabled ?: false
    val automationPaused = profile?.automationPaused ?: false
    val quotaPercent = YouTubeQuotaCalculator.estimatePercentUsed(settings.quotaUnitsUsedToday)
    val remainingUploads = YouTubeQuotaCalculator.estimateRemainingUploads(settings.quotaUnitsUsedToday)

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_screen"),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "REELSFLOW STUDIO",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Automation Hub",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                StatusPill(
                    text = when {
                        automationEnabled && !automationPaused -> "ACTIVE"
                        automationEnabled && automationPaused -> "PAUSED"
                        else -> "IDLE"
                    },
                    tone = when {
                        automationEnabled && !automationPaused -> BadgeTone.CONNECTED
                        automationEnabled && automationPaused -> BadgeTone.WARNING
                        else -> BadgeTone.NEUTRAL
                    }
                )
            }
        }

        // Master Automation Switch Card
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                elevated = true,
                contentPadding = PaddingValues(18.dp),
                testTag = "automation_control_card"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Background Automation",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = when {
                                automationEnabled && !automationPaused ->
                                    "Scheduled every ${settings.scheduleIntervalMinutes} min · Ownership approval required"
                                automationEnabled && automationPaused ->
                                    "Paused — resume when ready to continue queue checks"
                                else ->
                                    "Enable scheduled queue checks with Android WorkManager"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = automationEnabled,
                        onCheckedChange = onToggleAutomation,
                        modifier = Modifier.testTag("automation_master_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                AnimatedContent(targetState = automationEnabled, label = "auto_btns") { enabled ->
                    if (!enabled) {
                        GlassPrimaryButton(
                            text = "Start Automation",
                            onClick = { onToggleAutomation(true) },
                            icon = Icons.Rounded.PlayArrow,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "start_automation_button"
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GlassSecondaryButton(
                                text = if (automationPaused) "Resume" else "Pause",
                                onClick = onTogglePause,
                                icon = if (automationPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                modifier = Modifier.weight(1f),
                                testTag = "pause_resume_button"
                            )
                            GlassSecondaryButton(
                                text = "Stop",
                                onClick = { onToggleAutomation(false) },
                                icon = Icons.Rounded.Stop,
                                destructive = true,
                                modifier = Modifier.weight(1f),
                                testTag = "stop_automation_button"
                            )
                        }
                    }
                }
            }
        }

        // Connected Accounts Status
        item {
            SectionHeader(
                title = "Connected Accounts",
                subtitle = "Google login and YouTube upload access are separate permissions"
            )
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AccountStatusRow(
                    icon = Icons.Rounded.AccountCircle,
                    title = "Google Account",
                    subtitle = if (isGuestMode) {
                        "Not signed in (local mode) · Tap to sign in"
                    } else {
                        profile?.email?.ifBlank { "Signed in" } ?: "Checking session..."
                    },
                    connected = !isGuestMode && profile?.googleConnected == true,
                    actionLabel = if (isGuestMode) "Sign in" else "Manage",
                    onAction = if (isGuestMode && onSignInGoogle != null) onSignInGoogle else onOpenSettings,
                    testTag = "status_google_card"
                )
                AccountStatusRow(
                    icon = Icons.Rounded.SmartDisplay,
                    title = "YouTube Channel",
                    subtitle = if (profile?.youtubeConnected == true) {
                        "${profile.youtubeChannelName ?: "Connected"} (${profile.youtubeChannelId.orEmpty()})"
                    } else {
                        "Needs youtube.upload OAuth permission"
                    },
                    connected = profile?.youtubeConnected == true,
                    actionLabel = if (profile?.youtubeConnected == true) "Connected" else "Connect",
                    onAction = onConnectYouTube,
                    testTag = "status_youtube_card"
                )
                AccountStatusRow(
                    icon = Icons.Rounded.Link,
                    title = "Instagram (Meta OAuth)",
                    subtitle = if (profile?.instagramConnected == true) {
                        "@${profile.instagramUsername ?: "authorized"} · ${profile.instagramTokenExpiryLabel ?: "Active"}"
                    } else {
                        "Official OAuth only · no cookies or passwords"
                    },
                    connected = profile?.instagramConnected == true,
                    actionLabel = if (profile?.instagramConnected == true) "Manage" else "Connect",
                    onAction = onConnectInstagram,
                    testTag = "status_instagram_card"
                )
            }
        }

        // Real Live Pipeline Metrics
        item {
            SectionHeader(
                title = "Pipeline Metrics",
                subtitle = "Live counts synced with your cloud account"
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricGlassTile(
                    label = "DISCOVERED",
                    value = stats.discovered.toString(),
                    icon = Icons.Rounded.VideoLibrary,
                    modifier = Modifier.weight(1f)
                )
                MetricGlassTile(
                    label = "AI ANALYZED",
                    value = stats.analyzed.toString(),
                    icon = Icons.Rounded.AutoAwesome,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricGlassTile(
                    label = "APPROVED",
                    value = stats.approved.toString(),
                    icon = Icons.Rounded.VerifiedUser,
                    accentTone = BadgeTone.CONNECTED,
                    modifier = Modifier.weight(1f)
                )
                MetricGlassTile(
                    label = "UPLOADED",
                    value = stats.uploaded.toString(),
                    icon = Icons.Rounded.CloudDone,
                    accentTone = BadgeTone.CONNECTED,
                    modifier = Modifier.weight(1f)
                )
                MetricGlassTile(
                    label = "FAILED",
                    value = stats.failed.toString(),
                    icon = Icons.Rounded.ErrorOutline,
                    accentTone = if (stats.failed > 0) BadgeTone.ERROR else BadgeTone.NEUTRAL,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Pipeline Flow Strip
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(14.dp)
            ) {
                Text(
                    text = "PROPOSED WORKFLOW",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val steps = listOf(
                        "1. Discover",
                        "2. AI Analyze",
                        "3. Rights Check",
                        "4. Metadata",
                        "5. Shorts Upload"
                    )
                    items(steps) { step ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(glass.cardElevatedFill)
                                .border(0.75.dp, glass.cardBorder, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = step,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // Quick Actions Grid
        item {
            SectionHeader(title = "Quick Actions")
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassSecondaryButton(
                    text = "Discover Videos",
                    onClick = onOpenDiscover,
                    icon = Icons.Rounded.TravelExplore,
                    modifier = Modifier.weight(1f),
                    testTag = "quick_discover_button"
                )
                GlassSecondaryButton(
                    text = "Upload History",
                    onClick = onOpenHistory,
                    icon = Icons.Rounded.History,
                    modifier = Modifier.weight(1f),
                    testTag = "quick_history_button"
                )
            }
        }

        // YouTube Quota Usage Card (powered by Java YouTubeQuotaCalculator)
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "YouTube API Daily Quota",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${settings.quotaUnitsUsedToday} / 10,000 units",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { (quotaPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Estimated remaining Shorts uploads today: ~$remainingUploads (1,600 units/upload)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Last Activity & Recent Audit Logs
        item {
            SectionHeader(
                title = "Recent Activity",
                subtitle = profile?.lastActivityMessage ?: "No automation events yet"
            )
            Spacer(modifier = Modifier.height(10.dp))
            if (logs.isEmpty()) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Import a device video or connect YouTube to see real automation activity here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        logs.take(6).forEach { log ->
                            val tone = when (log.severityEnum) {
                                LogSeverity.SUCCESS -> glass.connected
                                LogSeverity.WARNING -> glass.warning
                                LogSeverity.ERROR -> glass.error
                                LogSeverity.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 6.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(tone)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = log.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val timeStr = log.createdAt?.toDate()?.let {
                                        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(it)
                                    } ?: "Just now"
                                    Text(
                                        text = "${log.eventType} · $timeStr",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

@Composable
private fun AccountStatusRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    connected: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    testTag: String
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
        onClick = onAction,
        testTag = testTag
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassIconBadge(icon = icon)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (connected) {
                StatusPill(
                    text = actionLabel,
                    tone = BadgeTone.CONNECTED
                )
            } else {
                StatusPill(
                    text = actionLabel,
                    tone = BadgeTone.WARNING,
                    leadingDot = false
                )
            }
        }
    }
}
