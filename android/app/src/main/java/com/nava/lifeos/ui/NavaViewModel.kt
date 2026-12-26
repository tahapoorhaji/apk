package com.nava.lifeos.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nava.lifeos.core.designsystem.AppLanguage
import com.nava.lifeos.core.designsystem.OrbState
import com.nava.lifeos.core.designsystem.ThemeMode
import com.nava.lifeos.core.skills.ClarificationOption
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.PendingClarification
import com.nava.lifeos.core.skills.SkillRegistry
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.data.CallMode
import com.nava.lifeos.data.ChatMessageDao
import com.nava.lifeos.data.ChatMessageEntity
import com.nava.lifeos.data.NavaPreferences
import com.nava.lifeos.data.NavaSettings
import com.nava.lifeos.data.NavigatorApp
import com.nava.lifeos.voice.ModelDownloadBus
import com.nava.lifeos.voice.ModelDownloadProgress
import com.nava.lifeos.voice.ModelDownloadWorker
import com.nava.lifeos.voice.ModelKind
import com.nava.lifeos.voice.NavaVoiceManager
import com.nava.lifeos.voice.VoiceCatalog
import com.nava.lifeos.voice.VoiceUiState
import com.nova.lifeos.voice.SherpaTtsModelManager
import com.nova.lifeos.voice.VoskModelManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject

data class InstalledModelSnapshot(
    val id: String,
    val installed: Boolean,
    val active: Boolean,
    val sizeBytes: Long,
)

