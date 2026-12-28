package com.nava.lifeos.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nava.lifeos.core.designsystem.NavaGlassSurface
import com.nava.lifeos.core.designsystem.NavaThemeTokens
import com.nava.lifeos.core.designsystem.NavaVoiceOrb
import com.nava.lifeos.core.designsystem.OrbState
import com.nava.lifeos.core.designsystem.horizontalFadingEdge
import com.nava.lifeos.core.designsystem.verticalFadingEdge
import com.nava.lifeos.core.skills.ClarificationOption
import com.nava.lifeos.core.skills.PendingClarification
import com.nava.lifeos.data.ChatMessageEntity
import com.nava.lifeos.voice.ModelDownloadProgress
import com.nava.lifeos.voice.VoiceUiState
import com.nova.lifeos.R
import com.nova.lifeos.voice.SherpaTtsModelManager
import com.nova.lifeos.voice.VoskModelManager

private data class QuickPrompt(val labelFa: String, val labelEn: String, val commandFa: String, val commandEn: String, val icon: ImageVector)

private val QUICK_PROMPTS = listOf(
    QuickPrompt("بریم برج میلاد", "Milad Tower", "بریم برج میلاد", "Navigate to Milad Tower", Icons.Rounded.Navigation),
    QuickPrompt("دروازه چیه؟", "Wikipedia", "دروازه چیه؟", "What is a gate?", Icons.Rounded.Language),
    QuickPrompt("آب‌وهوا", "Weather", "هوا چطوره؟", "What's the weather?", Icons.Rounded.Cloud),
    QuickPrompt("آلارم ۷ و نیم", "Alarm 7:30", "آلارم ساعت ۷ و نیم بذار", "Set alarm for 7:30 AM", Icons.Rounded.Alarm),
    QuickPrompt("۲۵ دقیقه تمرکز", "Focus 25m", "۲۵ دقیقه تمرکز بذار", "Start 25 min focus timer", Icons.Rounded.Timer),
    QuickPrompt("پیامک‌های جدید", "Unread SMS", "پیام‌هامو بخون", "Read my unread SMS", Icons.Rounded.Sms),
    QuickPrompt("تخفیف ۱۵٪", "15% discount", "۱۵ درصد تخفیف روی ۴ میلیون چقدر میشه؟", "15% discount on 4000000", Icons.Rounded.Calculate),
    QuickPrompt("دنگ ۴ نفر", "Split bill", "دنگ ۴ نفر روی ۱ میلیون و ۲۰۰ هزار تومن چقدره؟", "Split 1200000 by 4", Icons.Rounded.AccountBalance),
    QuickPrompt("پخش موسیقی", "Play music", "آهنگ چاوشی بذار", "Play music", Icons.Rounded.MusicNote),
)

