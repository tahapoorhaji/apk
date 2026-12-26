package com.nava.lifeos.skills

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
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
import java.util.Locale
import javax.inject.Inject

/**
 * Layer 1: Official AlarmClock intents (ACTION_SET_ALARM / ACTION_SET_TIMER / ACTION_SHOW_ALARMS).
 * Layer 2 Fallback: Internal Room + AlarmManager timer when no clock app handles the intent.
 */
class AlarmTimerSkill @Inject constructor(
    @ApplicationContext private val context: Context,
    private val reminderDao: ReminderDao,
) : NavaSkill {
    override val id = "alarm_timer"
    override val category = SkillCategory.TIME_REMINDERS
    override val priority = 90

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.SetAlarm ||
            parsed.intent is UtteranceIntent.SetTimer ||
            parsed.intent is UtteranceIntent.ShowAlarms

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult =
        when (val i = parsed.intent) {
            is UtteranceIntent.SetAlarm -> setAlarm(i.hour, i.minute, i.label, context.isPersian)
            is UtteranceIntent.SetTimer -> setTimer(i.durationSeconds, i.label, context.isPersian)
            UtteranceIntent.ShowAlarms -> showAlarms(context.isPersian)
            else -> SkillResult.NotHandled()
        }

    private fun setAlarm(hour: Int, minute: Int, label: String, isFa: Boolean): SkillResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val formatted = String.format(Locale.US, "%02d:%02d", hour, minute)
        val display = if (isFa) JalaliCalendar.toPersianDigits(formatted) else formatted
        val ok = runCatching {
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent); true
            } else false
        }.getOrDefault(false)

        return if (ok) {
            SkillResult.SpokenReply(
                replyText = if (isFa) "آلارم برای ساعت $display تنظیم شد." else "Alarm set for $display.",
                card = ActionCardData("alarm", if (isFa) "آلارم تنظیم شد" else "Alarm set", display),
            )
        } else {
            SkillResult.SpokenReply(
                replyText = if (isFa) "برنامه ساعت روی دستگاه برای تنظیم آلارم یافت نشد." else "No clock app found to set alarm.",
            )
        }
    }

    private suspend fun setTimer(seconds: Int, label: String, isFa: Boolean): SkillResult {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val human = if (seconds >= 3600) {
            val h = seconds / 3600
            if (isFa) "${JalaliCalendar.toPersianDigits(h.toString())} ساعت" else "$h hour(s)"
        } else if (seconds >= 60) {
            val m = seconds / 60
            if (isFa) "${JalaliCalendar.toPersianDigits(m.toString())} دقیقه" else "$m min"
        } else {
            if (isFa) "${JalaliCalendar.toPersianDigits(seconds.toString())} ثانیه" else "$seconds sec"
        }

        val launched = runCatching {
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent); true
            } else false
        }.getOrDefault(false)

        if (launched) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) "تایمر $human فعال شد." else "Timer started for $human.",
                card = ActionCardData("timer", if (isFa) "تایمر فعال شد" else "Timer active", human),
            )
        }

        // Layer 2 fallback: Room + AlarmManager notification
        val triggerAt = System.currentTimeMillis() + seconds * 1000L
        val title = if (isFa) "پایان تایمر $human" else "Timer done ($human)"
        val id = reminderDao.insert(ReminderEntity(title = title, triggerAtMs = triggerAt))
        scheduleFallbackAlarm(context, id, title, triggerAt)
        return SkillResult.SpokenReply(
            replyText = if (isFa) "تایمر داخلی برای $human تنظیم شد." else "Fallback timer set for $human.",
            card = ActionCardData("timer", title, JalaliCalendar.formatPersianTime(triggerAt)),
        )
    }

    private fun showAlarms(isFa: Boolean): SkillResult {
        val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching { context.startActivity(intent); true }.getOrDefault(false)
        return SkillResult.SpokenReply(
            replyText = if (ok) {
                if (isFa) "لیست آلارم‌ها باز شد." else "Opening alarms."
            } else {
                if (isFa) "برنامه ساعت پیدا نشد." else "Clock app not available."
            },
        )
    }

    companion object {
        fun scheduleFallbackAlarm(ctx: Context, id: Long, title: String, triggerAtMs: Long) {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val i = Intent(ctx, ReminderAlarmReceiver::class.java).apply {
                putExtra(ReminderAlarmReceiver.EXTRA_ID, id)
                putExtra(ReminderAlarmReceiver.EXTRA_TITLE, title)
            }
            val pi = PendingIntent.getBroadcast(
                ctx, (id and 0x7FFFFFFF).toInt(), i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
            if (canExact) {
                try {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
                } catch (_: SecurityException) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
                }
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            }
        }
    }
}
