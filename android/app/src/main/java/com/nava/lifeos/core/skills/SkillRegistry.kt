package com.nava.lifeos.core.skills

import com.nava.lifeos.core.nlu.NavaIntentParser
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Priority-sorted plug-and-play skill router.
 * Automatically honors active PendingClarification turns (e.g. "کدوم علی؟") and disabled skills.
 */
@Singleton
class SkillRegistry @Inject constructor(
    skills: Set<@JvmSuppressWildcards NavaSkill>,
) {
    private val orderedSkills: List<NavaSkill> = skills.sortedByDescending { it.priority }

    fun allSkills(): List<NavaSkill> = orderedSkills

    suspend fun dispatch(rawText: String, context: DialogContext): SkillResult {
        val pending = context.pending
        val parsed = NavaIntentParser.parse(rawText)
        if (pending != null && System.currentTimeMillis() < pending.expiresAtMs &&
            parsed.intent !is UtteranceIntent.FollowUpChoice &&
            looksLikePendingReply(parsed.prepared, pending)
        ) {
            val follow = ParsedUtterance(
                raw = rawText.trim(),
                prepared = parsed.prepared,
                intent = UtteranceIntent.FollowUpChoice(index = null, text = parsed.prepared),
                confidence = 92,
            )
            return dispatchParsed(follow, context)
        }
        return dispatchParsed(parsed, context)
    }

    private fun looksLikePendingReply(prepared: String, pending: PendingClarification): Boolean {
        val words = prepared.split(' ').filter { it.isNotBlank() }
        if (words.isEmpty() || words.size > 4) return false
        if (pending.kind == ClarificationKind.CONFIRM_ACTION) {
            return Regex("^(?:تایید|تائید|بله|اره|آره|باشه|انجام بده|بفرست|بزن|yes|confirm|ok|لغو|نه|نخیر|کنسل|بیخیال|cancel|no)$")
                .matches(prepared)
        }
        val digits = prepared.filter { it in '0'..'9' }
        if (digits.length >= 4 && pending.options.any { o ->
                o.lastFourHint == digits.takeLast(4) || o.subOptions.any { it.lastFourHint == digits.takeLast(4) }
            }
        ) {
            return true
        }
        if (Regex("ایرانسل|همراه|شاتل|رایتل|اپتل|آپتل|ثابت|منزل|کار|irancell|hamrah|shatel|rightel|landline").containsMatchIn(prepared)) {
            return true
        }
        return pending.options.any { opt ->
            val nLabel = opt.label.lowercase()
            prepared.length >= 2 && (nLabel.contains(prepared) || prepared.contains(nLabel.substringBefore(' ')))
        }
    }

    suspend fun dispatchParsed(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        // 1. Route follow-up replies to the skill that opened the clarification turn
        val pending = context.pending
        if (pending != null && System.currentTimeMillis() < pending.expiresAtMs &&
            parsed.intent is UtteranceIntent.FollowUpChoice
        ) {
            val owner = orderedSkills.firstOrNull {
                it.id == pending.originalSkillId && it.id !in context.disabledSkillIds
            }
            if (owner != null) {
                val res = owner.execute(parsed, context)
                if (res !is SkillResult.NotHandled) return res
            }
        }

        // 2. Normal priority-ordered skill matching
        for (skill in orderedSkills) {
            if (skill.id in context.disabledSkillIds) continue
            if (skill.canHandle(parsed, context)) {
                val res = skill.execute(parsed, context)
                if (res !is SkillResult.NotHandled) return res
            }
        }

        return SkillResult.SpokenReply(
            replyText = if (context.isPersian) {
                "متوجه نشدم چی خواستی. مثلاً بگو «آلارم ۷ و نیم»، «اسپاتیفای»، یا «منو ببر برج میلاد»."
            } else {
                "I didn't catch that. Try saying \"open Spotify\", \"set alarm for 7:30\", or \"read unread SMS\"."
            },
            relistenAfter = false,
        )
    }
}