@Composable
fun NavaHubScreen(
    isPersian: Boolean,
    voiceState: VoiceUiState,
    messages: List<ChatMessageEntity>,
    pendingClarification: PendingClarification?,
    downloads: Map<String, ModelDownloadProgress>,
    onToggleMic: () -> Unit,
    onSendText: (String) -> Unit,
    onSelectOption: (ClarificationOption, Int) -> Unit,
    onAutoDownloadRecommended: () -> Unit,
    onReplay: (ChatMessageEntity) -> Unit,
    onCopy: (String) -> Unit,
    onClearChat: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val colors = NavaThemeTokens.colors
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imeBottomPx = WindowInsets.ime.getBottom(density)

    LaunchedEffect(
        imeBottomPx,
        messages.size,
        voiceState.liveTranscript,
        pendingClarification != null,
        voiceState.error,
    ) {
        val total = listState.layoutInfo.totalItemsCount
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Conversation Column shrinks cleanly ABOVE Bottom Composer Dock & soft keyboard!
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalFadingEdge(top = 34.dp, bottom = 24.dp)
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(
                    top = statusTop + 96.dp,
                    bottom = 12.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!voiceState.offlineSttReady || !voiceState.offlineTtsReady) {
                    item(key = "missing_model_onboarding") {
                        MissingModelOnboardingCard(
                            isPersian = isPersian,
                            missingStt = !voiceState.offlineSttReady,
                            missingTts = !voiceState.offlineTtsReady,
                            sttProgress = downloads[VoskModelManager.MODEL_FA_042],
                            ttsProgress = downloads[SherpaTtsModelManager.VOICE_AMIR],
                            onAutoDownload = onAutoDownloadRecommended,
                            onOpenModels = onOpenModels,
                        )
                    }
                }

                if (messages.isEmpty() && voiceState.liveTranscript.isBlank()) {
                    item(key = "empty_hero") {
                        EmptyHubHero(
                            isPersian = isPersian,
                            onTryPrompt = { onSendText(it) },
                        )
                    }
                }

                // Stable globally-unique keys with NO conflicting animateItem() against transient chips/errors!
                items(messages, key = { "msg_${it.id}" }) { msg ->
                    ChatBubbleRow(
                        msg = msg,
                        onReplay = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onReplay(msg)
                        },
                        onCopy = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCopy(msg.text)
                        },
                        onOpenUrl = { url ->
                            if (url.startsWith("https://") || url.startsWith("http://")) {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                            }
                        },
                        onOpenNotificationAccess = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        },
                    )
                }

                if (voiceState.liveTranscript.isNotBlank()) {
                    item(key = "live_partial") {
                        NavaGlassSurface(
                            cornerRadius = 22.dp,
                            tint = colors.glassAccentTint,
                            accentRim = true,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(R.string.hub_listening),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.accentMint,
                                )
                                Text(
                                    text = voiceState.liveTranscript,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.textPrimary,
                                )
                            }
                        }
                    }
                }

                if (!voiceState.error.isNullOrBlank()) {
                    item(key = "voice_error") {
                        NavaGlassSurface(
                            cornerRadius = 18.dp,
                            tint = colors.danger.copy(alpha = 0.16f),
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = voiceState.error,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.danger,
                            )
                        }
                    }
                }
            }

            // Dedicated non-colliding clarification tray ABOVE bottom dock (eliminates LazyColumn overlap bug permanently!)
            AnimatedVisibility(
                visible = pendingClarification != null,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                pendingClarification?.let { pending ->
                    ClarificationChipsCard(
                        pending = pending,
                        onPick = onSelectOption,
                    )
                }
            }

            // Bottom Composer Dock docked cleanly below LazyColumn (never overlaps messages!)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = if (imeBottomPx > 0) 10.dp else navBottom + 12.dp,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedContent(
                    targetState = voiceState.orbState,
                    transitionSpec = {
                        (slideInVertically { it / 2 } + fadeIn()) togetherWith
                            (slideOutVertically { -it / 2 } + fadeOut())
                    },
                    label = "statusPill",
                ) { st ->
                    if (st != OrbState.IDLE) {
                        Text(
                            text = when (st) {
                                OrbState.LISTENING -> stringResource(R.string.hub_listening)
                                OrbState.THINKING -> stringResource(R.string.hub_thinking)
                                OrbState.SPEAKING -> stringResource(R.string.hub_speaking)
                                OrbState.CONFIRM -> if (isPersian) "منتظر انتخاب شما…" else "Waiting for your choice…"
                                else -> ""
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accentMint,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    } else {
                        Spacer(Modifier.height(2.dp))
                    }
                }

                NavaGlassSurface(
                    cornerRadius = 32.dp,
                    isChrome = true,
                    accentRim = voiceState.orbState == OrbState.LISTENING,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (draft.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.hub_input_hint),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = draft,
                                onValueChange = { draft = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                                cursorBrush = SolidColor(colors.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (draft.isNotBlank()) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSendText(draft)
                                            draft = ""
                                        }
                                    },
                                ),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            )
                        }

                        AnimatedContent(
                            targetState = draft.isNotBlank(),
                            transitionSpec = {
                                (scaleIn(spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.72f)) + fadeIn()) togetherWith
                                    (scaleOut(spring(stiffness = Spring.StiffnessMedium)) + fadeOut())
                            },
                            label = "sendOrOrb",
                        ) { hasText ->
                            if (hasText) {
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(colors.accent)
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSendText(draft)
                                            draft = ""
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = stringResource(R.string.action_send),
                                        tint = colors.onAccent,
                                    )
                                }
                            } else {
                                NavaVoiceOrb(
                                    state = voiceState.orbState,
                                    rmsLevel = voiceState.rmsLevel,
                                    contentDesc = stringResource(R.string.hub_tap_to_speak),
                                    onClick = onToggleMic,
                                    size = 56.dp,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Smooth Top Obsidian Scrim behind Floating Header so scrolled chat bubbles NEVER clash with icons!
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(statusTop + 92.dp)
                .background(
                    Brush.verticalGradient(
                        0.0f to colors.background,
                        0.68f to colors.background.copy(alpha = 0.96f),
                        1.0f to Color.Transparent,
                    ),
                ),
        )

        // Floating Liquid Glass Top Chrome
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = statusTop + 10.dp, start = 16.dp, end = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavaGlassSurface(
                cornerRadius = 28.dp,
                isChrome = true,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_splash_logo),
                        contentDescription = stringResource(R.string.app_name),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(28.dp)
                            .aspectRatio(1f)
                            .clip(CircleShape),
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (voiceState.offlineSttReady) colors.accent.copy(alpha = 0.18f)
                                else colors.warning.copy(alpha = 0.18f),
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = stringResource(
                                if (voiceState.offlineSttReady) R.string.hub_status_offline_ready
                                else R.string.hub_status_online_fallback,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (voiceState.offlineSttReady) colors.accentMint else colors.warning,
                            maxLines = 1,
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (messages.isNotEmpty()) {
                    TopGlassIconButton(
                        icon = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.action_clear_chat),
                        onClick = onClearChat,
                    )
                }
                TopGlassIconButton(
                    icon = Icons.Rounded.GraphicEq,
                    contentDescription = stringResource(R.string.nav_models),
                    onClick = onOpenModels,
                )
                TopGlassIconButton(
                    icon = Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.nav_settings),
                    onClick = onOpenSettings,
                )
            }
        }
    }
}

