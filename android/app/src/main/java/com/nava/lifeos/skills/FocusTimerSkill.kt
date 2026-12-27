package com.nava.lifeos.skills

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.data.JalaliCalendar
import com.nava.lifeos.data.ReminderDao
import com.nava.lifeos.data.ReminderEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Headless Focus / Pomodoro Timer Skill.
 * Launches official AlarmClock.ACTION_SET_TIMER first; falls back to Room + AlarmManager
 * using AlarmTimerSkill.scheduleFallbackAlarm (ScheduleExactAlarm lint compliant, ic_stat_nava icon).
 */
class FocusTimerSkill @Inject constructor(
    @ApplicationContext private val context: Context,
    private val reminderDao: ReminderDao,
) : NavaSkill {
    override val id = "focus_timer"
    override val category = SkillCategory.PRODUCTIVITY
    override val priority = 92

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.StartFocusTimer

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val intentData = parsed.intent as? UtteranceIntent.StartFocusTimer ?: return SkillResult.NotHandled()
        val isFa = context.isPersian
        val mins = intentData.durationMinutes.coerceIn(1, 180)
        val seconds = mins * 60
        val label = if (isFa) "جلسه تمرکز" else "Focus session"

        val clockIntent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val launched = runCatching {
            if (clockIntent.resolveActivity(this.context.packageManager) != null) {
                this.context.startActivity(clockIntent); true
            } else false
        }.getOrDefault(false)

        val endMs = System.currentTimeMillis() + seconds * 1000L
        val endTimeStr = JalaliCalendar.formatPersianTime(endMs)
        val minsLabel = if (isFa) "${JalaliCalendar.toPersianDigits(mins.toString())} دقیقه" else "$mins minutes"

        if (launched) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) "تایمر تمرکز $minsLabel شروع شد. تا ساعت $endTimeStr با خیال راحت تمرکز کن." else "Focus timer started for $mins minutes.",
                card = ActionCardData("focus", label, if (isFa) "$minsLabel · تا $endTimeStr" else "$minsLabel"),
            )
        }

        val title = if (isFa) "پایان تمرکز ($minsLabel)" else "Focus session complete ($minsLabel)"
        val id = reminderDao.insert(ReminderEntity(title = title, triggerAtMs = endMs))
        AlarmTimerSkill.scheduleFallbackAlarm(this.context, id, title, endMs)
        return SkillResult.SpokenReply(
            replyText = if (isFa) "تایمر تمرکز داخلی برای $minsLabel تنظیم شد." else "Internal focus timer set for $mins minutes.",
            card = ActionCardData("focus", label, if (isFa) "$minsLabel · تا $endTimeStr" else "$minsLabel"),
        )
    }
}
