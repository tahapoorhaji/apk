package com.nava.lifeos.skills

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import com.nava.lifeos.core.nlu.AppMatcher
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.PersianNormalizer
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.core.voice.PersianSpeechFormatter
import com.nava.lifeos.data.CalendarEventDao
import com.nava.lifeos.data.CalendarEventEntity
import com.nava.lifeos.data.JalaliCalendar
import com.nava.lifeos.data.TaskDao
import com.nava.lifeos.data.TaskEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject

/**
 * Headless Jalali Calendar & Daily Tasks Skill backed by Room (with optional system calendar handoff).
 */
class CalendarTaskSkill @Inject constructor(
    @ApplicationContext private val context: Context,
    private val taskDao: TaskDao,
    private val eventDao: CalendarEventDao,
) : NavaSkill {
    override val id = "calendar_task"
    override val category = SkillCategory.PRODUCTIVITY
    override val priority = 91

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.AddCalendarEvent ||
            parsed.intent is UtteranceIntent.ShowSchedule ||
            parsed.intent is UtteranceIntent.AddTask ||
            parsed.intent is UtteranceIntent.CompleteTask

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val isFa = context.isPersian
        return when (val i = parsed.intent) {
            is UtteranceIntent.AddCalendarEvent -> addEvent(i, isFa)
            is UtteranceIntent.ShowSchedule -> showSchedule(i.dayOffset, isFa)
            is UtteranceIntent.AddTask -> addTask(i.title, isFa)
            is UtteranceIntent.CompleteTask -> completeTask(i.titleQuery, isFa)
            else -> SkillResult.NotHandled()
        }
    }

    private suspend fun addEvent(i: UtteranceIntent.AddCalendarEvent, isFa: Boolean): SkillResult {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran")).apply {
            add(Calendar.DAY_OF_YEAR, i.dayOffset)
            set(Calendar.HOUR_OF_DAY, i.hour)
            set(Calendar.MINUTE, i.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val jDate = JalaliCalendar.fromCalendar(cal)
        val dateKey = String.format(Locale.US, "%04d/%02d/%02d", jDate.year, jDate.month, jDate.day)
        val timeDisplay = String.format(Locale.US, "%02d:%02d", i.hour, i.minute)

        eventDao.insert(
            CalendarEventEntity(
                title = i.title,
                startAtMs = cal.timeInMillis,
                jalaliDateKey = dateKey,
                timeLabel = timeDisplay,
            ),
        )

        if (i.openSystemCalendar) {
            val insert = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, i.title)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, cal.timeInMillis)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, cal.timeInMillis + 3600_000L)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { this.context.startActivity(insert) }
        }

        val dayLabel = when (i.dayOffset) {
            0 -> if (isFa) "امروز" else "today"
            1 -> if (isFa) "فردا" else "tomorrow"
            else -> if (isFa) "پس‌فردا" else "in 2 days"
        }
        val displayTime = if (isFa) JalaliCalendar.toPersianDigits(timeDisplay) else timeDisplay
        val reply = if (isFa) {
            "رویداد «${i.title}» برای $dayLabel ($dateKey) ساعت $displayTime ثبت شد."
        } else {
            "Event \"${i.title}\" added for $dayLabel at $timeDisplay."
        }
        val spoken = if (isFa) {
            "رویداد ${i.title} برای $dayLabel، ${PersianSpeechFormatter.formatDateSpoken(jDate.day, jDate.monthNameFa, jDate.year)} ساعت ${PersianSpeechFormatter.formatTime(i.hour, i.minute)} ثبت شد."
        } else reply

        return SkillResult.SpokenReply(
            replyText = reply,
            spokenText = spoken,
            card = ActionCardData(
                type = "calendar",
                title = i.title,
                subtitle = "$dayLabel · ${if (isFa) JalaliCalendar.toPersianDigits(dateKey) else dateKey} · $displayTime",
            ),
        )
    }

    private suspend fun showSchedule(dayOffset: Int, isFa: Boolean): SkillResult {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran")).apply {
            add(Calendar.DAY_OF_YEAR, dayOffset)
        }
        val jDate = JalaliCalendar.fromCalendar(cal)
        val dateKey = String.format(Locale.US, "%04d/%02d/%02d", jDate.year, jDate.month, jDate.day)
        val events = eventDao.getForDate(dateKey)
        val tasks = if (dayOffset == 0) taskDao.getPending().take(5) else emptyList()

        val dayWord = when (dayOffset) {
            0 -> if (isFa) "امروز" else "today"
            1 -> if (isFa) "فردا" else "tomorrow"
            else -> if (isFa) "پس‌فردا" else "in 2 days"
        }

        if (events.isEmpty() && tasks.isEmpty()) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) "برای $dayWord رویداد یا کار ثبت‌شده‌ای نداری." else "Nothing scheduled for $dayWord.",
                card = ActionCardData("calendar", if (isFa) "برنامه $dayWord" else "$dayWord schedule", if (isFa) "خالی" else "Clear"),
            )
        }

        val lines = buildList {
            events.forEach { e ->
                val t = if (isFa) JalaliCalendar.toPersianDigits(e.timeLabel) else e.timeLabel
                add("$t — ${e.title}")
            }
            tasks.forEach { t -> add(if (isFa) "کار: ${t.title}" else "Task: ${t.title}") }
        }
        val summary = lines.joinToString(if (isFa) "؛ " else "; ")
        val displayReply = if (isFa) "برنامه $dayWord: $summary" else "Your $dayWord schedule: $summary"
        return SkillResult.SpokenReply(
            replyText = displayReply,
            card = ActionCardData(
                type = "calendar",
                title = if (isFa) "برنامه $dayWord (${JalaliCalendar.toPersianDigits(dateKey)})" else "$dayWord ($dateKey)",
                subtitle = summary,
            ),
        )
    }

    private suspend fun addTask(title: String, isFa: Boolean): SkillResult {
        val jDate = JalaliCalendar.nowTehran()
        val dateKey = String.format(Locale.US, "%04d/%02d/%02d", jDate.year, jDate.month, jDate.day)
        taskDao.insert(TaskEntity(title = title, jalaliDateKey = dateKey))
        return SkillResult.SpokenReply(
            replyText = if (isFa) "«$title» به کارهای امروزت اضافه شد." else "Added \"$title\" to your tasks.",
            card = ActionCardData("task", title, if (isFa) "کار ثبت شد" else "Task added"),
        )
    }

    private suspend fun completeTask(query: String, isFa: Boolean): SkillResult {
        val pending = taskDao.getPending()
        if (pending.isEmpty()) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) "هیچ کار انجام‌نشده‌ای توی لیستت نیست." else "You have no pending tasks.",
            )
        }
        val normQ = PersianNormalizer.normalizeBasic(query)
        val best = pending
            .map { it to AppMatcher.scoreBilingualMatch(normQ, PersianNormalizer.normalizeBasic(it.title)) }
            .maxByOrNull { it.second }
        if (best == null || best.second < 0.55) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) "کاری نزدیک به «$query» پیدا نکردم." else "Couldn't find a task matching \"$query\".",
            )
        }
        taskDao.markCompleted(best.first.id)
        return SkillResult.SpokenReply(
            replyText = if (isFa) "تیک «${best.first.title}» زده شد. آفرین!" else "Marked \"${best.first.title}\" as done!",
            card = ActionCardData("task", best.first.title, if (isFa) "انجام شد ✓" else "Completed ✓"),
        )
    }
}
