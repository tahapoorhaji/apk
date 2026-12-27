package com.nava.lifeos.skills

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.nava.lifeos.core.nlu.ContactMatcher
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.PersianNormalizer
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.ClarificationKind
import com.nava.lifeos.core.skills.ClarificationOption
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.DialogStateManager
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.PendingClarification
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.core.sms.IranServiceAndBankParser
import com.nava.lifeos.core.voice.PersianSpeechFormatter
import com.nova.lifeos.sms.SmsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Interactive SMS reading (never reads raw 30001415 aloud!) + safe sending with
 * grouped CONTACT_ID disambiguation, edit-confirm ("نه بگو دارم میام"), and DialogStateManager memory.
 */
class SmsSkill @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dialogStateManager: DialogStateManager,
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
            val pending = context.pending
            // Interactive Unread SMS Picker follow-up
            if (pending.kind == ClarificationKind.UNREAD_SMS_PICKER) {
                return resolveUnreadPickerReply(pending, parsed.intent.index, parsed.intent.text, isFa)
            }
            // Edit message body follow-up ("نه بگو دارم میام")
            if (parsed.intent.text.startsWith("EDIT:")) {
                val newBody = parsed.intent.text.removePrefix("EDIT:").trim()
                val updated = pending.copy(actionPayload = newBody)
                dialogStateManager.setPending(updated)
                return SkillResult.NeedClarification(
                    prompt = if (isFa) "باشه، متن شد «$newBody». به کدوم شماره بفرستم؟" else "Updated message to \"$newBody\". Which line?",
                    clarification = updated,
                )
            }
            val chosen = ContactMatcher.matchFollowUpChoice(
                options = pending.options,
                index = parsed.intent.index,
                rawReply = parsed.intent.text,
            )
            if (chosen != null) {
                return sendSmsInternal(chosen.label, chosen.payload, pending.actionPayload, isFa)
            }
        }
        return when (val i = parsed.intent) {
            UtteranceIntent.ReadUnreadSms -> readUnreadInteractive(isFa)
            is UtteranceIntent.ReadSmsFrom -> readFrom(i.senderQuery, isFa)
            is UtteranceIntent.SendSms -> prepareSend(i.recipient, i.body, isFa)
            else -> SkillResult.NotHandled()
        }
    }

    private suspend fun readUnreadInteractive(isFa: Boolean): SkillResult = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "برای خواندن پیامک‌ها نیاز به دسترسی پیامک دارم." else "Grant SMS permission to read unread messages.",
                card = ActionCardData("permission", if (isFa) "مجوز پیامک لازم است" else "SMS permission needed", ""),
            )
        }
        val list = SmsRepository.getUnreadSms(context, 5)
        if (list.isEmpty()) {
            return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "پیامک خوانده‌نشده‌ای نداری." else "You have no unread SMS messages.",
            )
        }
        if (list.size == 1) {
            val msg = list.first()
            val senderLabel = resolveDisplaySender(msg.displayName, msg.address, msg.body, isFa)
            val bodyClean = msg.body.replace(Regex("\\s+"), " ").trim()
            val display = if (isFa) "یک پیام نخونده از $senderLabel داری: $bodyClean" else "One unread SMS from $senderLabel: $bodyClean"
            return@withContext SkillResult.SpokenReply(
                replyText = display,
                spokenText = PersianSpeechFormatter.formatForSpeech(display),
                card = ActionCardData("sms_read", senderLabel, bodyClean),
            )
        }

        // 2+ unread messages -> concise summary using resolved contact/service name + glass chips + Auto-Relisten!
        val ordWords = listOf("اولیش", "دومیش", "سومیش", "چهارمیش", "پنجمیش")
        val chipOrds = listOf("اولی", "دومی", "سومی", "چهارمی", "پنجمی")
        val opts = ArrayList<ClarificationOption>()
        val spokenParts = ArrayList<String>()

        list.forEachIndexed { idx, msg ->
            val senderLabel = resolveDisplaySender(msg.displayName, msg.address, msg.body, isFa)
            val bodyClean = msg.body.replace(Regex("\\s+"), " ").trim()
            val chipTitle = if (isFa) "${chipOrds.getOrElse(idx) { "${idx + 1}" }} ($senderLabel)" else "#${idx + 1} ($senderLabel)"
            spokenParts.add(if (isFa) "${ordWords.getOrElse(idx) { "بعدیش" }} از $senderLabel" else "from $senderLabel")
            opts.add(
                ClarificationOption(
                    label = chipTitle,
                    subtitle = bodyClean.take(60),
                    payload = "$senderLabel|||$bodyClean",
                ),
            )
        }
        opts.add(
            ClarificationOption(
                label = if (isFa) "همه رو بخون" else "Read all",
                subtitle = if (isFa) "پخش همه پیام‌های نخونده" else "Read all unread SMS",
                payload = "ALL",
            ),
        )

        val countWord = if (isFa) PersianSpeechFormatter.numberToWords(list.size.toLong()) else list.size.toString()
        val prompt = if (isFa) {
            "$countWord تا پیام نخونده داری؛ ${spokenParts.joinToString("، ")}. کدومشون رو بخونم یا همه رو بخونم؟"
        } else {
            "You have $countWord unread SMS: ${spokenParts.joinToString(", ")}. Which one should I read?"
        }
        SkillResult.NeedClarification(
            prompt = prompt,
            spokenText = PersianSpeechFormatter.formatForSpeech(prompt),
            clarification = PendingClarification(
                kind = ClarificationKind.UNREAD_SMS_PICKER,
                prompt = prompt,
                originalSkillId = id,
                options = opts,
            ),
            card = ActionCardData("sms_read", if (isFa) "پیامک‌های نخونده" else "Unread SMS", "$countWord پیام"),
        )
    }

    private fun resolveUnreadPickerReply(
        pending: PendingClarification,
        index: Int?,
        rawReply: String,
        isFa: Boolean,
    ): SkillResult {
        val norm = PersianNormalizer.normalizeBasic(rawReply)
        val wantsAll = rawReply == "ALL" || Regex("همه|همش|read all").containsMatchIn(norm)
        val msgOptions = pending.options.filter { it.payload != "ALL" }
        if (wantsAll) {
            val combined = msgOptions.joinToString(if (isFa) "؛ " else "; ") { opt ->
                val (from, body) = opt.payload.split("|||", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                if (isFa) "از $from: $body" else "From $from: $body"
            }
            return SkillResult.SpokenReply(
                replyText = combined,
                spokenText = PersianSpeechFormatter.formatForSpeech(combined),
                card = ActionCardData("sms_read", if (isFa) "همه پیامک‌های نخونده" else "All unread SMS", combined.take(180)),
            )
        }
        val picked = index?.let { msgOptions.getOrNull(it) }
            ?: msgOptions.firstOrNull { opt ->
                val sender = opt.payload.substringBefore("|||")
                PersianNormalizer.normalizeBasic(sender).contains(norm) || norm.contains(PersianNormalizer.normalizeBasic(sender))
            }
        if (picked != null) {
            val (from, body) = picked.payload.split("|||", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            val text = if (isFa) "پیام از $from: $body" else "Message from $from: $body"
            return SkillResult.SpokenReply(
                replyText = text,
                spokenText = PersianSpeechFormatter.formatForSpeech(text),
                card = ActionCardData("sms_read", from, body),
            )
        }
        dialogStateManager.extendPending()
        return SkillResult.NeedClarification(
            prompt = if (isFa) "بگو اولی، دومی، اسم فرستنده، یا همه رو بخون." else "Say first, second, sender name, or read all.",
            clarification = pending,
        )
    }

    private fun resolveDisplaySender(displayName: String, address: String, body: String, isFa: Boolean): String {
        val cleanName = displayName.trim()
        val hasLetters = cleanName.any { it.isLetter() }
        if (hasLetters && cleanName != address) return cleanName
        IranServiceAndBankParser.detectServiceName(address, body)?.let { return it }
        if (IranServiceAndBankParser.isNumericShortcode(address)) {
            return if (isFa) "سامانه پیامکی" else "Service SMS"
        }
        return address.ifBlank { if (isFa) "ناشناس" else "Unknown" }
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
        dialogStateManager.recordAction("sms", targetName = sender)
        val summary = list.joinToString(if (isFa) "؛ " else "; ") { it.body.replace(Regex("\\s+"), " ").take(120) }
        val reply = if (isFa) "آخرین پیامک‌های $sender این‌ها هستن: $summary" else "Latest SMS from $sender: $summary"
        SkillResult.SpokenReply(
            replyText = reply,
            spokenText = PersianSpeechFormatter.formatForSpeech(reply),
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
        val cleanName = name.substringBefore(" (").trim()
        dialogStateManager.recordAction("sms", targetName = cleanName, targetValue = number)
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
