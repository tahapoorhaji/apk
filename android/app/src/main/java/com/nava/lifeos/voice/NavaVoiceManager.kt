package com.nava.lifeos.voice

import android.content.Context
import com.nava.lifeos.core.designsystem.OrbState
import com.nava.lifeos.core.voice.PersianSpeechFormatter
import com.nova.lifeos.voice.AndroidSpeechProvider
import com.nova.lifeos.voice.AndroidTtsProvider
import com.nova.lifeos.voice.NovaAudioRouter
import com.nova.lifeos.voice.SherpaSttProvider
import com.nova.lifeos.voice.SherpaTtsModelManager
import com.nova.lifeos.voice.SherpaTtsProvider
import com.nova.lifeos.voice.SpeechRecognitionProvider
import com.nova.lifeos.voice.TtsProvider
import com.nova.lifeos.voice.VoiceSessionController
import com.nova.lifeos.voice.VoskModelManager
import com.nova.lifeos.voice.VoskSpeechProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class VoiceUiState(
    val orbState: OrbState = OrbState.IDLE,
    val liveTranscript: String = "",
    val rmsLevel: Float = 0f,
    val activeProvider: String = "",
    val activeSttId: String = VoskModelManager.MODEL_FA_042,
    val activeTtsId: String = SherpaTtsModelManager.VOICE_AMIR,
    val lastMicStartMs: Long = -1L,
    val offlineSttReady: Boolean = false,
    val offlineTtsReady: Boolean = false,
    val error: String? = null,
)

/**
 * Single-owner native voice manager powering BOTH NavaHubScreen and AssistOverlayActivity.
 * Fixes every prior cross-screen kill bug, enforces monotonic sessionId checks,
 * pre-warms ONLY the active offline engine, and drives automatic Auto-Relisten after questions!
 */
