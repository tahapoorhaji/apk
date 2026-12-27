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
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.PendingClarification
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.data.CallMode
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Smart bilingual calling skill with CONTACT_ID deduplication, Iranian carrier detection,
 * last-4-digit spoken disambiguation, and Auto-Relisten!
 * Defaults to safe ACTION_DIAL; supports ACTION_CALL when user enables Direct mode.
 */
class CallSkill @Inject constructor(
    @ApplicationContext private val context: Context,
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

        val people = ContactMatcher.findPeople(this.context, intent.query, limit = 6)
        if (people.isEmpty()) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) "مخاطبی به اسم ${intent.query} پیدا نکردم." else "No contact found matching ${intent.query}.",
            )
        }

        val best = people.first()
        val closePeople = people.filter { best.score - it.score <= 0.14 }

        // Disambiguate if 2+ distinct ContactPersons OR 1 person with 2+ unique numbers!
        if (closePeople.size >= 2 || best.numbers.size >= 2) {
            val dis = ContactMatcher.buildDisambiguation(
                closePeople = closePeople,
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

        val num = best.numbers.first()
        return placeCall(best.displayName, num.normalizedNumber, context.callMode, isFa)
    }

    private fun placeCall(name: String, number: String, mode: CallMode, isFa: Boolean): SkillResult {
        val clean = number.replace(Regex("[^+0-9*#]"), "")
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
