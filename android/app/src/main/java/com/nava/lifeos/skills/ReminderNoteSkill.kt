package com.nava.lifeos.skills

import android.content.Context
import android.content.Intent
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
 * Layer 1: Official ACTION_CREATE_NOTE when user wants a note in their notes app.
 * First-class Room + AlarmManager reminders with monochrome ic_stat_nava notifications.
 */
class ReminderNoteSkill @Inject constructor(
    @ApplicationContext private val context: Context,
    private val reminderDao: ReminderDao,
) : NavaSkill {
    override val id = "reminder_note"
    override val category = SkillCategory.TIME_REMINDERS
    override val priority = 82

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.CreateReminder || parsed.intent is UtteranceIntent.CreateNote

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val isFa = context.isPersian
        return when (val i = parsed.intent) {
            is UtteranceIntent.CreateReminder -> {
                val triggerAt = System.currentTimeMillis() + i.delayMinutes.coerceAtLeast(1) * 60_000L
                val id = reminderDao.insert(ReminderEntity(title = i.title, triggerAtMs = triggerAt))
                AlarmTimerSkill.scheduleFallbackAlarm(this.context, id, i.title, triggerAt)
                val timeStr = JalaliCalendar.formatPersianTime(triggerAt)
                SkillResult.SpokenReply(
                    replyText = if (isFa) "یادآور «${i.title}» برای ساعت $timeStr ثبت شد." else "Reminder \"${i.title}\" set.",
                    card = ActionCardData("reminder", i.title, timeStr),
                )
            }
            is UtteranceIntent.CreateNote -> {
                val noteIntent = Intent("com.google.android.gms.actions.CREATE_NOTE").apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, if (isFa) "یادداشت نوا" else "Nava Note")
                    putExtra(Intent.EXTRA_TEXT, i.text)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val launched = runCatching {
                    if (noteIntent.resolveActivity(this.context.packageManager) != null) {
                        this.context.startActivity(noteIntent); true
                    } else false
                }.getOrDefault(false)

                if (launched) {
                    SkillResult.SpokenReply(
                        replyText = if (isFa) "یادداشت در برنامه یادداشت‌ها باز شد." else "Note opened in your notes app.",
                        card = ActionCardData("note", if (isFa) "یادداشت" else "Note", i.text),
                    )
                } else {
                    val triggerAt = System.currentTimeMillis() + 3600_000L
                    reminderDao.insert(ReminderEntity(title = i.text, triggerAtMs = triggerAt))
                    SkillResult.SpokenReply(
                        replyText = if (isFa) "یادداشت به عنوان یادآور در نوا ذخیره شد." else "Saved note inside Nava reminders.",
                        card = ActionCardData("note", if (isFa) "یادداشت ذخیره شد" else "Note saved", i.text),
                    )
                }
            }
            else -> SkillResult.NotHandled()
        }
    }
}
