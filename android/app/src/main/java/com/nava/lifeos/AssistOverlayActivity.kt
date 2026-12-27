package com.nava.lifeos

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nava.lifeos.core.designsystem.NavaGlassSurface
import com.nava.lifeos.core.designsystem.NavaTheme
import com.nava.lifeos.core.designsystem.NavaThemeTokens
import com.nava.lifeos.core.designsystem.NavaVoiceOrb
import com.nava.lifeos.core.designsystem.OrbState
import com.nava.lifeos.ui.NavaViewModel
import com.nova.lifeos.R
import dagger.hilt.android.AndroidEntryPoint

/**
 * Translucent System Default Assistant overlay (ACTION_ASSIST / ACTION_VOICE_COMMAND).
 * Slides a Liquid Glass sheet over any app, opens the mic immediately (<50-80ms),
 * runs any NavaSkill, and supports Auto-Relisten on clarification questions.
 */
@AndroidEntryPoint
class AssistOverlayActivity : AppCompatActivity() {

    @javax.inject.Inject lateinit var voiceManager: com.nava.lifeos.voice.NavaVoiceManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val vm: NavaViewModel = hiltViewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            val voiceState by vm.voiceState.collectAsStateWithLifecycle()
            val messages by vm.chatMessages.collectAsStateWithLifecycle()
            val pending by vm.pendingClarification.collectAsStateWithLifecycle()
            val isPersian = vm.isPersianActive(settings)

            LaunchedEffect(Unit) {
                val hasMic = ContextCompat.checkSelfPermission(
                    this@AssistOverlayActivity,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    vm.voiceManager.setLocaleTag(isPersian)
                    vm.voiceManager.startListening(settings.sttEngine)
                }
            }

            NavaTheme(themeMode = settings.themeMode, isRtl = isPersian) {
                val colors = NavaThemeTokens.colors
                val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val lastReply = messages.lastOrNull { !it.isUser }?.text

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.28f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            vm.voiceManager.onHostPause(cancelRelisten = true)
                            finish()
                        },
                ) {
                    NavaGlassSurface(
                        cornerRadius = 32.dp,
                        isChrome = true,
                        accentRim = voiceState.orbState == OrbState.LISTENING,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = navBottom + 12.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {},
                        contentPadding = PaddingValues(20.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    stringResource(R.string.assist_label),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                )
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(24.dp).clickable {
                                        vm.voiceManager.onHostPause(cancelRelisten = true)
                                        finish()
                                    },
                                )
                            }

                            val headline = when {
                                voiceState.liveTranscript.isNotBlank() -> voiceState.liveTranscript
                                !voiceState.error.isNullOrBlank() -> voiceState.error!!
                                pending != null -> pending!!.prompt
                                lastReply != null -> lastReply
                                else -> stringResource(R.string.hub_listening)
                            }
                            Text(
                                text = headline,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textPrimary,
                            )

                            if (pending != null) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    pending!!.options.forEachIndexed { idx, opt ->
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(colors.glassAccentTint)
                                                .clickable { vm.selectClarificationOption(opt, idx) }
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                        ) {
                                            Text(opt.label, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                                        }
                                    }
                                }
                            }

                            NavaVoiceOrb(
                                state = voiceState.orbState,
                                rmsLevel = voiceState.rmsLevel,
                                contentDesc = stringResource(R.string.hub_tap_to_speak),
                                onClick = { vm.toggleMic() },
                                size = 76.dp,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onPause() {
        voiceManager.onHostPause(cancelRelisten = false)
        super.onPause()
    }
}
