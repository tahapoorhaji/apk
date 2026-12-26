package com.nava.lifeos.skills

import android.content.Context
import com.nava.lifeos.core.nlu.ContactMatcher
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nova.lifeos.NovaMessengerDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Messenger deep-link & ACTION_SEND skill covering Telegram, WhatsApp, Eitaa, Bale, Rubika, Soroush, Shad, Gap.
 */
class MessengerSkill @Inject constructor(
    @ApplicationContext private val context: Context,
) : NavaSkill {
    override val id = "messenger"
    override val category = SkillCategory.COMMUNICATION
    override val priority = 89

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.SendMessengerMessage

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val msg = parsed.intent as? UtteranceIntent.SendMessengerMessage ?: return SkillResult.NotHandled()
        val isFa = context.isPersian
        val phone = if (msg.recipient.isNotBlank()) {
            ContactMatcher.findCandidates(this.context, msg.recipient, 1).firstOrNull()?.phoneNumber.orEmpty()
        } else ""
        val res = NovaMessengerDispatcher.dispatch(this.context, msg.appKey, phone, msg.body)
        return SkillResult.SpokenReply(
            replyText = if (res.launched) {
                if (isFa) "پیام در ${appNameFa(msg.appKey)} آماده شد." else "Prepared message in ${msg.appKey}."
            } else {
                if (isFa) "برنامه ${appNameFa(msg.appKey)} روی گوشی پیدا نشد." else "${msg.appKey} is not installed."
            },
            card = if (res.launched) ActionCardData("messenger", appNameFa(msg.appKey), msg.body.ifBlank { msg.recipient }) else null,
        )
    }

    private fun appNameFa(key: String): String = when (key) {
        "telegram" -> "تلگرام"
        "whatsapp" -> "واتساپ"
        "eitaa" -> "ایتا"
        "bale" -> "بله"
        "rubika" -> "روبیکا"
        "soroush" -> "سروش"
        "shad" -> "شاد"
        "gap" -> "گپ"
        else -> key
    }
}
