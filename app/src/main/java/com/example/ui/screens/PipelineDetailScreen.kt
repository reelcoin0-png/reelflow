package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.PermissionStatus
import com.example.data.model.PrivacyOption
import com.example.data.model.VideoPipelineItem
import com.example.data.model.VideoPipelineStatus
import com.example.data.model.VideoSource
import com.example.ui.components.BadgeTone
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassPrimaryButton
import com.example.ui.components.GlassSecondaryButton
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalGlassTokens

@Composable
fun PipelineDetailScreen(
    item: VideoPipelineItem,
    isAnalyzing: Boolean,
    isGeneratingMeta: Boolean,
    isUploading: Boolean,
    youTubeConnected: Boolean,
    onBack: () -> Unit,
    onRunAiAnalysis: (VideoPipelineItem) -> Unit,
    onSaveRightsCheck: (VideoPipelineItem, Boolean, Boolean, Boolean, PermissionStatus, String) -> Unit,
    onGenerateMetadata: (VideoPipelineItem) -> Unit,
    onRegenerateField: (VideoPipelineItem, String) -> Unit,
    onSaveMetadata: (VideoPipelineItem, String, String, String, String, PrivacyOption) -> Unit,
    onAttachLocalFile: (Uri, VideoSource) -> Unit,
    onUploadToYouTube: (VideoPipelineItem) -> Unit,
    onDelete: (VideoPipelineItem) -> Unit,
    contentPadding: PaddingValues = PaddingValues(16.dp)
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val glass = LocalGlassTokens.current
    val isUploaded = item.statusEnum == VideoPipelineStatus.UPLOADED

    var ownershipConfirmed by remember(item.id, item.ownershipConfirmed) { mutableStateOf(item.ownershipConfirmed) }
    var hasThirdPartyMusic by remember(item.id, item.hasThirdPartyMusic) { mutableStateOf(item.hasThirdPartyMusic) }
    var hasThirdPartyFootage by remember(item.id, item.hasThirdPartyFootage) { mutableStateOf(item.hasThirdPartyFootage) }
    var licenseNotes by remember(item.id, item.licenseNotes) { mutableStateOf(item.licenseNotes) }

    var metaTitle by remember(item.id, item.generatedTitle) { mutableStateOf(item.generatedTitle.ifBlank { item.title }) }
    var metaDesc by remember(item.id, item.generatedDescription) { mutableStateOf(item.generatedDescription) }
    var metaTags by remember(item.id, item.generatedHashtags) { mutableStateOf(item.generatedHashtags) }
    var metaKeywords by remember(item.id, item.generatedKeywords) { mutableStateOf(item.generatedKeywords) }
    var selectedPrivacy by remember(item.id, item.youtubePrivacy) { mutableStateOf(item.privacyEnum) }

    LaunchedEffect(item.generatedTitle) { if (item.generatedTitle.isNotBlank()) metaTitle = item.generatedTitle }
    LaunchedEffect(item.generatedDescription) { if (item.generatedDescription.isNotBlank()) metaDesc = item.generatedDescription }
    LaunchedEffect(item.generatedHashtags) { if (item.generatedHashtags.isNotBlank()) metaTags = item.generatedHashtags }
    LaunchedEffect(item.generatedKeywords) { if (item.generatedKeywords.isNotBlank()) metaKeywords = item.generatedKeywords }

    val videoAttachLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAttachLocalFile(uri, VideoSource.LOCAL_DEVICE)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pipeline_detail_screen"),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Text(
                        text = "Pipeline Review",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                IconButton(onClick = { onDelete(item) }, modifier = Modifier.testTag("detail_delete_button")) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete video record", tint = glass.error)
                }
            }
        }

        // Video Header Card
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                elevated = true,
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 72.dp, height = 96.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!item.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = item.thumbnailUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                        } else {
                            Icon(Icons.Rounded.VideoFile, contentDescription = null, modifier = Modifier.size(30.dp))
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        StatusPill(
                            text = item.statusEnum.label,
                            tone = when (item.statusEnum) {
                                VideoPipelineStatus.UPLOADED, VideoPipelineStatus.APPROVED -> BadgeTone.CONNECTED
                                VideoPipelineStatus.FAILED, VideoPipelineStatus.BLOCKED -> BadgeTone.ERROR
                                VideoPipelineStatus.ANALYZING, VideoPipelineStatus.UPLOADING -> BadgeTone.WARNING
                                else -> BadgeTone.NEUTRAL
                            }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${item.sourceEnum.label} · ${item.creatorName.ifBlank { "Creator" }} · ${item.durationSeconds}s",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (item.errorMessage.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = item.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.warning
                    )
                }
            }
        }

        // STEP 1: Gemini AI Video Analyzer
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("1 · AI Content Analysis", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (!item.localUriString.isNullOrBlank()) {
                                "Metadata + 1 preview frame (Gemini)"
                            } else {
                                "Metadata only — no video file attached"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (item.aiQualityScore > 0L) {
                        StatusPill(text = "${item.aiQualityScore}/100", tone = BadgeTone.CONNECTED)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Limitation: Full video/audio track inspection, speech transcripts, auto-captions, and video editing are not performed. Verify audio and copyright manually in Step 2.",
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.warning
                )

                Spacer(modifier = Modifier.height(12.dp))

                if (item.aiTopic.isNotBlank()) {
                    ReportLine("Topic", item.aiTopic)
                    ReportLine("Category", item.aiCategory)
                    ReportLine("Language", item.aiLanguage)
                    ReportLine("Suitability", item.aiSuitability)
                    ReportLine("Duplicate Risk", item.aiDuplicateRisk)
                    ReportLine("Copyright Risk", item.aiCopyrightRisk)
                    ReportLine("Audio Summary", item.aiAudioSummary)
                    if (item.aiAnalysisNotes.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = item.aiAnalysisNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (!isUploaded) {
                    GlassPrimaryButton(
                        text = if (isAnalyzing) "Analyzing with Gemini..." else if (item.aiTopic.isBlank()) "Run AI Analysis" else "Re-run AI Analysis",
                        onClick = { onRunAiAnalysis(item) },
                        icon = Icons.Rounded.AutoAwesome,
                        enabled = !isAnalyzing,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "run_ai_analysis_button"
                    )
                }
            }
        }

        // STEP 2: Copyright & Permission Verification Gate
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            imageVector = if (item.canPublish || isUploaded) Icons.Rounded.VerifiedUser else Icons.Rounded.Block,
                            contentDescription = null,
                            tint = if (item.canPublish || isUploaded) glass.connected else glass.warning,
                            modifier = Modifier.size(20.dp)
                        )
                        Text("2 · Copyright & Permission Gate", style = MaterialTheme.typography.titleMedium)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "AI cannot legally establish copyright ownership. You must confirm ownership or licensing before publishing. Publicly visible Reels are NOT copyright-free.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = ownershipConfirmed,
                        onCheckedChange = { if (!isUploaded) ownershipConfirmed = it },
                        enabled = !isUploaded,
                        modifier = Modifier.testTag("ownership_checkbox")
                    )
                    Text(
                        text = "I own this video or hold explicit license/permission to publish it on YouTube.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Contains third-party copyrighted music", style = MaterialTheme.typography.bodySmall)
                    Switch(
                        checked = hasThirdPartyMusic,
                        onCheckedChange = { if (!isUploaded) hasThirdPartyMusic = it },
                        enabled = !isUploaded
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Contains third-party footage/clips", style = MaterialTheme.typography.bodySmall)
                    Switch(
                        checked = hasThirdPartyFootage,
                        onCheckedChange = { if (!isUploaded) hasThirdPartyFootage = it },
                        enabled = !isUploaded
                    )
                }

                OutlinedTextField(
                    value = licenseNotes,
                    onValueChange = { if (!isUploaded) licenseNotes = it },
                    enabled = !isUploaded,
                    label = { Text("License / Permission Reference") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2
                )

                if (!isUploaded) {
                    Spacer(modifier = Modifier.height(12.dp))
                    GlassSecondaryButton(
                        text = if (ownershipConfirmed && !hasThirdPartyMusic && !hasThirdPartyFootage) {
                            "Approve for Publishing"
                        } else {
                            "Save & Block Publishing"
                        },
                        onClick = {
                            val perm = if (ownershipConfirmed && !hasThirdPartyMusic && !hasThirdPartyFootage) {
                                PermissionStatus.OWNED_CONFIRMED
                            } else {
                                PermissionStatus.RESTRICTED_BLOCKED
                            }
                            onSaveRightsCheck(
                                item,
                                ownershipConfirmed,
                                hasThirdPartyMusic,
                                hasThirdPartyFootage,
                                perm,
                                licenseNotes
                            )
                        },
                        icon = Icons.Rounded.VerifiedUser,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "save_rights_button"
                    )
                }
            }
        }

        // STEP 3: AI Metadata Generator
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("3 · AI Metadata Generator", style = MaterialTheme.typography.titleMedium)
                    if (!isUploaded) {
                        GlassSecondaryButton(
                            text = if (isGeneratingMeta) "Working..." else "Generate All",
                            onClick = { onGenerateMetadata(item) },
                            icon = Icons.Rounded.AutoAwesome,
                            enabled = !isGeneratingMeta,
                            testTag = "generate_metadata_button"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                EditableFieldWithRegen(
                    label = "YouTube Shorts Title",
                    value = metaTitle,
                    onValueChange = { metaTitle = it },
                    singleLine = true,
                    enabled = !isUploaded,
                    onRegenerate = { onRegenerateField(item, "title") },
                    regenTag = "regen_title_button"
                )
                Spacer(modifier = Modifier.height(10.dp))
                EditableFieldWithRegen(
                    label = "Description",
                    value = metaDesc,
                    onValueChange = { metaDesc = it },
                    singleLine = false,
                    enabled = !isUploaded,
                    onRegenerate = { onRegenerateField(item, "description") },
                    regenTag = "regen_desc_button"
                )
                Spacer(modifier = Modifier.height(10.dp))
                EditableFieldWithRegen(
                    label = "Hashtags (#Shorts auto-included)",
                    value = metaTags,
                    onValueChange = { metaTags = it },
                    singleLine = true,
                    enabled = !isUploaded,
                    onRegenerate = { onRegenerateField(item, "hashtags") },
                    regenTag = "regen_tags_button"
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = metaKeywords,
                    onValueChange = { metaKeywords = it },
                    enabled = !isUploaded,
                    label = { Text("Keywords (comma-separated)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Privacy Setting",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrivacyOption.entries.forEach { option ->
                        FilterChip(
                            selected = selectedPrivacy == option,
                            onClick = { if (!isUploaded) selectedPrivacy = option },
                            label = { Text(option.label) },
                            enabled = !isUploaded,
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                if (!isUploaded) {
                    Spacer(modifier = Modifier.height(12.dp))
                    GlassSecondaryButton(
                        text = "Save Metadata",
                        onClick = {
                            onSaveMetadata(item, metaTitle, metaDesc, metaTags, metaKeywords, selectedPrivacy)
                        },
                        icon = Icons.Rounded.Save,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "save_metadata_button"
                    )
                }
            }
        }

        // STEP 4: Real YouTube Shorts Resumable Upload
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                elevated = true,
                contentPadding = PaddingValues(18.dp)
            ) {
                Text("4 · Publish to YouTube Shorts", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))

                if (isUploaded && item.youtubeVideoId.isNotBlank()) {
                    StatusPill(text = "CONFIRMED · ID ${item.youtubeVideoId}", tone = BadgeTone.CONNECTED)
                    Spacer(modifier = Modifier.height(10.dp))
                    GlassPrimaryButton(
                        text = "Open on YouTube",
                        onClick = {
                            val intent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://youtube.com/shorts/${item.youtubeVideoId}")
                            )
                            context.startActivity(intent)
                        },
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "open_youtube_short_button"
                    )
                } else {
                    if (item.localUriString.isNullOrBlank()) {
                        Text(
                            text = "Attach an authorized video file from your device before uploading. ReelsFlow never downloads third-party videos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.warning
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        GlassSecondaryButton(
                            text = "Attach Authorized Video File",
                            onClick = {
                                videoAttachLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            icon = Icons.Rounded.VideoFile,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "attach_video_button"
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    if (isUploading || item.statusEnum == VideoPipelineStatus.UPLOADING) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Resumable Upload Progress", style = MaterialTheme.typography.bodySmall)
                            Text("${item.uploadProgress}%", style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { (item.uploadProgress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape),
                            strokeCap = StrokeCap.Round
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    if (!youTubeConnected) {
                        Text(
                            text = "YouTube channel not connected with youtube.upload scope. Connect in Settings before publishing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    GlassPrimaryButton(
                        text = if (isUploading) "Uploading..." else "Upload to YouTube Shorts",
                        onClick = { onUploadToYouTube(item) },
                        icon = Icons.Rounded.CloudUpload,
                        enabled = item.canPublish && !item.localUriString.isNullOrBlank() && youTubeConnected && !isUploading,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "upload_youtube_button"
                    )
                }
            }
        }
    }
}

@Composable
private fun ReportLine(label: String, value: String) {
    if (value.isBlank()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(110.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun EditableFieldWithRegen(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    singleLine: Boolean,
    enabled: Boolean,
    onRegenerate: () -> Unit,
    regenTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            label = { Text(label) },
            singleLine = singleLine,
            maxLines = if (singleLine) 1 else 4,
            modifier = Modifier.weight(1f)
        )
        if (enabled) {
            IconButton(
                onClick = onRegenerate,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .testTag(regenTag)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Regenerate $label")
            }
        }
    }
}
