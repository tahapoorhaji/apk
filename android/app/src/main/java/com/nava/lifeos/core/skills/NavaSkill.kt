package com.nava.lifeos.core.skills

import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.data.CallMode
import com.nava.lifeos.data.NavigatorApp

enum class SkillCategory {
    COMMUNICATION,
    TIME_REMINDERS,
    NAVIGATION,
    MEDIA,
    APPS,
    UTILITIES,
    PRODUCTIVITY,
    SAFETY,
    FINANCE_OTP,
    KNOWLEDGE,
    ROUTINES_MEMORY,
    ACCESSIBILITY,
}

enum class ClarificationKind {
    CONTACT_DISAMBIGUATION,
    CONFIRM_ACTION,
    UNREAD_SMS_PICKER,
    READ_MORE,
    CLARIFY_INTENT,
}

data class ClarificationOption(
    val label: String,
    val subtitle: String = "",
    val payload: String = "",
    val carrierHint: String = "",
    val lastFourHint: String = "",
    val subOptions: List<ClarificationOption> = emptyList(),
)

data class PendingClarification(
    val kind: ClarificationKind,
    val prompt: String,
    val originalSkillId: String,
    val options: List<ClarificationOption>,
    val actionPayload: String = "",
    val expiresAtMs: Long = System.currentTimeMillis() + 30_000L,
)

data class DialogContext(
    val isPersian: Boolean = true,
    val callMode: CallMode = CallMode.DIALER,
    val preferredNavigator: NavigatorApp = NavigatorApp.AUTO,
    val defaultWeatherCity: String = "",
    val pending: PendingClarification? = null,
    val disabledSkillIds: Set<String> = emptySet(),
    val emergencyContactName: String = "",
    val emergencyContactNumber: String = "",
    val emergencyContacts: List<com.nava.lifeos.data.EmergencyContact> = emptyList(),
    val sosCustomMessage: String = "",
    val sosIncludeGps: Boolean = true,
)

data class ActionCardData(
    val type: String,
    val title: String,
    val subtitle: String,
    val payload: String = "",
    val url: String = "",
)

sealed interface SkillResult {
    data class SpokenReply(
        val replyText: String,
        val card: ActionCardData? = null,
        val relistenAfter: Boolean = false,
        val spokenText: String? = null,
    ) : SkillResult

    data class NeedClarification(
        val prompt: String,
        val clarification: PendingClarification,
        val card: ActionCardData? = null,
        val spokenText: String? = null,
    ) : SkillResult

    data class NotHandled(val reason: String = "") : SkillResult
}

/**
 * Modular, plug-and-play NavaSkill contract.
 * Any skill is registered via Hilt @IntoSet and can be toggled/removed without touching the router or UI.
 */
interface NavaSkill {
    val id: String
    val category: SkillCategory
    val priority: Int

    fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean
    suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult
}
