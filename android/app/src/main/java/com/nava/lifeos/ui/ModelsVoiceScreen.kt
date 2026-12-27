package com.nava.lifeos.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nava.lifeos.core.designsystem.NavaGlassSurface
import com.nava.lifeos.core.designsystem.NavaThemeTokens
import com.nava.lifeos.data.JalaliCalendar
import com.nava.lifeos.voice.ModelDownloadProgress
import com.nava.lifeos.voice.ModelKind
import com.nava.lifeos.voice.VoiceCatalog
import com.nava.lifeos.voice.VoiceModelSpec
import com.nova.lifeos.R

@Composable
fun ModelsVoiceScreen(
    isPersian: Boolean,
    models: Map<String, InstalledModelSnapshot>,
    downloads: Map<String, ModelDownloadProgress>,
    onBack: () -> Unit,
    onDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onActivate: (String) -> Unit,
    onDelete: (String) -> Unit,
    onPreviewVoice: (String) -> Unit,
) {
    val colors = NavaThemeTokens.colors
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val sttModels = VoiceCatalog.models.filter { it.kind == ModelKind.STT }
    val ttsModels = VoiceCatalog.models.filter { it.kind == ModelKind.TTS }
    var pendingDeleteSpec by remember { mutableStateOf<VoiceModelSpec?>(null) }

    pendingDeleteSpec?.let { spec ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSpec = null },
            containerColor = colors.background,
            title = {
                Text(stringResource(R.string.models_delete_title), color = colors.textPrimary)
            },
            text = {
                Text(
                    "${if (isPersian) spec.titleFa else spec.titleEn}\n${stringResource(R.string.models_delete_msg)}",
                    color = colors.textSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(spec.id)
                        pendingDeleteSpec = null
                    },
                ) {
                    Text(stringResource(R.string.action_delete), color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSpec = null }) {
                    Text(stringResource(R.string.action_cancel), color = colors.textSecondary)
                }
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = statusTop + 12.dp, bottom = navBottom + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                NavaGlassSurface(
                    cornerRadius = 50.dp,
                    isChrome = true,
                    onClick = onBack,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = colors.textPrimary)
                    }
                }
                Column {
                    Text(stringResource(R.string.models_title), style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
                    Text(stringResource(R.string.models_storage_hint), style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                }
            }
        }

        item {
            Text(
                stringResource(R.string.models_stt_section),
                style = MaterialTheme.typography.titleSmall,
                color = colors.accentMint,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        items(sttModels, key = { it.id }) { spec ->
            ModelCard(
                spec = spec,
                isPersian = isPersian,
                snap = models[spec.id],
                progress = downloads[spec.id],
                onDownload = { onDownload(spec.id) },
                onCancel = { onCancelDownload(spec.id) },
                onActivate = { onActivate(spec.id) },
                onRequestDelete = { pendingDeleteSpec = spec },
                onPreview = null,
            )
        }

        item {
            Text(
                stringResource(R.string.models_tts_section),
                style = MaterialTheme.typography.titleSmall,
                color = colors.accentMint,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        items(ttsModels, key = { it.id }) { spec ->
            ModelCard(
                spec = spec,
                isPersian = isPersian,
                snap = models[spec.id],
                progress = downloads[spec.id],
                onDownload = { onDownload(spec.id) },
                onCancel = { onCancelDownload(spec.id) },
                onActivate = { onActivate(spec.id) },
                onRequestDelete = { pendingDeleteSpec = spec },
                onPreview = { onPreviewVoice(spec.id) },
            )
        }
    }
}

@Composable
private fun ModelCard(
    spec: VoiceModelSpec,
    isPersian: Boolean,
    snap: InstalledModelSnapshot?,
    progress: ModelDownloadProgress?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onActivate: () -> Unit,
    onRequestDelete: () -> Unit,
    onPreview: (() -> Unit)?,
) {
    val colors = NavaThemeTokens.colors
    val haptic = LocalHapticFeedback.current
    val installed = snap?.installed == true
    val active = snap?.active == true
    val downloading = progress?.active == true
    val sizeText = if (installed && snap.sizeBytes > 0L) {
        JalaliCalendar.formatBytes(snap.sizeBytes, isPersian)
    } else {
        if (isPersian) "~${JalaliCalendar.toPersianDigits(spec.approxSizeMb.toString())} مگابایت" else "~${spec.approxSizeMb} MB"
    }

    NavaGlassSurface(
        cornerRadius = 24.dp,
        tint = if (active) colors.glassAccentTint else null,
        accentRim = active,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(
            modifier = Modifier.animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (isPersian) spec.titleFa else spec.titleEn, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Text(if (isPersian) spec.subtitleFa else spec.subtitleEn, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (active) colors.accent.copy(alpha = 0.2f) else colors.divider)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (active) stringResource(R.string.action_active) else sizeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) colors.accentMint else colors.textSecondary,
                    )
                }
            }

            AnimatedContent(
                targetState = downloading,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "modelDownloadSwap",
            ) { isDl ->
                if (isDl) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { ((progress?.percent ?: 0) / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                            color = colors.accent,
                            trackColor = colors.divider,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${progress?.status.orEmpty()} • ${progress?.percent ?: 0}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.accentMint,
                            )
                            Row(
                                modifier = Modifier
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onCancel()
                                    }
                                    .padding(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Rounded.Close, null, tint = colors.danger, modifier = Modifier.size(16.dp))
                                Text(stringResource(R.string.action_cancel), style = MaterialTheme.typography.labelMedium, color = colors.danger)
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val errText = progress?.error
                        if (!errText.isNullOrBlank()) {
                            Text(errText, style = MaterialTheme.typography.labelMedium, color = colors.danger)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!installed) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(colors.accent)
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onDownload()
                                        }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Rounded.Download, null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                                        Text(stringResource(R.string.action_download), style = MaterialTheme.typography.labelLarge, color = colors.onAccent)
                                    }
                                }
                            } else {
                                if (!active) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(colors.accent)
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onActivate()
                                            }
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                    ) {
                                        Text(stringResource(R.string.action_activate), style = MaterialTheme.typography.labelLarge, color = colors.onAccent)
                                    }
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Icon(Icons.Rounded.CheckCircle, null, tint = colors.accentMint, modifier = Modifier.size(18.dp))
                                        Text(sizeText, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                                    }
                                }
                                if (onPreview != null) {
                                    NavaGlassSurface(
                                        cornerRadius = 50.dp,
                                        onClick = onPreview,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                                            Text(stringResource(R.string.action_preview), style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                                        }
                                    }
                                }
                                Box(modifier = Modifier.weight(1f))
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onRequestDelete()
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = stringResource(R.string.action_delete),
                                        tint = colors.danger,
                                        modifier = Modifier.size(22.dp),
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
