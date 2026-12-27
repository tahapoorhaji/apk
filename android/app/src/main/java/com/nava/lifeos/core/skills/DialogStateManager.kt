package com.nava.lifeos.core.skills

import com.nava.lifeos.core.nlu.PersianNormalizer
import com.nava.lifeos.core.nlu.UtteranceIntent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class LastActionContext(
    val domain: String,
    val targetName: String = "",
    val targetValue: String = "",
    val timestampMs: Long = System.currentTimeMillis(),
) {
    fun isFresh(nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs - timestampMs <= TTL_MS

    companion object {
        const val TTL_MS = 120_000L // 2 minutes short-term pronoun memory
    }
}

/**
 * Shared @Singleton Dialog & Short-Term Memory Manager across MainActivity AND AssistOverlayActivity.
 *  - PendingClarification expiration timer starts ONLY AFTER TTS finishes speaking (onTtsEnded()).
 *  - Extends timeout on every retry.
 *  - Tracks 2-minute pronoun memory ("خاموشش کن", "بیشترش کن", "بعدی", "بهش پیام بده رسیدم").
 *  - Handles confirmation edits ("نه بگو دارم میام" -> modify pending message body).
 */
@Singleton
class DialogStateManager @Inject constructor() {

    private val _pending = MutableStateFlow<PendingClarification?>(null)
    val pending: StateFlow<PendingClarification?> = _pending.asStateFlow()

    @Volatile private var lastAction: LastActionContext? = null

    fun setPending(clarification: PendingClarification?) {
        // Keep alive generously until TTS ends, where onTtsEnded() arms the crisp 35s follow-up window.
        _pending.value = clarification?.copy(
            expiresAtMs = System.currentTimeMillis() + PRE_TTS_HOLD_MS,
        )
    }

    fun onTtsEnded(nowMs: Long = System.currentTimeMillis()) {
        val cur = _pending.value ?: return
        _pending.value = cur.copy(expiresAtMs = nowMs + POST_TTS_WINDOW_MS)
    }

    fun extendPending(nowMs: Long = System.currentTimeMillis()) {
        val cur = _pending.value ?: return
        _pending.value = cur.copy(expiresAtMs = nowMs + POST_TTS_WINDOW_MS)
    }

    fun activePending(nowMs: Long = System.currentTimeMillis()): PendingClarification? {
        val cur = _pending.value ?: return null
        if (nowMs >= cur.expiresAtMs) {
            _pending.value = null
            return null
        }
        return cur
    }

    fun clearPending() {
        _pending.value = null
    }

    fun recordAction(domain: String, targetName: String = "", targetValue: String = "") {
        lastAction = LastActionContext(
            domain = domain,
            targetName = targetName,
            targetValue = targetValue,
            timestampMs = System.currentTimeMillis(),
        )
    }

    fun getLastAction(nowMs: Long = System.currentTimeMillis()): LastActionContext? {
        val a = lastAction ?: return null
        return if (a.isFresh(nowMs)) a else null
    }

    /**
     * Resolves short-term pronoun follow-ups ("خاموشش کن", "بیشترش کن", "بعدی", "بهش پیام بده رسیدم", "نه بگو ...").
     */
    fun resolveContextualFollowUp(rawInput: String, nowMs: Long = System.currentTimeMillis()): UtteranceIntent? {
        // Keep Persian word "نه" ("no") intact instead of turning it into "9"!
        val prepared = PersianNormalizer.repairAndSplitClitics(rawInput)
        if (prepared.isEmpty()) return null

        val pendingNow = activePending(nowMs)
        // Edit-confirm flow: "نه بگو دارم میام" while confirming SMS/messenger/SOS
        if (pendingNow != null && (pendingNow.kind == ClarificationKind.CONFIRM_ACTION || pendingNow.originalSkillId in setOf("sms", "messenger"))) {
            Regex("^(?:نه\\s+)?(?:بگو|بنویس|تغییر بده به|متنشو بکن)\\s+(.+)$").find(prepared)?.let { m ->
                return UtteranceIntent.FollowUpChoice(index = null, text = "EDIT:${m.groupValues[1].trim()}")
            }
        }
        // Wikipedia READ_MORE follow-up
        if (pendingNow != null && pendingNow.kind == ClarificationKind.READ_MORE &&
            Regex("بیشتر|کامل|ادامه|بقیش|بقیه‌اش|بیشتر بگو|کاملشو بخون|more|read more").containsMatchIn(prepared)
        ) {
            return UtteranceIntent.FollowUpChoice(index = 0, text = "READ_MORE")
        }

        val last = getLastAction(nowMs) ?: return null

        // "بهش پیام بده رسیدم" / "بهش اس ام اس بده"
        Regex("^به\\s+اش\\s+(?:پیامک|اس ام اس|پیام)\\s*(?:بده|بفرست)(?:\\s+که)?\\s*(.*)$").find(prepared)?.let { m ->
            if (last.targetName.isNotBlank() && last.domain in setOf("call", "sms", "messenger")) {
                return UtteranceIntent.SendSms(last.targetName, m.groupValues[1].trim())
            }
        }

        // "بهش زنگ بزن"
        if (Regex("^به\\s+اش\\s+(?:زنگ بزن|بزنگ|تماس بگیر)").containsMatchIn(prepared) &&
            last.targetName.isNotBlank() && last.domain in setOf("call", "sms", "messenger")
        ) {
            return UtteranceIntent.CallContact(last.targetName, last.targetValue.takeIf { it.any(Char::isDigit) })
        }

        // "خاموشش کن" / "روشنش کن" / "قطعش کن"
        if (Regex("^(?:خاموش\\s+اش|قطع\\s+اش|ببند\\s+اش)(?:\\s+کن)?$").matches(prepared)) {
            return when (last.domain) {
                "flashlight" -> UtteranceIntent.Flashlight(false)
                "music" -> UtteranceIntent.MediaControl("pause")
                "volume" -> UtteranceIntent.Volume("mute")
                "wifi" -> UtteranceIntent.OpenSystemPanel("wifi")
                "bluetooth" -> UtteranceIntent.OpenSystemPanel("bluetooth")
                else -> null
            }
        }
        if (Regex("^(?:روشن\\s+اش|باز\\s+اش|پخش\\s+اش)(?:\\s+کن)?$").matches(prepared)) {
            return when (last.domain) {
                "flashlight" -> UtteranceIntent.Flashlight(true)
                "music" -> UtteranceIntent.MediaControl("play")
                "wifi" -> UtteranceIntent.OpenSystemPanel("wifi")
                "bluetooth" -> UtteranceIntent.OpenSystemPanel("bluetooth")
                else -> null
            }
        }

        // "بیشترش کن" / "زیادش کن" / "بلندترش کن" / "کمش کن" / "کمترش کن"
        if (Regex("^(?:بیشتر\\s+اش|زیاد\\s+اش|بلندتر\\s+اش)(?:\\s+کن)?$").matches(prepared)) {
            return when (last.domain) {
                "brightness" -> UtteranceIntent.Brightness("up")
                "volume", "music" -> UtteranceIntent.Volume("up")
                else -> null
            }
        }
        if (Regex("^(?:کم\\s+اش|کمتر\\s+اش)(?:\\s+کن)?$").matches(prepared)) {
            return when (last.domain) {
                "brightness" -> UtteranceIntent.Brightness("down")
                "volume", "music" -> UtteranceIntent.Volume("down")
                else -> null
            }
        }

        // "بعدی" / "قبلی" after music
        if (last.domain == "music") {
            if (Regex("^(?:بعدی|بعدیش|یکی بعدی|next)$").matches(prepared)) return UtteranceIntent.MediaControl("next")
            if (Regex("^(?:قبلی|قبلیش|یکی قبلی|previous|prev)$").matches(prepared)) return UtteranceIntent.MediaControl("previous")
        }
        return null
    }

    companion object {
        const val PRE_TTS_HOLD_MS = 120_000L
        const val POST_TTS_WINDOW_MS = 35_000L
    }
}
