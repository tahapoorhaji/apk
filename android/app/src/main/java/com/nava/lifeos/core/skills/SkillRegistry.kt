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
        val parsed = NavaIntentParser.parse(rawText)
        return dispatchParsed(parsed, context)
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