@Singleton
class NavaVoiceManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val audioRouter = NovaAudioRouter(context)
    private val controller = VoiceSessionController(context, audioRouter)

    private val voskProvider = VoskSpeechProvider(context)
    private val sherpaSttProvider = SherpaSttProvider(context)
    private val androidSpeechProvider = AndroidSpeechProvider(context)
    private val sherpaTtsProvider = SherpaTtsProvider(context)
    private val androidTtsProvider = AndroidTtsProvider(context)

    private val _uiState = MutableStateFlow(VoiceUiState())
    val uiState: StateFlow<VoiceUiState> = _uiState.asStateFlow()

    private val _finalTranscripts = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val finalTranscripts: SharedFlow<String> = _finalTranscripts.asSharedFlow()

    @Volatile private var currentSessionId: Long = 0L
    @Volatile private var pendingRelistenAfterTts: Boolean = false
    @Volatile private var preferredSttMode: String = "auto"
    @Volatile private var persianMode: Boolean = true

    private val ttsListener = object : TtsProvider.PlaybackListener {
        override fun onStart(turnId: Long) {
            _uiState.update { it.copy(orbState = OrbState.SPEAKING, error = null) }
        }

        override fun onComplete(turnId: Long) {
            controller.onTtsFinished(turnId)
            val shouldRelisten = pendingRelistenAfterTts
            pendingRelistenAfterTts = false
            _uiState.update { it.copy(orbState = OrbState.IDLE, rmsLevel = 0f) }
            if (shouldRelisten) {
                scope.launch {
                    delay(280L)
                    startListening(preferredSttMode)
                }
            }
        }

        override fun onError(turnId: Long, message: String) {
            controller.onTtsFinished(turnId)
            val shouldRelisten = pendingRelistenAfterTts
            pendingRelistenAfterTts = false
            _uiState.update { it.copy(orbState = OrbState.IDLE, rmsLevel = 0f, error = message) }
            if (shouldRelisten) {
                scope.launch {
                    delay(320L)
                    startListening(preferredSttMode)
                }
            }
        }
    }

    init {
        sherpaTtsProvider.setPlaybackListener(ttsListener)
        androidTtsProvider.setPlaybackListener(ttsListener)
        refreshModelReadiness()
    }

    fun warmUpActiveEngine() {
        scope.launch {
            refreshModelReadiness()
            val activeStt = VoskModelManager.getActiveModelId(context)
            if (activeStt == VoskModelManager.MODEL_SHENAVA && VoskModelManager.isModelInstalled(context, activeStt)) {
                sherpaSttProvider.warmUpModel()
            } else if (VoskModelManager.isModelInstalled(context, activeStt)) {
                voskProvider.warmUpModel()
            }
            if (SherpaTtsModelManager.isInstalled(context)) {
                sherpaTtsProvider.warmUp()
            }
        }
    }

    fun refreshModelReadiness() {
        val activeStt = VoskModelManager.getActiveModelId(context)
        val activeTts = SherpaTtsModelManager.getActiveVoiceId(context)
        _uiState.update {
            it.copy(
                activeSttId = activeStt,
                activeTtsId = activeTts,
                offlineSttReady = VoskModelManager.isModelInstalled(context),
                offlineTtsReady = SherpaTtsModelManager.isInstalled(context),
            )
        }
    }

    fun setLocaleTag(isPersian: Boolean) {
        persianMode = isPersian
        androidSpeechProvider.setLanguageTag(if (isPersian) "fa-IR" else "en-US")
        androidTtsProvider.setPreferredLocale(if (isPersian) Locale("fa", "IR") else Locale.US)
    }

    fun startListening(sttMode: String = preferredSttMode) {
        preferredSttMode = sttMode
        pendingRelistenAfterTts = false
        refreshModelReadiness()

        val activeId = VoskModelManager.getActiveModelId(context)
        val shenavaReady = VoskModelManager.isModelInstalled(context, VoskModelManager.MODEL_SHENAVA)
        val voskReady = VoskModelManager.isModelInstalled(context, VoskModelManager.MODEL_FA_042) ||
            VoskModelManager.isModelInstalled(context, VoskModelManager.MODEL_FA_05)
        val explicitShenava = activeId == VoskModelManager.MODEL_SHENAVA && shenavaReady
        val offlinePrimary: SpeechRecognitionProvider? = when {
            explicitShenava -> sherpaSttProvider
            voskReady -> voskProvider
            shenavaReady -> sherpaSttProvider
            else -> null
        }

        // Offline-first when installed -> instant capture!
        // When user explicitly selected Shenava, do NOT silently mask errors by switching to Vosk/AndroidSpeech.
        val primary: SpeechRecognitionProvider
        val fallback: SpeechRecognitionProvider?
        if (explicitShenava) {
            primary = sherpaSttProvider
            fallback = null
        } else if (offlinePrimary != null) {
            primary = offlinePrimary
            fallback = androidSpeechProvider
        } else {
            primary = androidSpeechProvider
            fallback = null
        }

        try {
            val sid = controller.startListening(
                primary,
                fallback,
                offlinePrimary != null,
                object : VoiceSessionController.EventSink {
                    override fun onSpeechState(
                        sessionId: Long,
                        state: String,
                        fsmState: VoiceSessionController.State,
                        provider: String,
                    ) {
                        if (sessionId < currentSessionId) return
                        currentSessionId = sessionId
                        if (state == "ended") {
                            _uiState.update { cur ->
                                val nextOrb = if (cur.orbState == OrbState.SPEAKING) OrbState.SPEAKING else OrbState.IDLE
                                cur.copy(orbState = nextOrb, rmsLevel = 0f, activeProvider = provider)
                            }
                        } else if (state == "listening") {
                            _uiState.update { it.copy(orbState = OrbState.LISTENING, activeProvider = provider, error = null) }
                        } else if (state == "processing") {
                            _uiState.update { it.copy(orbState = OrbState.THINKING, rmsLevel = 0f, activeProvider = provider) }
                        } else if (state == "ready") {
                            _uiState.update { it.copy(activeProvider = provider, error = null) }
                        }
                    }

                    override fun onPartial(sessionId: Long, text: String) {
                        if (sessionId < currentSessionId) return
                        _uiState.update { it.copy(liveTranscript = text, orbState = OrbState.LISTENING) }
                    }

                    override fun onResult(sessionId: Long, text: String) {
                        if (sessionId < currentSessionId) return
                        _uiState.update {
                            it.copy(
                                liveTranscript = "",
                                orbState = OrbState.THINKING,
                                rmsLevel = 0f,
                                lastMicStartMs = controller.lastMicStartLatencyMs,
                            )
                        }
                        if (text.isNotBlank()) {
                            _finalTranscripts.tryEmit(text.trim())
                        }
                    }

                    override fun onError(sessionId: Long, code: Int, message: String) {
                        if (sessionId < currentSessionId) return
                        _uiState.update {
                            it.copy(
                                orbState = OrbState.IDLE,
                                rmsLevel = 0f,
                                liveTranscript = "",
                                error = if (code == -4) null else message,
                            )
                        }
                    }

                    override fun onCaptureStarted(sessionId: Long, timestampNs: Long, sampleRate: Int) {
                        if (sessionId < currentSessionId) return
                        _uiState.update {
                            it.copy(
                                orbState = OrbState.LISTENING,
                                lastMicStartMs = controller.lastMicStartLatencyMs,
                                error = null,
                            )
                        }
                    }

                    override fun onRmsLevel(sessionId: Long, rms: Float) {
                        if (sessionId < currentSessionId) return
                        _uiState.update { it.copy(rmsLevel = rms) }
                    }
                },
            )
            currentSessionId = sid
            _uiState.update {
                it.copy(
                    orbState = OrbState.LISTENING,
                    liveTranscript = "",
                    activeProvider = primary.providerName,
                    error = null,
                )
            }
        } catch (se: SecurityException) {
            _uiState.update { it.copy(orbState = OrbState.ERROR, error = se.message) }
        }
    }

    fun stopListening() {
        pendingRelistenAfterTts = false
        controller.stopListening(true)
        _uiState.update { it.copy(orbState = OrbState.IDLE, rmsLevel = 0f) }
    }

    fun speak(text: String, relistenAfter: Boolean = false, spokenOverride: String? = null) {
        val rawToSpeak = spokenOverride?.takeIf { it.isNotBlank() } ?: text
        if (rawToSpeak.isBlank()) {
            if (relistenAfter) startListening(preferredSttMode)
            return
        }
        val finalSpeech = if (persianMode) PersianSpeechFormatter.formatForSpeech(rawToSpeak) else rawToSpeak
        pendingRelistenAfterTts = relistenAfter
        val turnId = controller.bumpTurnId()
        val tts: TtsProvider = if (SherpaTtsModelManager.isInstalled(context)) sherpaTtsProvider else androidTtsProvider
        _uiState.update { it.copy(orbState = OrbState.SPEAKING) }
        controller.speak(tts, finalSpeech, turnId)
    }

    fun stopSpeaking() {
        pendingRelistenAfterTts = false
        controller.stopSpeaking()
        _uiState.update { it.copy(orbState = OrbState.IDLE, rmsLevel = 0f) }
    }

    fun onHostPause() {
        pendingRelistenAfterTts = false
        controller.onHostPause()
        _uiState.update { it.copy(orbState = OrbState.IDLE, rmsLevel = 0f) }
    }

    fun setOrbState(state: OrbState) {
        _uiState.update { it.copy(orbState = state) }
    }
}
