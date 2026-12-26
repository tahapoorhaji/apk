package com.nava.lifeos.skills

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.data.JalaliCalendar
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject

/**
 * Official device utilities: Flashlight, Volume, Ringer, Battery, Time/Jalali Date,
 * Safe Persian Math & Discounts, System Panels, Web Search, and Chit-Chat/Capabilities.
 */
class DeviceUtilitySkill @Inject constructor(
    @ApplicationContext private val context: Context,
) : NavaSkill {
    override val id = "device_utility"
    override val category = SkillCategory.UTILITIES
    override val priority = 80

    @Volatile private var torchOn = false

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        when (parsed.intent) {
            is UtteranceIntent.Flashlight,
            is UtteranceIntent.Volume,
            is UtteranceIntent.RingerMode,
            UtteranceIntent.BatteryStatus,
            UtteranceIntent.TimeAndDate,
            is UtteranceIntent.Calculate,
            is UtteranceIntent.OpenSystemPanel,
            is UtteranceIntent.WebSearch,
            is UtteranceIntent.ChitChat,
            UtteranceIntent.ShowCapabilities -> true
            else -> false
        }

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val isFa = context.isPersian
        return when (val i = parsed.intent) {
            is UtteranceIntent.Flashlight -> toggleTorch(i.enabled, isFa)
            is UtteranceIntent.Volume -> adjustVolume(i.action, i.percent, isFa)
            is UtteranceIntent.RingerMode -> setRinger(i.mode, isFa)
            UtteranceIntent.BatteryStatus -> battery(isFa)
            UtteranceIntent.TimeAndDate -> timeAndDate(isFa)
            is UtteranceIntent.Calculate -> SkillResult.SpokenReply(
                replyText = if (isFa) "جواب میشه ${i.result.formattedFa}" else "The result is ${i.result.formattedEn}",
                card = ActionCardData("math", i.result.expression, if (isFa) i.result.formattedFa else i.result.formattedEn),
            )
            is UtteranceIntent.OpenSystemPanel -> openPanel(i.panel, isFa)
            is UtteranceIntent.WebSearch -> webSearch(i.query, i.youtube, isFa)
            is UtteranceIntent.ChitChat -> SkillResult.SpokenReply(if (isFa) i.replyFa else i.replyEn)
            UtteranceIntent.ShowCapabilities -> SkillResult.SpokenReply(
                replyText = if (isFa) {
                    "می‌تونم آلارم و تایمر بذارم، تماس بگیرم، پیامک‌هاتو بخونم، با نشان و بلد مسیریابی کنم، آهنگ پخش کنم، اپ باز کنم، چراغ قوه و صدا رو کنترل کنم و درصد و تخفیف حساب کنم."
                } else {
                    "I can set alarms & timers, call contacts, read SMS, navigate in Neshan/Balad/Maps/Waze, play music, launch apps, toggle flashlight/volume, and calculate discounts."
                },
            )
            else -> SkillResult.NotHandled()
        }
    }

    private fun toggleTorch(target: Boolean?, isFa: Boolean): SkillResult {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return SkillResult.SpokenReply(if (isFa) "دوربین در دسترس نیست." else "Camera unavailable.")
        val desired = target ?: !torchOn
        val ok = runCatching {
            val camId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return@runCatching false
            cm.setTorchMode(camId, desired)
            torchOn = desired
            true
        }.getOrDefault(false)
        return SkillResult.SpokenReply(
            replyText = if (ok) {
                if (isFa) {
                    if (desired) "چراغ قوه روشن شد." else "چراغ قوه خاموش شد."
                } else {
                    if (desired) "Flashlight turned on." else "Flashlight turned off."
                }
            } else {
                if (isFa) "تغییر وضعیت چراغ قوه ممکن نشد." else "Couldn't toggle flashlight."
            },
        )
    }

    private fun adjustVolume(action: String, percent: Int?, isFa: Boolean): SkillResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return SkillResult.SpokenReply(if (isFa) "کنترل صدا در دسترس نیست." else "Audio unavailable.")
        val stream = AudioManager.STREAM_MUSIC
        when (action) {
            "up" -> am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            "down" -> am.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            "mute" -> am.setStreamVolume(stream, 0, AudioManager.FLAG_SHOW_UI)
            "set" -> {
                val max = am.getStreamMaxVolume(stream)
                val target = ((percent ?: 50) / 100.0 * max).toInt().coerceIn(0, max)
                am.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
            }
        }
        return SkillResult.SpokenReply(
            replyText = when (action) {
                "up" -> if (isFa) "صدا زیاد شد." else "Volume turned up."
                "down" -> if (isFa) "صدا کم شد." else "Volume turned down."
                "mute" -> if (isFa) "صدا قطع شد." else "Muted."
                else -> if (isFa) "صدا روی ${JalaliCalendar.toPersianDigits((percent ?: 50).toString())} درصد تنظیم شد." else "Volume set to ${percent ?: 50}%."
            },
        )
    }

    private fun setRinger(mode: String, isFa: Boolean): SkillResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return SkillResult.SpokenReply(if (isFa) "تنظیم صدا ممکن نشد." else "Unavailable.")
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (mode == "silent" && nm != null && !nm.isNotificationPolicyAccessGranted) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) "برای حالت سایلنت نیاز به مجوز Do Not Disturb است." else "Do Not Disturb access is needed for silent mode.",
            )
        }
        val target = if (mode == "silent") AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_VIBRATE
        val ok = runCatching { am.ringerMode = target; true }.getOrDefault(false)
        return SkillResult.SpokenReply(
            replyText = if (ok) {
                if (isFa) {
                    if (mode == "silent") "گوشی روی حالت سکوت رفت." else "گوشی روی ویبره رفت."
                } else {
                    if (mode == "silent") "Phone set to silent." else "Phone set to vibrate."
                }
            } else {
                if (isFa) "تغییر حالت زنگ ممکن نشد." else "Couldn't change ringer mode."
            },
        )
    }

    private fun battery(isFa: Boolean): SkillResult {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val pctText = if (isFa) "${JalaliCalendar.toPersianDigits(pct.toString())} درصد" else "$pct%"
        val reply = if (pct < 0) {
            if (isFa) "اطلاعات باتری خوانده نشد." else "Battery info unavailable."
        } else if (isFa) {
            "شارژ گوشی $pctText${if (charging) " و در حال شارژه." else "."}"
        } else {
            "Battery is at $pctText${if (charging) " and charging." else "."}"
        }
        return SkillResult.SpokenReply(reply, card = ActionCardData("battery", if (isFa) "وضعیت باتری" else "Battery", pctText))
    }

    private fun timeAndDate(isFa: Boolean): SkillResult {
        val time = JalaliCalendar.formatPersianTime()
        val date = JalaliCalendar.formatPersianDate()
        val reply = if (isFa) {
            "الان ساعت $time است. امروز $date."
        } else {
            val now = java.text.SimpleDateFormat("HH:mm, EEEE d MMMM", Locale.ENGLISH).format(java.util.Date())
            "It's $now."
        }
        return SkillResult.SpokenReply(reply, card = ActionCardData("time", if (isFa) time else java.text.SimpleDateFormat("HH:mm", Locale.ENGLISH).format(java.util.Date()), date))
    }

    private fun openPanel(panel: String, isFa: Boolean): SkillResult {
        val action = when (panel) {
            "wifi" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val ok = runCatching {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
        }.getOrDefault(false)
        return SkillResult.SpokenReply(
            if (ok) {
                if (isFa) "تنظیمات $panel باز شد." else "Opened $panel settings."
            } else {
                if (isFa) "باز کردن تنظیمات ممکن نشد." else "Could not open settings."
            },
        )
    }

    private fun webSearch(query: String, youtube: Boolean, isFa: Boolean): SkillResult {
        val encoded = Uri.encode(query)
        val url = if (youtube) "https://www.youtube.com/results?search_query=$encoded"
        else "https://www.google.com/search?q=$encoded"
        val ok = runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
        }.getOrDefault(false)
        return SkillResult.SpokenReply(
            if (ok) {
                if (isFa) "جستجوی «$query» باز شد." else "Searching for \"$query\"."
            } else {
                if (isFa) "مرورگر برای جستجو پیدا نشد." else "No browser found."
            },
        )
    }
}
