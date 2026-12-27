package com.nava.lifeos.skills

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.provider.AlarmClock
import android.content.Intent
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.data.MemoryDao
import com.nava.lifeos.data.MemoryEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Headless Room-backed Personal Memory + Voice Routines skill:
 *  - "یادت باشه که رمز مودم ..." / "چی درباره مودم بهت گفتم؟"
 *  - "شب بخیر" (vibrate/silent + alarm check)
 *  - "حالت رانندگی" (volume up + ready for nav/SMS)
 *  - "حالت مطالعه" (vibrate + 25m focus session hint)
 */
class RoutineMemorySkill @Inject constructor(
    @ApplicationContext private val context: Context,
    private val memoryDao: MemoryDao,
) : NavaSkill {
    override val id = "routine_memory"
    override val category = SkillCategory.ROUTINES_MEMORY
    override val priority = 84

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.SaveMemory ||
            parsed.intent is UtteranceIntent.RecallMemory ||
            parsed.intent is UtteranceIntent.RunRoutine

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val isFa = context.isPersian
        return when (val i = parsed.intent) {
            is UtteranceIntent.SaveMemory -> withContext(Dispatchers.IO) {
                memoryDao.insert(MemoryEntity(topic = i.topic, content = i.content))
                SkillResult.SpokenReply(
                    replyText = if (isFa) "باشه، یادم می‌مونه: «${i.content}»." else "Saved to memory: \"${i.content}\".",
                    card = ActionCardData("memory", if (isFa) "در حافظه ذخیره شد" else "Saved", i.content),
                )
            }
            is UtteranceIntent.RecallMemory -> withContext(Dispatchers.IO) {
                val hits = memoryDao.search(i.query)
                if (hits.isEmpty()) {
                    SkillResult.SpokenReply(
                        replyText = if (isFa) "چیزی درباره «${i.query}» توی حافظه‌ام نیست." else "Nothing saved about \"${i.query}\".",
                    )
                } else {
                    val best = hits.first()
                    SkillResult.SpokenReply(
                        replyText = if (isFa) "یادم هست: ${best.content}" else "I remember: ${best.content}",
                        card = ActionCardData("memory", best.topic, best.content),
                    )
                }
            }
            is UtteranceIntent.RunRoutine -> runRoutine(i.routineId, isFa)
            else -> SkillResult.NotHandled()
        }
    }

    private fun runRoutine(routineId: String, isFa: Boolean): SkillResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        return when (routineId) {
            "good_night" -> {
                val canSilent = nm?.isNotificationPolicyAccessGranted == true
                runCatching {
                    am?.ringerMode = if (canSilent) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_VIBRATE
                }
                val alarmIntent = Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(alarmIntent) }
                SkillResult.SpokenReply(
                    replyText = if (isFa) {
                        "شب بخیر! گوشی روی حالت ${if (canSilent) "سکوت" else "ویبره"} رفت و لیست آلارم‌ها باز شد."
                    } else {
                        "Good night! Ringer silenced and alarms opened."
                    },
                    card = ActionCardData("routine", if (isFa) "روتین شب بخیر" else "Good night routine", if (canSilent) "سكوت" else "ویبره"),
                )
            }
            "driving" -> {
                if (am != null) {
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, (max * 0.85).toInt(), 0) }
                }
                SkillResult.SpokenReply(
                    replyText = if (isFa) {
                        "حالت رانندگی فعال شد؛ صدا زیاد شد. هر وقت خواستی بگو «بریم ...» یا «پیام‌هامو بخون»."
                    } else {
                        "Driving mode active. Volume raised and ready for navigation or SMS."
                    },
                    card = ActionCardData("routine", if (isFa) "حالت رانندگی" else "Driving mode", if (isFa) "صدا بالا · آماده مسیریابی" else "Volume up"),
                )
            }
            "study" -> {
                runCatching { am?.ringerMode = AudioManager.RINGER_MODE_VIBRATE }
                val focusIntent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, 25 * 60)
                    putExtra(AlarmClock.EXTRA_MESSAGE, if (isFa) "تمرکز مطالعه نوا" else "Nava Study Focus")
                    putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(focusIntent) }
                SkillResult.SpokenReply(
                    replyText = if (isFa) {
                        "حالت مطالعه فعال شد؛ گوشی روی ویبره رفت و تایمر تمرکز ۲۵ دقیقه‌ای شروع شد."
                    } else {
                        "Study mode active: vibrate on and 25-minute focus timer started."
                    },
                    card = ActionCardData("focus", if (isFa) "حالت مطالعه" else "Study mode", if (isFa) "۲۵ دقیقه تمرکز" else "25m focus"),
                )
            }
            else -> SkillResult.NotHandled()
        }
    }
}