@HiltViewModel
class NavaViewModel @Inject constructor(
    application: Application,
    private val preferences: NavaPreferences,
    private val chatDao: ChatMessageDao,
    private val skillRegistry: SkillRegistry,
    val voiceManager: NavaVoiceManager,
) : AndroidViewModel(application) {

    val settings: StateFlow<NavaSettings> = preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NavaSettings())

    val voiceState: StateFlow<VoiceUiState> = voiceManager.uiState

    val chatMessages: StateFlow<List<ChatMessageEntity>> = chatDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadProgress: StateFlow<Map<String, ModelDownloadProgress>> = ModelDownloadBus.state

    private val _pendingClarification = MutableStateFlow<PendingClarification?>(null)
    val pendingClarification: StateFlow<PendingClarification?> = _pendingClarification.asStateFlow()

    private val _models = MutableStateFlow<Map<String, InstalledModelSnapshot>>(emptyMap())
    val models: StateFlow<Map<String, InstalledModelSnapshot>> = _models.asStateFlow()

    init {
        refreshModels()
        viewModelScope.launch {
            voiceManager.finalTranscripts.collect { spoken ->
                processUserUtterance(spoken, speakReply = true)
            }
        }
        viewModelScope.launch {
            ModelDownloadBus.state.collect { map ->
                if (map.values.any { it.status == "ready" && !it.active }) {
                    refreshModels()
                    voiceManager.warmUpActiveEngine()
                }
            }
        }
    }

    fun isPersianActive(s: NavaSettings = settings.value): Boolean = when (s.language) {
        AppLanguage.FA -> true
        AppLanguage.EN -> false
        AppLanguage.AUTO -> Locale.getDefault().language != "en"
    }

    fun toggleMic() {
        val state = voiceState.value.orbState
        if (state == OrbState.LISTENING || state == OrbState.THINKING) {
            voiceManager.stopListening()
        } else if (state == OrbState.SPEAKING) {
            voiceManager.stopSpeaking()
        } else {
            voiceManager.setLocaleTag(isPersianActive())
            voiceManager.startListening(settings.value.sttEngine)
        }
    }

    fun processUserUtterance(raw: String, speakReply: Boolean = true) {
        val text = raw.trim()
        if (text.isEmpty()) return
        val s = settings.value
        val isFa = isPersianActive(s)

        viewModelScope.launch {
            chatDao.insert(ChatMessageEntity(isUser = true, text = text))
            voiceManager.setOrbState(OrbState.THINKING)

            val ctx = DialogContext(
                isPersian = isFa,
                callMode = s.callMode,
                preferredNavigator = s.preferredNavigator,
                pending = _pendingClarification.value,
                disabledSkillIds = s.disabledSkillIds,
            )

            val result = skillRegistry.dispatch(text, ctx)
            when (result) {
                is SkillResult.SpokenReply -> {
                    _pendingClarification.value = null
                    chatDao.insert(
                        ChatMessageEntity(
                            isUser = false,
                            text = result.replyText,
                            cardType = result.card?.type,
                            cardTitle = result.card?.title,
                            cardSubtitle = result.card?.subtitle,
                            cardPayload = result.card?.payload,
                        ),
                    )
                    if (speakReply) {
                        voiceManager.speak(
                            result.replyText,
                            relistenAfter = result.relistenAfter && s.autoRelistenOnQuestion,
                        )
                    } else {
                        voiceManager.setOrbState(OrbState.IDLE)
                    }
                }
                is SkillResult.NeedClarification -> {
                    _pendingClarification.value = result.clarification
                    chatDao.insert(
                        ChatMessageEntity(
                            isUser = false,
                            text = result.prompt,
                            cardType = "clarification",
                            cardTitle = if (isFa) "انتخاب کنید" else "Choose an option",
                            cardSubtitle = result.clarification.options.joinToString(" • ") { it.label },
                        ),
                    )
                    voiceManager.setOrbState(OrbState.CONFIRM)
                    if (speakReply) {
                        voiceManager.speak(result.prompt, relistenAfter = s.autoRelistenOnQuestion)
                    }
                }
                is SkillResult.NotHandled -> {
                    voiceManager.setOrbState(OrbState.IDLE)
                }
            }
        }
    }

    fun selectClarificationOption(option: ClarificationOption, index: Int) {
        val pending = _pendingClarification.value ?: return
        val s = settings.value
        val ctx = DialogContext(
            isPersian = isPersianActive(s),
            callMode = s.callMode,
            preferredNavigator = s.preferredNavigator,
            pending = pending,
            disabledSkillIds = s.disabledSkillIds,
        )
        viewModelScope.launch {
            val res = skillRegistry.dispatchParsed(
                com.nava.lifeos.core.nlu.ParsedUtterance(
                    raw = option.label,
                    prepared = option.label,
                    intent = com.nava.lifeos.core.nlu.UtteranceIntent.FollowUpChoice(index, option.label),
                    confidence = 100,
                ),
                ctx,
            )
            _pendingClarification.value = null
            if (res is SkillResult.SpokenReply) {
                chatDao.insert(
                    ChatMessageEntity(
                        isUser = false,
                        text = res.replyText,
                        cardType = res.card?.type,
                        cardTitle = res.card?.title,
                        cardSubtitle = res.card?.subtitle,
                    ),
                )
                voiceManager.speak(res.replyText, relistenAfter = false)
            }
        }
    }

    fun dismissClarification() {
        _pendingClarification.value = null
        voiceManager.setOrbState(OrbState.IDLE)
    }

    fun replayMessage(text: String) {
        voiceManager.setLocaleTag(isPersianActive())
        voiceManager.speak(text, relistenAfter = false)
    }

    fun copyText(text: String) {
        val ctx = getApplication<Application>()
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Nava", text))
        Toast.makeText(ctx, if (isPersianActive()) "کپی شد" else "Copied", Toast.LENGTH_SHORT).show()
    }

    fun clearChat() {
        viewModelScope.launch {
            chatDao.clearAll()
            _pendingClarification.value = null
        }
    }

    fun refreshModels() {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val activeStt = VoskModelManager.getActiveModelId(ctx)
            val activeTts = SherpaTtsModelManager.getActiveVoiceId(ctx)
            val map = VoiceCatalog.models.associate { spec ->
                val installed = if (spec.kind == ModelKind.STT) {
                    VoskModelManager.isModelInstalled(ctx, spec.id)
                } else {
                    SherpaTtsModelManager.isInstalled(ctx, spec.id)
                }
                val bytes = if (spec.kind == ModelKind.STT) {
                    VoskModelManager.getInstalledBytes(ctx, spec.id)
                } else {
                    SherpaTtsModelManager.getInstalledBytes(ctx, spec.id)
                }
                val active = if (spec.kind == ModelKind.STT) installed && spec.id == activeStt else installed && spec.id == activeTts
                spec.id to InstalledModelSnapshot(spec.id, installed, active, bytes)
            }
            withContext(Dispatchers.Main) {
                _models.value = map
                voiceManager.refreshModelReadiness()
            }
        }
    }

    fun downloadModel(modelId: String) {
        ModelDownloadWorker.enqueue(getApplication(), modelId)
    }

    fun cancelDownload(modelId: String) {
        ModelDownloadWorker.cancel(getApplication(), modelId)
    }

    fun activateModel(modelId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val spec = VoiceCatalog.findById(modelId) ?: return@launch
            if (spec.kind == ModelKind.STT) {
                VoskModelManager.setActiveModelId(ctx, modelId)
            } else {
                SherpaTtsModelManager.setActiveVoiceId(ctx, modelId)
            }
            refreshModels()
            voiceManager.warmUpActiveEngine()
        }
    }

    fun deleteModel(modelId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val spec = VoiceCatalog.findById(modelId) ?: return@launch
            if (spec.kind == ModelKind.STT) {
                VoskModelManager.deleteModel(ctx, modelId)
            } else {
                SherpaTtsModelManager.deleteModel(ctx, modelId)
            }
            refreshModels()
        }
    }

    fun previewVoice(voiceId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            if (SherpaTtsModelManager.isInstalled(ctx, voiceId)) {
                SherpaTtsModelManager.setActiveVoiceId(ctx, voiceId)
                refreshModels()
            }
            val sample = if (isPersianActive()) {
                "سلام! من نوا هستم، دستیار صوتی فارسی و آفلاین تو."
            } else {
                "Hello! I am Nava, your offline Persian voice assistant."
            }
            voiceManager.speak(sample, relistenAfter = false)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch {
            preferences.setLanguage(lang)
            val locales = when (lang) {
                AppLanguage.FA -> LocaleListCompat.forLanguageTags("fa")
                AppLanguage.EN -> LocaleListCompat.forLanguageTags("en")
                AppLanguage.AUTO -> LocaleListCompat.getEmptyLocaleList()
            }
            AppCompatDelegate.setApplicationLocales(locales)
            voiceManager.setLocaleTag(lang != AppLanguage.EN)
        }
    }

    fun setNavigator(nav: NavigatorApp) {
        viewModelScope.launch { preferences.setNavigator(nav) }
    }

    fun setCallMode(mode: CallMode) {
        viewModelScope.launch { preferences.setCallMode(mode) }
    }

    fun setAutoRelisten(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoRelisten(enabled) }
    }
}
