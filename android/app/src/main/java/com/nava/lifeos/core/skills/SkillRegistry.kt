package com.nava.lifeos.core.skills

import com.nava.lifeos.core.nlu.NavaIntentParser
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.PersianNormalizer
import com.nava.lifeos.core.nlu.SemanticIntentMatch
import com.nava.lifeos.core.nlu.SemanticPrototypeRouter
import com.nava.lifeos.core.nlu.UtteranceIntent
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Priority-sorted plug-and-play skill router backed by @Singleton DialogStateManager
 * and SemanticPrototypeRouter.
 *  - NO rigid `words.size > 4` cutoff!
 *  - Resolves 2-minute pronoun memory ("خاموشش کن", "بیشترش کن", "بعدی", "بهش پیام بده رسیدم").
 *  - Resolves edit-confirm ("نه بگو دارم میام"), READ_MORE, ordinal+verb, carrier, last-4-digit & "همه رو بخون".
 *  - Returns interactive ClarifyIntent glass chips when semantic fallback is ambiguous.
 */
@Singleton
class SkillRegistry private constructor(
    skills: Set<@JvmSuppressWildcards NavaSkill>,
    private val dialogStateManager: DialogStateManager,
    private val semanticClassifier: (String) -> SemanticIntentMatch?,
) {
    @Inject
    constructor(
        skills: Set<@JvmSuppressWildcards NavaSkill>,
        dialogStateManager: DialogStateManager,
        semanticRouter: SemanticPrototypeRouter,
    ) : this(skills, dialogStateManager, { raw -> semanticRouter.classify(raw) })

    /** Pure-JVM constructors for unit tests without Android Context / Hilt. */
    constructor(
        skills: Set<@JvmSuppressWildcards NavaSkill>,
        dialogStateManager: DialogStateManager,
    ) : this(skills, dialogStateManager, { raw -> SemanticPrototypeRouter.classifyPure(raw) })

    constructor(
        skills: Set<@JvmSuppressWildcards NavaSkill>,
    ) : this(skills, DialogStateManager(), { raw -> SemanticPrototypeRouter.classifyPure(raw) })

    private val orderedSkills: List<NavaSkill> = skills.sortedByDescending { it.priority }

    fun allSkills(): List<NavaSkill> = orderedSkills

    suspend fun dispatch(rawText: String, context: DialogContext): SkillResult {
        val pending = context.pending ?: dialogStateManager.activePending()

        // 1. Contextual follow-ups (pronouns, edit-confirm, READ_MORE)
        dialogStateManager.resolveContextualFollowUp(rawText)?.let { ctxIntent ->
            val parsedCtx = ParsedUtterance(
                raw = rawText.trim(),
                prepared = PersianNormalizer.prepareForNlu(rawText),
                intent = ctxIntent,
                confidence = 94,
            )
            return dispatchParsed(parsedCtx, context.copy(pending = pending))
        }

        val parsed = NavaIntentParser.parse(rawText)

        // 2. Natural pending clarification replies (NO rigid 4-word cutoff!)
        if (pending != null && System.currentTimeMillis() < pending.expiresAtMs &&
            parsed.intent !is UtteranceIntent.FollowUpChoice &&
            looksLikePendingReply(parsed.prepared, pending)
        ) {
            dialogStateManager.extendPending()
            val ordIdx = NavaIntentParser.parseOrdinalChoice(parsed.prepared)
            val follow = ParsedUtterance(
                raw = rawText.trim(),
                prepared = parsed.prepared,
                intent = UtteranceIntent.FollowUpChoice(index = ordIdx, text = parsed.prepared),
                confidence = 92,
            )
            return dispatchParsed(follow, context.copy(pending = pending))
        }

        // 3. Rule-based dispatch
        if (parsed.intent !is UtteranceIntent.Unknown) {
            return dispatchParsed(parsed, context.copy(pending = pending))
        }

        // 4. Semantic prototype router fallback for novel/colloquial phrasings
        val semMatch: SemanticIntentMatch? = semanticClassifier(rawText)
        if (semMatch != null && semMatch.confidence >= 0.36f && semMatch.ambiguous && semMatch.alternatives.size >= 2) {
            val opts = semMatch.alternatives.map { alt ->
                ClarificationOption(label = alt.labelFa, subtitle = rawText.trim(), payload = alt.intentId)
            }
            val prompt = if (context.isPersian) {
                "دقیقاً کدوم کار رو منظورت بود؟ ${opts.joinToString(" یا ") { it.label }}؟"
            } else {
                "Which action did you mean? ${opts.joinToString(" or ") { it.label }}?"
            }
            return SkillResult.NeedClarification(
                prompt = prompt,
                clarification = PendingClarification(
                    kind = ClarificationKind.CLARIFY_INTENT,
                    prompt = prompt,
                    originalSkillId = "semantic_clarify",
                    options = opts,
                    actionPayload = rawText.trim(),
                ),
            )
        }

        return dispatchParsed(parsed, context.copy(pending = pending))
    }

    private fun looksLikePendingReply(prepared: String, pending: PendingClarification): Boolean {
        val words = prepared.split(' ').filter { it.isNotBlank() }
        if (words.isEmpty() || words.size > 10) return false
        if (pending.kind == ClarificationKind.CONFIRM_ACTION) {
            return Regex("تایید|تائید|بله|اره|آره|باشه|انجام بده|بفرست|بزن|yes|confirm|ok|لغو|نه|نخیر|کنسل|بیخیال|cancel|no").containsMatchIn(prepared)
        }
        if (pending.kind == ClarificationKind.READ_MORE) {
            return Regex("بیشتر|کامل|ادامه|بقیش|بقیه‌اش|more|read more").containsMatchIn(prepared)
        }
        if (pending.kind == ClarificationKind.UNREAD_SMS_PICKER) {
            if (Regex("همه|همش|read all").containsMatchIn(prepared)) return true
        }
        if (NavaIntentParser.parseOrdinalChoice(prepared) != null) return true
        val digits = prepared.filter { it in '0'..'9' }
        if (digits.length >= 4 && pending.options.any { o ->
                o.lastFourHint == digits.takeLast(4) || o.subOptions.any { it.lastFourHint == digits.takeLast(4) }
            }
        ) {
            return true
        }
        if (Regex("ایرانسل|همراه|شاتل|رایتل|اپتل|آپتل|سامانتل|ثابت|منزل|کار|irancell|hamrah|shatel|rightel|landline").containsMatchIn(prepared)) {
            return true
        }
        return pending.options.any { opt ->
            val nLabel = PersianNormalizer.normalizeBasic(opt.label)
            val firstWord = nLabel.substringBefore(' ')
            prepared.length >= 2 && (nLabel.contains(prepared) || (firstWord.length >= 2 && prepared.contains(firstWord)))
        }
    }

    suspend fun dispatchParsed(parsed: ParsedUtterance, context: DialogContext): SkillResult {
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

        for (skill in orderedSkills) {
            if (skill.id in context.disabledSkillIds) continue
            if (skill.canHandle(parsed, context)) {
                val res = skill.execute(parsed, context)
                if (res !is SkillResult.NotHandled) return res
            }
        }

        return SkillResult.SpokenReply(
            replyText = if (context.isPersian) {
                "متوجه نشدم چی خواستی. مثلاً بگو «بریم برج میلاد»، «به ایرانسل متین زنگ بزن»، «دروازه چیه؟» یا «آلارم ۷ و نیم»."
            } else {
                "I didn't catch that. Try saying \"open Spotify\", \"set alarm for 7:30\", or \"read unread SMS\"."
            },
            relistenAfter = false,
        )
    }
}
