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
 * Supports verb-less app launching ("اسپاتیفای") + Persian/English aliases + fuzzy match.
 */
class AppLaunchSkill @Inject constructor(
    @ApplicationContext private val context: Context,
) : NavaSkill {
    override val id = "app_launch"
    override val category = SkillCategory.APPS
    override val priority = 70

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.LaunchApp

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val intent = parsed.intent as? UtteranceIntent.LaunchApp ?: return SkillResult.NotHandled()
        val isFa = context.isPersian
        val match = AppMatcher.findBestInstalledApp(this.context, intent.query)
            ?: return SkillResult.SpokenReply(
                replyText = if (isFa) "برنامه «${intent.query}» روی گوشی پیدا نشد." else "App \"${intent.query}\" isn't installed.",
            )
        val launch = this.context.packageManager.getLaunchIntentForPackage(match.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return SkillResult.SpokenReply(
                replyText = if (isFa) "اجرای «${match.label}» ممکن نشد." else "Could not launch ${match.label}.",
            )
        val ok = runCatching { this.context.startActivity(launch); true }.getOrDefault(false)
        return SkillResult.SpokenReply(
            replyText = if (ok) {
                if (isFa) "${match.label} باز شد." else "Opening ${match.label}."
            } else {
                if (isFa) "خطا در باز کردن ${match.label}." else "Failed to open ${match.label}."
            },
            card = if (ok) ActionCardData("app", match.label, match.packageName) else null,
        )
    }
}
