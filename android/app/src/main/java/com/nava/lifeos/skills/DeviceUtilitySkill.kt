package com.nava.lifeos.skills

import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.DialogStateManager
import com.nava.lifeos.core.skills.NavaNavEvents
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.core.voice.PersianSpeechFormatter
import com.nava.lifeos.data.JalaliCalendar
import com.nava.lifeos.data.NavaPreferences
import com.nava.lifeos.data.NavigatorApp
import com.nova.lifeos.NovaNotificationListener
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import java.util.Locale
import javax.inject.Inject

/**
 * Complete device utilities skill with 2-minute DialogStateManager pronoun memory:
 *  - Flashlight, Volume, Screen Brightness, Normal/Silent/Vibrate Ringer
 *  - Wi-Fi / Bluetooth / Mobile Data / Hotspot / Airplane settings intents
 *  - Read/Clear Notifications (NovaNotificationListener)
 *  - Clipboard Read/Copy & Save Contact (ACTION_INSERT)
 *  - Scientific Math, Unit Converter, Discounts, Battery, Time/Jalali Date, Web Search & Backup trigger
 */
class DeviceUtilitySkill @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dialogStateManager: DialogStateManager,
    private val preferences: NavaPreferences,
) : NavaSkill {
    override val id = "device_utility"
    override val category = SkillCategory.UTILITIES
    override val priority = 80

    @Volatile private var torchOn = false

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        when (parsed.intent) {
            is UtteranceIntent.Flashlight,
            is UtteranceIntent.Volume,
            is UtteranceIntent.Brightness,
            is UtteranceIntent.RingerMode,
            UtteranceIntent.BatteryStatus,
            is UtteranceIntent.SetBatteryReminder,
            is UtteranceIntent.ChangeNavaSetting,
            is UtteranceIntent.OpenNavaScreen,
            UtteranceIntent.TimeAndDate,
            is UtteranceIntent.Calculate,
            is UtteranceIntent.ScientificCalc,
            is UtteranceIntent.UnitConvert,
            is UtteranceIntent.OpenSystemPanel,
            is UtteranceIntent.ReadNotifications,
            UtteranceIntent.ClearNotifications,
            is UtteranceIntent.ClipboardAction,
            is UtteranceIntent.SaveContact,
            UtteranceIntent.ExportBackup,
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
            is UtteranceIntent.Brightness -> adjustBrightness(i.action, i.percent, isFa)
            is UtteranceIntent.RingerMode -> setRinger(i.mode, isFa)
            UtteranceIntent.BatteryStatus -> battery(isFa)
            is UtteranceIntent.SetBatteryReminder -> setBatteryReminder(i, isFa)
            is UtteranceIntent.ChangeNavaSetting -> changeNavaSetting(i, isFa)
            is UtteranceIntent.OpenNavaScreen -> openNavaScreen(i.screen, isFa)
            UtteranceIntent.TimeAndDate -> timeAndDate(isFa)
            is UtteranceIntent.Calculate -> {
                val reply = if (isFa) "جواب میشه ${i.result.formattedFa}" else "The result is ${i.result.formattedEn}"
                SkillResult.SpokenReply(
                    replyText = reply,
                    spokenText = if (isFa) PersianSpeechFormatter.formatForSpeech(reply) else null,
                    card = ActionCardData("math", i.result.expression, if (isFa) i.result.formattedFa else i.result.formattedEn),
                )
            }
            is UtteranceIntent.ScientificCalc -> SkillResult.SpokenReply(
                replyText = if (isFa) "جواب میشه ${i.result.formattedFa}" else "Result: ${i.result.formattedEn}",
                spokenText = if (isFa) PersianSpeechFormatter.formatForSpeech("جواب میشه ${i.result.formattedFa}") else null,
                card = ActionCardData("math", i.result.expression, if (isFa) i.result.formattedFa else i.result.formattedEn),
            )
            is UtteranceIntent.UnitConvert -> SkillResult.SpokenReply(
                replyText = if (isFa) i.result.formattedFa else i.result.formattedEn,
                spokenText = if (isFa) PersianSpeechFormatter.formatForSpeech(i.result.formattedFa) else null,
                card = ActionCardData("math", i.result.expression, if (isFa) i.result.formattedFa else i.result.formattedEn),
            )
            is UtteranceIntent.OpenSystemPanel -> openPanel(i.panel, isFa)
            is UtteranceIntent.ReadNotifications -> readNotifications(i.limit, isFa)
            UtteranceIntent.ClearNotifications -> clearNotifications(isFa)
            is UtteranceIntent.ClipboardAction -> handleClipboard(i.action, i.text, isFa)
            is UtteranceIntent.SaveContact -> saveContact(i.name, i.phone, isFa)
            UtteranceIntent.ExportBackup -> SkillResult.SpokenReply(
                replyText = if (isFa) "برای ذخیره فایل پشتیبان (JSON)، از بخش تنظیمات گزینه پشتیبان‌گیری را بزن." else "Open Settings to export or restore your JSON backup.",
                card = ActionCardData("backup", if (isFa) "پشتیبان‌گیری JSON" else "JSON Backup", if (isFa) "از تنظیمات قابل اجراست" else "Available in Settings"),
            )
            is UtteranceIntent.WebSearch -> webSearch(i.query, i.youtube, isFa)
            is UtteranceIntent.ChitChat -> SkillResult.SpokenReply(if (isFa) i.replyFa else i.replyEn)
            UtteranceIntent.ShowCapabilities -> SkillResult.SpokenReply(
                replyText = if (isFa) {
                    "می‌تونم آلارم و تایمر بذارم، با خط دلخواه تماس بگیرم، پیامک‌ها و کد تایید رو بخونم، با نشان و بلد دقیق مسیریابی کنم، ویکی‌پدیا و آب‌وهوا بپرسم، خرج و دنگ ثبت کنم، نور و صدا و اعلان‌ها رو مدیریت کنم، و تبدیل واحد و محاسبات علمی انجام بدم."
                } else {
                    "I can set alarms & timers, call specific carriers, read SMS & OTPs, navigate in Neshan/Balad/Maps/Waze, look up Wikipedia & weather, log expenses & split bills, manage brightness/notifications/clipboard, and do scientific math & unit conversions."
                },
            )
            else -> SkillResult.NotHandled()
        }
    }

    private fun toggleTorch(target: Boolean?, isFa: Boolean): SkillResult {
        dialogStateManager.recordAction("flashlight")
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
        dialogStateManager.recordAction("volume")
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

    private fun adjustBrightness(action: String, percent: Int?, isFa: Boolean): SkillResult {
        dialogStateManager.recordAction("brightness")
        if (!Settings.System.canWrite(context)) {
            val i = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(i) }
            return SkillResult.SpokenReply(
                replyText = if (isFa) "برای تغییر نور صفحه، مجوز تغییر تنظیمات سیستم را فعال کن." else "Enable 'Modify system settings' permission to adjust brightness.",
            )
        }
        val cr = context.contentResolver
        val cur = runCatching { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS) }.getOrDefault(128)
        val next = when (action) {
            "set" -> ((percent ?: 60) / 100.0 * 255.0).toInt().coerceIn(15, 255)
            "down" -> (cur - 55).coerceIn(15, 255)
            else -> (cur + 55).coerceIn(15, 255)
        }
        runCatching {
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, next)
        }
        val pct = ((next / 255.0) * 100).toInt()
        return SkillResult.SpokenReply(
            replyText = if (isFa) "نور صفحه روی ${JalaliCalendar.toPersianDigits(pct.toString())} درصد تنظیم شد." else "Screen brightness set to $pct%.",
        )
    }

    private fun setRinger(mode: String, isFa: Boolean): SkillResult {
        dialogStateManager.recordAction("volume")
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return SkillResult.SpokenReply(if (isFa) "تنظیم صدا ممکن نشد." else "Unavailable.")
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (mode == "silent" && nm != null && !nm.isNotificationPolicyAccessGranted) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) "برای حالت سایلنت نیاز به مجوز Do Not Disturb است." else "Do Not Disturb access is needed for silent mode.",
            )
        }
        val target = when (mode) {
            "silent" -> AudioManager.RINGER_MODE_SILENT
            "normal" -> AudioManager.RINGER_MODE_NORMAL
            else -> AudioManager.RINGER_MODE_VIBRATE
        }
        val ok = runCatching { am.ringerMode = target; true }.getOrDefault(false)
        return SkillResult.SpokenReply(
            replyText = if (ok) {
                when (mode) {
                    "silent" -> if (isFa) "گوشی روی حالت سکوت رفت." else "Phone set to silent."
                    "normal" -> if (isFa) "حالت زنگ گوشی عادی شد." else "Ringer mode set to normal."
                    else -> if (isFa) "گوشی روی ویبره رفت." else "Phone set to vibrate."
                }
            } else {
                if (isFa) "تغییر حالت زنگ ممکن نشد." else "Couldn't change ringer mode."
            },
        )
    }

    private fun readNotifications(limit: Int, isFa: Boolean): SkillResult {
        if (!NovaNotificationListener.isConnected()) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) "برای خوندن اعلان‌ها، دسترسی اعلان‌ها رو در تنظیمات فعال کن." else "Enable Notification Access in Settings first.",
            )
        }
        val raw = NovaNotificationListener.getRecentJson()
        val items = runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<String>()
            for (i in 0 until arr.length().coerceAtMost(limit)) {
                val o = arr.getJSONObject(i)
                val app = o.optString("app")
                val title = o.optString("title")
                val text = o.optString("text")
                list.add("$app: $title $text".trim())
            }
            list
        }.getOrDefault(emptyList())
        if (items.isEmpty()) {
            return SkillResult.SpokenReply(if (isFa) "اعلان جدیدی نداری." else "No recent notifications.")
        }
        val summary = items.joinToString(if (isFa) "؛ " else "; ")
        return SkillResult.SpokenReply(
            replyText = if (isFa) "آخرین اعلان‌ها: $summary" else "Recent notifications: $summary",
            card = ActionCardData("notifications", if (isFa) "اعلان‌های اخیر" else "Recent Notifications", summary.take(180)),
        )
    }

    private fun clearNotifications(isFa: Boolean): SkillResult {
        if (!NovaNotificationListener.isConnected()) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) "ابتدا دسترسی اعلان‌ها را در تنظیمات فعال کن." else "Enable Notification Access first.",
            )
        }
        NovaNotificationListener.clearAll()
        return SkillResult.SpokenReply(if (isFa) "اعلان‌ها پاک شدند." else "Notifications cleared.")
    }

    private fun handleClipboard(action: String, text: String, isFa: Boolean): SkillResult {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return SkillResult.SpokenReply(if (isFa) "کلیپ‌بورد در دسترس نیست." else "Clipboard unavailable.")
        return if (action == "copy" && text.isNotBlank()) {
            cm.setPrimaryClip(ClipData.newPlainText("Nava", text))
            SkillResult.SpokenReply(if (isFa) "توی کلیپ‌بورد کپی شد." else "Copied to clipboard.")
        } else {
            val clipText = runCatching { cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() }.getOrNull().orEmpty()
            if (clipText.isBlank()) {
                SkillResult.SpokenReply(if (isFa) "کلیپ‌بورد خالی است." else "Clipboard is empty.")
            } else {
                SkillResult.SpokenReply(
                    replyText = if (isFa) "متن داخل کلیپ‌بورد: $clipText" else "Clipboard contains: $clipText",
                    card = ActionCardData("clipboard", if (isFa) "کلیپ‌بورد" else "Clipboard", clipText.take(180)),
                )
            }
        }
    }

    private fun saveContact(name: String, phone: String, isFa: Boolean): SkillResult {
        val i = Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
            if (name.isNotBlank()) putExtra(ContactsContract.Intents.Insert.NAME, name)
            if (phone.isNotBlank()) putExtra(ContactsContract.Intents.Insert.PHONE, phone)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = runCatching { context.startActivity(i); true }.getOrDefault(false)
        return SkillResult.SpokenReply(
            replyText = if (ok) {
                if (isFa) "فرم ذخیره مخاطب ${name.ifBlank { "" }} باز شد." else "Opened contact form."
            } else {
                if (isFa) "باز کردن مخاطبین ممکن نشد." else "Couldn't open contacts."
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

    private suspend fun setBatteryReminder(intent: UtteranceIntent.SetBatteryReminder, isFa: Boolean): SkillResult {
        if (intent.isLowBattery) {
            preferences.setLowBatteryReminderEnabled(intent.enabled)
            val reply = if (isFa) {
                if (intent.enabled) "یادآور باتری ضعیف روی ۱۵ درصد روشن شد." else "یادآور باتری ضعیف خاموش شد."
            } else {
                if (intent.enabled) "Low battery reminder enabled at 15%." else "Low battery reminder disabled."
            }
            return SkillResult.SpokenReply(reply, card = ActionCardData("battery", if (isFa) "یادآور باتری ضعیف" else "Low Battery Reminder", if (intent.enabled) "۱۵٪ فعال" else "خاموش"))
        }
        preferences.setChargingReminderEnabled(intent.enabled)
        intent.thresholdPercent?.let { preferences.setFullChargeThreshold(it) }
        val th = intent.thresholdPercent
        val reply = if (isFa) {
            when {
                !intent.enabled -> "یادآور شارژ کامل خاموش شد."
                th != null -> "یادآور شارژ روی ${JalaliCalendar.toPersianDigits(th.toString())} درصد روشن شد."
                else -> "یادآور شارژ کامل روشن شد."
            }
        } else {
            when {
                !intent.enabled -> "Charging reminder disabled."
                th != null -> "Charging reminder set to $th%."
                else -> "Charging reminder enabled."
            }
        }
        return SkillResult.SpokenReply(reply, card = ActionCardData("battery", if (isFa) "یادآور شارژ" else "Charging Reminder", if (intent.enabled) (th?.let { "${JalaliCalendar.toPersianDigits(it.toString())}٪" } ?: if (isFa) "فعال" else "On") else if (isFa) "خاموش" else "Off"))
    }

    private suspend fun changeNavaSetting(intent: UtteranceIntent.ChangeNavaSetting, isFa: Boolean): SkillResult {
        return when (intent.setting) {
            "voice_replies" -> {
                val en = intent.boolValue ?: true
                preferences.setVoiceRepliesEnabled(en)
                SkillResult.SpokenReply(
                    replyText = if (isFa) {
                        if (en) "پاسخ صوتی روشن شد." else "پاسخ صوتی خاموش شد. از این به بعد فقط متنی جواب میدم."
                    } else {
                        if (en) "Voice replies enabled." else "Voice replies muted."
                    },
                    card = ActionCardData("settings", if (isFa) "پاسخ صوتی" else "Voice Replies", if (en) if (isFa) "روشن" else "On" else if (isFa) "خاموش" else "Muted"),
                )
            }
            "auto_relisten" -> {
                val en = intent.boolValue ?: true
                preferences.setAutoRelisten(en)
                SkillResult.SpokenReply(
                    replyText = if (isFa) {
                        if (en) "گوش دادن خودکار روشن شد." else "گوش دادن خودکار خاموش شد."
                    } else {
                        if (en) "Auto-relisten enabled." else "Auto-relisten disabled."
                    },
                    card = ActionCardData("settings", if (isFa) "گوش دادن خودکار" else "Auto-Relisten", if (en) if (isFa) "روشن" else "On" else if (isFa) "خاموش" else "Off"),
                )
            }
            "navigator" -> {
                val nav = NavigatorApp.entries.firstOrNull { it.id == intent.stringValue } ?: NavigatorApp.AUTO
                preferences.setNavigator(nav)
                val labelFa = when (nav) {
                    NavigatorApp.NESHAN -> "نشان"
                    NavigatorApp.BALAD -> "بلد"
                    NavigatorApp.GOOGLE_MAPS -> "گوگل مپس"
                    NavigatorApp.WAZE -> "ویز"
                    NavigatorApp.AUTO -> "خودکار"
                }
                SkillResult.SpokenReply(
                    replyText = if (isFa) "مسیریاب پیش‌فرض روی $labelFa تنظیم شد." else "Default navigator set to ${nav.id}.",
                    card = ActionCardData("settings", if (isFa) "مسیریاب پیش‌فرض" else "Default Navigator", labelFa),
                )
            }
            else -> SkillResult.NotHandled()
        }
    }

    private fun openNavaScreen(screen: String, isFa: Boolean): SkillResult {
        val route = if (screen == "models") "models" else "settings"
        NavaNavEvents.navigateTo(route)
        return SkillResult.SpokenReply(
            replyText = if (isFa) {
                if (route == "models") "صفحه صداها و مدل‌های آفلاین باز شد." else "تنظیمات نوا باز شد."
            } else {
                if (route == "models") "Opened Voices & Models." else "Opened Nava Settings."
            },
            card = ActionCardData("settings", if (route == "models") if (isFa) "صداها و مدل‌ها" else "Voices & Models" else if (isFa) "تنظیمات نوا" else "Nava Settings", ""),
        )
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
        return SkillResult.SpokenReply(
            replyText = reply,
            spokenText = if (isFa) PersianSpeechFormatter.formatForSpeech(reply) else null,
            card = ActionCardData("time", if (isFa) time else java.text.SimpleDateFormat("HH:mm", Locale.ENGLISH).format(java.util.Date()), date),
        )
    }

    private fun openPanel(panel: String, isFa: Boolean): SkillResult {
        if (panel == "wifi" || panel == "bluetooth") dialogStateManager.recordAction(panel)
        val (action, labelFa) = when (panel) {
            "wifi" -> (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS) to "وای‌فای"
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS to "بلوتوث"
            "data" -> (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIRELESS_SETTINGS) to "اینترنت همراه"
            "hotspot" -> Settings.ACTION_WIRELESS_SETTINGS to "هات‌اسپات"
            "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS to "حالت هواپیما"
            else -> Settings.ACTION_SETTINGS to "تنظیمات"
        }
        val ok = runCatching {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
        }.getOrDefault(false)
        return SkillResult.SpokenReply(
            if (ok) {
                if (isFa) "تنظیمات $labelFa باز شد." else "Opened $panel settings."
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
            card = ActionCardData("web", query, url, url = url),
        )
    }
}
