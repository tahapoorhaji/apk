package com.nava.lifeos.skills

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import com.nava.lifeos.core.nlu.ContactMatcher
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.ClarificationKind
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.DialogStateManager
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.PendingClarification
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.data.CallMode
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Smart bilingual calling skill with:
 *  - CONTACT_ID deduplication
 *  - Single-shot carrier filtering ("به ایرانسل متین زنگ بزن")
 *  - Multi-line same-carrier last-4-digit pair-chunked TTS disambiguation
 *  - 2-minute DialogStateManager memory ("بهش پیام بده رسیدم")
 */
class CallSkill @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dialogStateManager: DialogStateManager,
) : NavaSkill {
    override val id = "call"
    override val category = SkillCategory.COMMUNICATION
    override val priority = 88

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.CallContact ||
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
                return placeCall(chosen.label, chosen.payload, context.callMode, isFa)
            }
            dialogStateManager.extendPending()
            return SkillResult.NeedClarification(
                prompt = if (isFa) "متوجه نشدم کدوم خط رو میگی؛ مثلاً بگو ایرانسل، اولی، یا چهار رقم آخر." else "Say a carrier, first/second, last 4 digits, or tap a contact.",
                clarification = context.pending,
            )
        }

        val intent = parsed.intent as? UtteranceIntent.CallContact ?: return SkillResult.NotHandled()
        if (!intent.directNumber.isNullOrBlank()) {
            return placeCall(intent.directNumber, intent.directNumber, context.callMode, isFa)
        }

        val hasContacts = ContextCompat.checkSelfPermission(this.context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        if (!hasContacts) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) "برای پیدا کردن شماره ${intent.query} نیاز به دسترسی مخاطبین دارم." else "Grant Contacts permission so I can look up ${intent.query}.",
                card = ActionCardData("permission", if (isFa) "مجوز مخاطبین لازم است" else "Contacts needed", intent.query),
            )
        }

        val rawPeople = ContactMatcher.findPeople(this.context, intent.query, limit = 10)
        if (rawPeople.isEmpty()) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) "مخاطبی به اسم ${intent.query} پیدا نکردم." else "No contact found matching ${intent.query}.",
            )
        }

        val bestScore = rawPeople.first().score
        val closeAll = rawPeople.filter { bestScore - it.score <= 0.14 }

        // Single-shot carrier filter ("به ایرانسل متین زنگ بزن")
        val targetPeople = if (!intent.carrierFilter.isNullOrBlank()) {
            val filtered = ContactMatcher.filterByCarrier(closeAll, intent.carrierFilter)
            if (filtered.isEmpty()) {
                return SkillResult.SpokenReply(
                    replyText = if (isFa) {
                        "برای ${intent.query} خط ${intent.carrierFilter} پیدا نکردم."
                    } else {
                        "No ${intent.carrierFilter} line found for ${intent.query}."
                    },
                )
            }
            filtered
        } else {
            closeAll
        }

        // Case 1: 1 contact & 1 matching line -> dial immediately!
        if (targetPeople.size == 1 && targetPeople.first().numbers.size == 1) {
            val person = targetPeople.first()
            val num = person.numbers.first()
            return placeCall(person.displayName, num.normalizedNumber, context.callMode, isFa)
        }

        // Case 2: 2+ matching contacts OR 1 contact with 2+ matching lines (e.g. 2 Irancell lines!) -> disambiguate!
        val dis = ContactMatcher.buildDisambiguation(
            closePeople = targetPeople,
            actionPhraseFa = "زنگ بزنم",
            actionPhraseEn = "call",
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
            ),
            card = ActionCardData("disambiguate", dis.cardTitle, dis.cardSubtitle),
        )
    }

    private fun placeCall(name: String, number: String, mode: CallMode, isFa: Boolean): SkillResult {
        val clean = number.replace(Regex("[^+0-9*#]"), "")
        dialogStateManager.recordAction("call", targetName = name.substringBefore(" (").trim(), targetValue = clean)
        val canDirect = mode == CallMode.DIRECT &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val action = if (canDirect) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val i = Intent(action, Uri.parse("tel:${Uri.encode(clean)}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching { context.startActivity(i); true }.getOrDefault(false)
        val reply = if (ok) {
            if (canDirect) {
                if (isFa) "در حال تماس با $name." else "Calling $name."
            } else {
                if (isFa) "شماره‌گیر برای $name آماده شد." else "Dialer opened for $name."
            }
        } else {
            if (isFa) "امکان باز کردن شماره‌گیر نیست." else "Cannot open dialer."
        }
        return SkillResult.SpokenReply(
            replyText = reply,
            card = ActionCardData("call", name, clean),
        )
    }
}
