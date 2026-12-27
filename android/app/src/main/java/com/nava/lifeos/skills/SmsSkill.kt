package com.nava.lifeos.skills

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.nava.lifeos.core.nlu.ContactMatcher
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.ClarificationKind
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.PendingClarification
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nova.lifeos.sms.SmsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * SMS reading (unread aloud with contact name + sender filter) and safe sending
 * with grouped CONTACT_ID disambiguation and carrier/last-4-digit selection.
 */
class SmsSkill @Inject constructor(
    @ApplicationContext private val context: Context,
) : NavaSkill {
    override val id = "sms"
    override val category = SkillCategory.COMMUNICATION
    override val priority = 87

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.ReadUnreadSms ||
            parsed.intent is UtteranceIntent.ReadSmsFrom ||
            parsed.intent is UtteranceIntent.SendSms ||
            (parsed.intent is UtteranceIntent.FollowUpChoice && context.pending?.originalSkillId == id)

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val isFa = context.isPersian
        if (parsed.intent is UtteranceIntent.FollowUpChoice && context.pending != null) {
            val chosen = ContactMatcher.matchFollowUpChoice(
                options = context.pending.options,
                index = parsed.intent.index,
                rawReply = parsed.intent.text,
            )
            if (chosen != null) {
                return sendSmsInternal(chosen.label, chosen.payload, context.pending.actionPayload, isFa)
            }
        }
        return when (val i = parsed.intent) {
            UtteranceIntent.ReadUnreadSms -> readUnread(isFa)
            is UtteranceIntent.ReadSmsFrom -> readFrom(i.senderQuery, isFa)
            is UtteranceIntent.SendSms -> prepareSend(i.recipient, i.body, isFa)
            else -> SkillResult.NotHandled()
        }
    }

    private suspend fun readUnread(isFa: Boolean): SkillResult = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "برای خواندن پیامک‌ها نیاز به دسترسی پیامک دارم." else "Grant SMS permission to read unread messages.",
                card = ActionCardData("permission", if (isFa) "مجوز پیامک لازم است" else "SMS permission needed", ""),
            )
        }
        val list = SmsRepository.getUnreadSms(context, 4)
        if (list.isEmpty()) {
            return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "پیامک خوانده‌نشده‌ای نداری." else "You have no unread SMS messages.",
            )
        }
        val summary = list.joinToString(if (isFa) "؛ " else "; ") { msg ->
            val from = msg.displayName.ifBlank { msg.address }
            val body = msg.body.replace(Regex("\\s+"), " ").take(90)
            if (isFa) "از $from: $body" else "From $from: $body"
        }
        val reply = if (isFa) "${list.size} پیامک خوانده‌نشده داری. $summary" else "${list.size} unread SMS: $summary"
        SkillResult.SpokenReply(
            replyText = reply,
            card = ActionCardData("sms_read", if (isFa) "پیامک‌های خوانده‌نشده" else "Unread SMS", summary),
        )
    }

    private suspend fun readFrom(sender: String, isFa: Boolean): SkillResult = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "برای خواندن پیامک‌ها نیاز به دسترسی پیامک دارم." else "Grant SMS permission first.",
                card = ActionCardData("permission", if (isFa) "مجوز پیامک لازم است" else "SMS permission needed", ""),
            )
        }
        val list = SmsRepository.getMessagesFromContact(context, sender, 3)
        if (list.isEmpty()) {
            return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "پیامکی از $sender پیدا نکردم." else "No messages found from $sender.",
            )
        }
        val summary = list.joinToString(if (isFa) "؛ " else "; ") { it.body.replace(Regex("\\s+"), " ").take(100) }
        SkillResult.SpokenReply(
            replyText = if (isFa) "آخرین پیامک‌های $sender این‌ها هستن: $summary" else "Latest SMS from $sender: $summary",
            card = ActionCardData("sms_read", sender, summary),
        )
    }

    private fun prepareSend(recipient: String, body: String, isFa: Boolean): SkillResult {
        if (recipient.isBlank()) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) "اسم گیرنده یا شماره‌اش رو بگو." else "Please tell me who to text.",
                relistenAfter = true,
            )
        }
        val people = ContactMatcher.findPeople(context, recipient, limit = 6)
        if (people.isEmpty()) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) "مخاطبی به اسم $recipient پیدا نشد." else "Couldn't find contact $recipient.",
            )
        }
        val best = people.first()
        val close = people.filter { best.score - it.score <= 0.14 }
        if (close.size >= 2 || best.numbers.size >= 2) {
            val dis = ContactMatcher.buildDisambiguation(
                closePeople = close,
                actionPhraseFa = "پیامک بفرستم",
                actionPhraseEn = "text",
                isFa = isFa,
            )
            return SkillResult.NeedClarification(
                prompt = dis.displayPrompt,
                spokenText = dis.spokenPrompt,
                clarification = PendingClarification(
                    kind = ClarificationKind.CONTACT_DISAMBIGUATION,
                    prompt = dis.displayPrompt,
                    originalSkillId = id,
                    options = dis.options,
                    actionPayload = body,
                ),
                card = ActionCardData("disambiguate", dis.cardTitle, dis.cardSubtitle),
            )
        }
        return sendSmsInternal(best.displayName, best.numbers.first().normalizedNumber, body, isFa)
    }

    private fun sendSmsInternal(name: String, number: String, body: String, isFa: Boolean): SkillResult {
        val res = runCatching { SmsRepository.sendSmsWithSim(context, -1, number, body) }.getOrNull()
        val ok = res?.launched == true
        return SkillResult.SpokenReply(
            replyText = when {
                res?.sentDirect == true -> if (isFa) "پیامک برای $name ارسال شد." else "SMS sent to $name."
                ok -> if (isFa) "صفحه پیامک برای $name آماده شد." else "SMS composer opened for $name."
                else -> if (isFa) "ارسال پیامک ممکن نشد." else "Failed to send SMS."
            },
            card = if (ok) ActionCardData("sms_send", name, body.ifBlank { number }) else null,
        )
    }
}
