package com.nava.lifeos.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nava.lifeos.core.backup.NavaBackupHelper
import com.nava.lifeos.core.designsystem.AppLanguage
import com.nava.lifeos.core.designsystem.OrbState
import com.nava.lifeos.core.designsystem.ThemeMode
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.PersonalLexiconStore
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ClarificationOption
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.DialogStateManager
import com.nava.lifeos.core.skills.PendingClarification
import com.nava.lifeos.core.skills.SkillRegistry
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.core.voice.PersianSpeechFormatter
import com.nava.lifeos.data.CallMode
import com.nava.lifeos.data.ChatMessageDao
import com.nava.lifeos.data.ChatMessageEntity
import com.nava.lifeos.data.EmergencyContact
import com.nava.lifeos.data.NavaDatabase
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
import com.nova.lifeos.R
import com.nova.lifeos.mcp.CapabilityDiscovery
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
    private val database: NavaDatabase,
    private val chatDao: ChatMessageDao,
    private val dialogStateManager: DialogStateManager,
    private val personalLexiconStore: PersonalLexiconStore,
    private val skillRegistry: SkillRegistry,
    val voiceManager: NavaVoiceManager,
) : AndroidViewModel(application) {

    val settings: StateFlow<NavaSettings> = preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NavaSettings())

    val voiceState: StateFlow<VoiceUiState> = voiceManager.uiState

    val chatMessages: StateFlow<List<ChatMessageEntity>> = chatDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadProgress: StateFlow<Map<String, ModelDownloadProgress>> = ModelDownloadBus.state

    /** Single shared @Singleton pending clarification state across MainActivity & AssistOverlayActivity! */
    val pendingClarification: StateFlow<PendingClarification?> = dialogStateManager.pending

    private val _models = MutableStateFlow<Map<String, InstalledModelSnapshot>>(emptyMap())
    val models: StateFlow<Map<String, InstalledModelSnapshot>> = _models.asStateFlow()

    init {
        refreshModels()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { CapabilityDiscovery.discover(getApplication(), false) }
        }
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
            val isFa = isPersianActive()
            if (!voiceState.value.offlineSttReady) {
                Toast.makeText(
                    getApplication(),
                    getApplication<Application>().getString(R.string.onboarding_mic_toast),
                    Toast.LENGTH_LONG,
                ).show()
            }
            voiceManager.setLocaleTag(isFa)
            voiceManager.startListening(settings.value.sttEngine)
        }
    }

    fun downloadRecommendedModels() {
        val app = getApplication<Application>()
        if (!voiceState.value.offlineSttReady) {
            ModelDownloadWorker.enqueue(app, VoskModelManager.MODEL_FA_042)
        }
        if (!voiceState.value.offlineTtsReady) {
            ModelDownloadWorker.enqueue(app, SherpaTtsModelManager.VOICE_AMIR)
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

            val ctx = buildDialogContext(s, isFa)
            val result = skillRegistry.dispatch(text, ctx)
            handleSkillResult(result, s, isFa, speakReply, sourceUtterance = text)
        }
    }

    fun selectClarificationOption(option: ClarificationOption, index: Int) {
        val pending = dialogStateManager.activePending() ?: return
        val s = settings.value
        val isFa = isPersianActive(s)

        // If user picked an ambiguous semantic suggestion chip, record learning & dispatch cleanly
        if (pending.originalSkillId == "semantic_clarify") {
            personalLexiconStore.recordConfirmedUtterance(pending.actionPayload, option.payload)
            dialogStateManager.clearPending()
            processUserUtterance(option.label, speakReply = true)
            return
        }

        val ctx = buildDialogContext(s, isFa, overridePending = pending)
        viewModelScope.launch {
            val replyToken = when {
                option.payload == "ALL" -> "ALL"
                option.payload == "READ_MORE" -> "READ_MORE"
                option.lastFourHint.isNotBlank() -> option.lastFourHint
                else -> option.label
            }
            val res = skillRegistry.dispatchParsed(
                ParsedUtterance(
                    raw = option.label,
                    prepared = replyToken,
                    intent = UtteranceIntent.FollowUpChoice(
                        index = if (option.lastFourHint.isNotBlank() && pending.options.any { it.subOptions.isNotEmpty() }) null else index,
                        text = replyToken,
                    ),
                    confidence = 100,
                ),
                ctx,
            )
            dialogStateManager.clearPending()
            handleSkillResult(res, s, isFa, speakReply = true)
        }
    }

    private suspend fun handleSkillResult(
        result: SkillResult,
        s: NavaSettings,
        isFa: Boolean,
        speakReply: Boolean,
        sourceUtterance: String = "",
    ) {
        when (result) {
            is SkillResult.SpokenReply -> {
                dialogStateManager.clearPending()
                val cardType = result.card?.type
                if (sourceUtterance.isNotBlank() && !cardType.isNullOrBlank()) {
                    personalLexiconStore.recordConfirmedUtterance(sourceUtterance, cardType)
                }
                chatDao.insert(
                    ChatMessageEntity(
                        isUser = false,
                        text = result.replyText,
                        spokenText = result.spokenText ?: if (isFa) PersianSpeechFormatter.formatForSpeech(result.replyText) else result.replyText,
                        cardType = result.card?.type,
                        cardTitle = result.card?.title,
                        cardSubtitle = result.card?.subtitle,
                        cardPayload = result.card?.url?.ifBlank { result.card.payload },
                    ),
                )
                if (speakReply && s.voiceRepliesEnabled) {
                    voiceManager.speak(
                        text = result.replyText,
                        relistenAfter = result.relistenAfter && s.autoRelistenOnQuestion,
                        spokenOverride = result.spokenText,
                    )
                } else {
                    voiceManager.setOrbState(OrbState.IDLE)
                }
            }
            is SkillResult.NeedClarification -> {
                dialogStateManager.setPending(result.clarification)
                chatDao.insert(
                    ChatMessageEntity(
                        isUser = false,
                        text = result.prompt,
                        spokenText = result.spokenText ?: if (isFa) PersianSpeechFormatter.formatForSpeech(result.prompt) else result.prompt,
                        cardType = result.card?.type ?: "clarification",
                        cardTitle = result.card?.title ?: if (isFa) "انتخاب کنید" else "Choose an option",
                        cardSubtitle = result.card?.subtitle ?: result.clarification.options.joinToString(" • ") { it.label },
                        cardPayload = result.card?.url?.ifBlank { result.card.payload },
                    ),
                )
                voiceManager.setOrbState(OrbState.CONFIRM)
                if (speakReply && s.voiceRepliesEnabled) {
                    voiceManager.speak(
                        text = result.prompt,
                        relistenAfter = s.autoRelistenOnQuestion,
                        spokenOverride = result.spokenText,
                    )
                }
            }
            is SkillResult.NotHandled -> {
                voiceManager.setOrbState(OrbState.IDLE)
            }
        }
    }

    private fun buildDialogContext(
        s: NavaSettings,
        isFa: Boolean,
        overridePending: PendingClarification? = dialogStateManager.activePending(),
    ): DialogContext = DialogContext(
        isPersian = isFa,
        callMode = s.callMode,
        preferredNavigator = s.preferredNavigator,
        defaultWeatherCity = s.defaultWeatherCity,
        pending = overridePending,
        disabledSkillIds = s.disabledSkillIds,
        emergencyContactName = s.emergencyContactName,
        emergencyContactNumber = s.emergencyContactNumber,
        emergencyContacts = s.emergencyContacts,
        sosCustomMessage = s.sosCustomMessage,
        sosIncludeGps = s.sosIncludeGps,
    )

    fun dismissClarification() {
        dialogStateManager.clearPending()
        voiceManager.setOrbState(OrbState.IDLE)
    }

    /** Replays saved spokenText so phone endings / OTPs / shortcodes NEVER re-read as thousands/millions! */
    fun replayMessage(msg: ChatMessageEntity) {
        val isFa = isPersianActive()
        voiceManager.setLocaleTag(isFa)
        val spoken = msg.spokenText?.takeIf { it.isNotBlank() }
            ?: if (isFa) PersianSpeechFormatter.formatForSpeech(msg.text) else msg.text
        voiceManager.speak(msg.text, relistenAfter = false, spokenOverride = spoken)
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
            dialogStateManager.clearPending()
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

    fun downloadModel(modelId: String) = ModelDownloadWorker.enqueue(getApplication(), modelId)
    fun cancelDownload(modelId: String) = ModelDownloadWorker.cancel(getApplication(), modelId)

    fun activateModel(modelId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val spec = VoiceCatalog.findById(modelId) ?: return@launch
            if (spec.kind == ModelKind.STT) VoskModelManager.setActiveModelId(ctx, modelId)
            else SherpaTtsModelManager.setActiveVoiceId(ctx, modelId)
            refreshModels()
            voiceManager.warmUpActiveEngine()
        }
    }

    fun deleteModel(modelId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val spec = VoiceCatalog.findById(modelId) ?: return@launch
            if (spec.kind == ModelKind.STT) VoskModelManager.deleteModel(ctx, modelId)
            else SherpaTtsModelManager.deleteModel(ctx, modelId)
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
                "سلام! من نوا هستم، دستیار صوتی فارسی و کاملاً آفلاین تو."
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

    fun setVoiceRepliesEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setVoiceRepliesEnabled(enabled) }
    }

    fun setChargingReminderEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setChargingReminderEnabled(enabled) }
    }

    fun setFullChargeThreshold(percent: Int) {
        viewModelScope.launch { preferences.setFullChargeThreshold(percent) }
    }

    fun setLowBatteryReminderEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setLowBatteryReminderEnabled(enabled) }
    }

    fun setDefaultWeatherCity(city: String) {
        viewModelScope.launch {
            preferences.setDefaultWeatherCity(city)
            Toast.makeText(
                getApplication(),
                if (isPersianActive()) "شهر پیش‌فرض ذخیره شد" else "Default weather city saved",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun setEmergencyContacts(contacts: List<EmergencyContact>, customMessage: String) {
        viewModelScope.launch {
            preferences.setEmergencyContacts(contacts, customMessage)
            Toast.makeText(
                getApplication(),
                if (isPersianActive()) "تنظیمات اضطراری ذخیره شد" else "Emergency settings saved",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun setSosIncludeGps(enabled: Boolean) {
        viewModelScope.launch { preferences.setSosIncludeGps(enabled) }
    }

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val json = NavaBackupHelper.exportToJson(database, includeChat = false)
                    ctx.contentResolver.openOutputStream(uri)?.use { os ->
                        os.write(json.toByteArray(Charsets.UTF_8))
                    }
                    true
                }.getOrDefault(false)
            }
            Toast.makeText(
                ctx,
                if (ok) {
                    if (isPersianActive()) "فایل پشتیبان با موفقیت ذخیره شد" else "Backup exported successfully"
                } else {
                    if (isPersianActive()) "خطا در ذخیره فایل پشتیبان" else "Backup export failed"
                },
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val summary = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = ctx.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: return@runCatching null
                    NavaBackupHelper.importFromJson(database, raw)
                }.getOrNull()
            }
            Toast.makeText(
                ctx,
                if (summary != null) {
                    if (isPersianActive()) {
                        "بازیابی انجام شد (${summary.tasks} کار، ${summary.events} رویداد، ${summary.memories} حافظه، ${summary.financeEntries} مالی)"
                    } else {
                        "Restored ${summary.tasks} tasks, ${summary.events} events, ${summary.memories} memories"
                    }
                } else {
                    if (isPersianActive()) "فایل پشتیبان نامعتبر بود" else "Invalid backup file"
                },
                Toast.LENGTH_LONG,
            ).show()
        }
    }
}
