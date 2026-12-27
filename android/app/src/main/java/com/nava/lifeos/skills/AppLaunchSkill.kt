package com.nava.lifeos.skills

import android.content.Context
import android.content.Intent
import com.nava.lifeos.core.nlu.AppMatcher
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Supports verb-less app launching ("اسپاتیفای", "دیوار", OR ANY installed app scoring >= 0.80!)
 * using cached launcher inventory + Persian/English transliteration & fuzzy matching.
 */
class AppLaunchSkill @Inject constructor(
    @ApplicationContext private val context: Context,
) : NavaSkill {
    override val id = "app_launch"
    override val category = SkillCategory.APPS
    override val priority = 70

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean {
        if (parsed.intent is UtteranceIntent.LaunchApp) return true
        if (parsed.intent is UtteranceIntent.Unknown) {
            val words = parsed.prepared.split(' ').filter { it.isNotBlank() }
            if (words.size in 1..3 && parsed.prepared.length >= 3) {
                return AppMatcher.findBestInstalledApp(this.context, parsed.prepared, minScore = 0.80) != null
            }
        }
        return false
    }

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val isFa = context.isPersian
        val (query, minScore) = when (val i = parsed.intent) {
            is UtteranceIntent.LaunchApp -> i.query to 0.52
            is UtteranceIntent.Unknown -> parsed.prepared to 0.80
            else -> return SkillResult.NotHandled()
        }
        val match = AppMatcher.findBestInstalledApp(this.context, query, minScore = minScore)
            ?: return SkillResult.SpokenReply(
                replyText = if (isFa) "برنامه «$query» روی گوشیت پیدا نشد." else "App \"$query\" isn't installed.",
            )
        val launch = this.context.packageManager.getLaunchIntentForPackage(match.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return SkillResult.SpokenReply(
                replyText = if (isFa) "اجرای «${match.label}» ممکن نشد." else "Could not launch ${match.label}.",
            )
        val ok = runCatching { this.context.startActivity(launch); true }.getOrDefault(false)
        return SkillResult.SpokenReply(
            replyText = if (ok) {
                if (isFa) "${match.label} رو برات باز کردم." else "Opening ${match.label}."
            } else {
                if (isFa) "خطا در باز کردن ${match.label}." else "Failed to open ${match.label}."
            },
            card = if (ok) ActionCardData("app", match.label, match.packageName) else null,
        )
    }
}
