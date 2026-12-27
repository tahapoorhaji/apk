package com.nava.lifeos.skills

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.MediaStore
import android.view.KeyEvent
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.DialogStateManager
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nova.lifeos.NovaNotificationListener
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Music skill using official MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH for artist/song playback,
 * plus MediaSessionManager and distinct KEYCODE_MEDIA_PLAY / PAUSE / NEXT / PREVIOUS dispatch.
 */
class MusicSkill @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dialogStateManager: DialogStateManager,
) : NavaSkill {
    override val id = "music"
    override val category = SkillCategory.MEDIA
    override val priority = 86

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.PlayMusicSearch ||
            parsed.intent is UtteranceIntent.MediaControl

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val isFa = context.isPersian
        return when (val i = parsed.intent) {
            is UtteranceIntent.PlayMusicSearch -> playFromSearch(i.query, isFa)
            is UtteranceIntent.MediaControl -> dispatchControl(i.action, isFa)
            else -> SkillResult.NotHandled()
        }
    }

    private fun playFromSearch(query: String, isFa: Boolean): SkillResult {
        dialogStateManager.recordAction("music", targetName = query)
        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            putExtra(SearchManager.QUERY, query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = runCatching {
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent); true
            } else false
        }.getOrDefault(false)

        return if (ok) {
            SkillResult.SpokenReply(
                replyText = if (isFa) "پخش «$query» در برنامه موسیقی شروع شد." else "Playing \"$query\" in your music app.",
                card = ActionCardData("music", query, if (isFa) "پخش موسیقی" else "Music playback"),
            )
        } else {
            SkillResult.SpokenReply(
                replyText = if (isFa) "اپ موسیقی سازگار برای جستجوی «$query» پیدا نشد." else "No compatible music player found for \"$query\".",
            )
        }
    }

    private fun dispatchControl(action: String, isFa: Boolean): SkillResult {
        dialogStateManager.recordAction("music")
        val viaSession = NovaNotificationListener.controlActiveMedia(context, action)
        if (!viaSession) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val keyCode = when (action) {
                "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
                "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
                "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
                else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            }
            if (am != null) {
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            }
        }
        val labelFa = when (action) {
            "next" -> "آهنگ بعدی."
            "previous" -> "آهنگ قبلی."
            "pause" -> "پخش متوقف شد."
            else -> "پخش ادامه پیدا کرد."
        }
        val labelEn = when (action) {
            "next" -> "Skipped to next track."
            "previous" -> "Went to previous track."
            "pause" -> "Playback paused."
            else -> "Playback resumed."
        }
        return SkillResult.SpokenReply(replyText = if (isFa) labelFa else labelEn)
    }
}