@Composable
private fun TopGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colors = NavaThemeTokens.colors
    NavaGlassSurface(
        cornerRadius = 50.dp,
        isChrome = true,
        onClick = onClick,
        modifier = Modifier.size(44.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDescription, tint = colors.textPrimary, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
private fun EmptyHubHero(
    modifier: Modifier = Modifier,
    isPersian: Boolean,
    onTryPrompt: (String) -> Unit,
) {
    val colors = NavaThemeTokens.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_splash_logo),
            contentDescription = stringResource(R.string.app_name),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(96.dp)
                .aspectRatio(1f),
        )
        Text(
            text = stringResource(R.string.hub_empty_title),
            style = MaterialTheme.typography.headlineLarge,
            color = colors.textPrimary,
        )
        Text(
            text = stringResource(R.string.hub_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalFadingEdge(edgeWidth = 28.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            QUICK_PROMPTS.forEach { qp ->
                NavaGlassSurface(
                    cornerRadius = 20.dp,
                    tint = colors.glassAccentTint,
                    onClick = { onTryPrompt(if (isPersian) qp.commandFa else qp.commandEn) },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(qp.icon, contentDescription = null, tint = colors.accentMint, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (isPersian) qp.labelFa else qp.labelEn,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textPrimary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubbleRow(
    modifier: Modifier = Modifier,
    msg: ChatMessageEntity,
    onReplay: () -> Unit,
    onCopy: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenNotificationAccess: () -> Unit,
) {
    val colors = NavaThemeTokens.colors
    val cardUrl = msg.cardPayload?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    val isNotifAccessCard = msg.cardType == "settings_notif" || msg.cardPayload == "action:notification_settings"
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (msg.isUser) Arrangement.Start else Arrangement.End,
    ) {
        NavaGlassSurface(
            cornerRadius = 22.dp,
            tint = if (msg.isUser) colors.glassAccentTint else null,
            accentRim = msg.isUser,
            modifier = Modifier.widthIn(max = 316.dp),
            contentPadding = PaddingValues(horizontal = 15.dp, vertical = 11.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = msg.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textPrimary,
                )
                if (!msg.cardTitle.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.background.copy(alpha = 0.35f))
                            .let { mod ->
                                when {
                                    isNotifAccessCard -> mod.clickable { onOpenNotificationAccess() }
                                    cardUrl != null -> mod.clickable { onOpenUrl(cardUrl) }
                                    else -> mod
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = when (msg.cardType) {
                                "alarm", "timer", "reminder" -> Icons.Rounded.Alarm
                                "focus" -> Icons.Rounded.Timer
                                "calendar" -> Icons.Rounded.CalendarMonth
                                "task" -> Icons.Rounded.TaskAlt
                                "sos" -> Icons.Rounded.WarningAmber
                                "otp" -> Icons.Rounded.Key
                                "bank" -> Icons.Rounded.AccountBalance
                                "call" -> Icons.Rounded.Call
                                "navigation" -> Icons.Rounded.Navigation
                                "music" -> Icons.Rounded.MusicNote
                                "sms_read", "sms_send" -> Icons.Rounded.Sms
                                "email" -> Icons.Rounded.Email
                                "battery" -> Icons.Rounded.BatteryChargingFull
                                "settings" -> Icons.Rounded.Settings
                                "math" -> Icons.Rounded.Calculate
                                "weather" -> Icons.Rounded.Cloud
                                "knowledge", "web", "market" -> Icons.Rounded.Language
                                "memory", "routine" -> Icons.Rounded.Bookmark
                                "notifications", "settings_notif" -> Icons.Rounded.Notifications
                                else -> Icons.Rounded.AutoAwesome
                            },
                            contentDescription = null,
                            tint = colors.accentMint,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = msg.cardTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!msg.cardSubtitle.isNullOrBlank()) {
                                Text(
                                    text = msg.cardSubtitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (cardUrl != null || isNotifAccessCard) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = colors.accentMint, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                if (!msg.isUser) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onReplay)
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = colors.accentMint, modifier = Modifier.size(18.dp))
                            Text(stringResource(R.string.action_replay), style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                        }
                        Row(
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onCopy)
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, tint = colors.textMuted, modifier = Modifier.size(16.dp))
                            Text(stringResource(R.string.action_copy), style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClarificationChipsCard(
    modifier: Modifier = Modifier,
    pending: PendingClarification,
    onPick: (ClarificationOption, Int) -> Unit,
) {
    val colors = NavaThemeTokens.colors
    NavaGlassSurface(
        cornerRadius = 22.dp,
        tint = colors.warning.copy(alpha = 0.14f),
        accentRim = true,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            pending.options.forEachIndexed { idx, opt ->
                NavaGlassSurface(
                    cornerRadius = 16.dp,
                    onClick = { onPick(opt, idx) },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(opt.label, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                                if (opt.subtitle.isNotBlank()) {
                                    Text(
                                        opt.subtitle,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.textSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${idx + 1}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.accentMint,
                            )
                        }
                        if (opt.subOptions.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                opt.subOptions.forEachIndexed { subIdx, sub ->
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 36.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(colors.accent.copy(alpha = 0.18f))
                                            .clickable { onPick(sub, subIdx) }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = sub.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.accentMint,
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
}

@Composable
private fun MissingModelOnboardingCard(
    modifier: Modifier = Modifier,
    isPersian: Boolean,
    missingStt: Boolean,
    missingTts: Boolean,
    sttProgress: ModelDownloadProgress?,
    ttsProgress: ModelDownloadProgress?,
    onAutoDownload: () -> Unit,
    onOpenModels: () -> Unit,
) {
    val colors = NavaThemeTokens.colors
    val haptic = LocalHapticFeedback.current
    val downloading = sttProgress?.active == true || ttsProgress?.active == true
    val pct = listOfNotNull(
        sttProgress?.takeIf { it.active }?.percent,
        ttsProgress?.takeIf { it.active }?.percent,
    ).let { list -> if (list.isEmpty()) 0 else list.sum() / list.size }

    val missingParts = buildList {
        if (missingStt) add(if (isPersian) "تشخیص گفتار آفلاین (وسک ۰.۴۲)" else "Offline Speech Recognition (Vosk 0.42)")
        if (missingTts) add(if (isPersian) "صدای فارسی آفلاین (امیر)" else "Offline Persian Voice (Amir)")
    }.joinToString(if (isPersian) " و " else " & ")

    NavaGlassSurface(
        cornerRadius = 24.dp,
        tint = colors.warning.copy(alpha = 0.13f),
        accentRim = true,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.Download, null, tint = colors.warning, modifier = Modifier.size(20.dp))
                Text(
                    text = stringResource(R.string.onboarding_missing_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                )
            }
            Text(
                text = if (isPersian) {
                    "برای کارکرد ۱۰۰٪ آفلاین نوا، باید $missingParts دانلود شود."
                } else {
                    "To use Nava 100% offline, download $missingParts."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            if (downloading) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { (pct / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                        color = colors.accent,
                        trackColor = colors.divider,
                    )
                    Text(
                        text = if (isPersian) "در حال دانلود مدل پیشنهادی… $pct٪" else "Downloading recommended model… $pct%",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accentMint,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(colors.accent)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onAutoDownload()
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_auto_download),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onAccent,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(colors.divider)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenModels()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.onboarding_choose_other),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textPrimary,
                        )
                    }
                }
            }
        }
    }
}
