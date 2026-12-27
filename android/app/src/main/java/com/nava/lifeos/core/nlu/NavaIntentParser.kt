package com.nava.lifeos.core.nlu

import com.nava.lifeos.data.NavigatorApp

sealed interface UtteranceIntent {
    // Alarm & Timer
    data class SetAlarm(val hour: Int, val minute: Int, val label: String = "نوا") : UtteranceIntent
    data class SetTimer(val durationSeconds: Int, val label: String = "نوا") : UtteranceIntent
    data object ShowAlarms : UtteranceIntent

    // Focus / Pomodoro
    data class StartFocusTimer(val durationMinutes: Int, val label: String = "تمرکز") : UtteranceIntent

    // Calendar & Daily Tasks
    data class AddCalendarEvent(
        val title: String,
        val dayOffset: Int,
        val hour: Int,
        val minute: Int,
        val openSystemCalendar: Boolean = false,
    ) : UtteranceIntent
    data class ShowSchedule(val dayOffset: Int) : UtteranceIntent
    data class AddTask(val title: String) : UtteranceIntent
    data class CompleteTask(val titleQuery: String) : UtteranceIntent

    // SOS Emergency
    data object TriggerSos : UtteranceIntent

    // Bank & OTP SMS (permission-gated)
    data class ReadLatestOtp(val copyToClipboard: Boolean = true) : UtteranceIntent
    data object ReadLatestBankSms : UtteranceIntent

    // Calling
    data class CallContact(val query: String, val directNumber: String? = null) : UtteranceIntent

    // SMS
    data object ReadUnreadSms : UtteranceIntent
    data class ReadSmsFrom(val senderQuery: String) : UtteranceIntent
    data class SendSms(val recipient: String, val body: String) : UtteranceIntent

    // Messengers
    data class SendMessengerMessage(val appKey: String, val recipient: String, val body: String) : UtteranceIntent

    // Navigation
    data class Navigate(val destination: String, val preferredApp: NavigatorApp? = null, val isPoiSearch: Boolean = false) : UtteranceIntent

    // Music
    data class PlayMusicSearch(val query: String) : UtteranceIntent
    data class MediaControl(val action: String) : UtteranceIntent

    // Apps
    data class LaunchApp(val query: String) : UtteranceIntent

    // Reminders & Notes
    data class CreateReminder(val title: String, val delayMinutes: Int) : UtteranceIntent
    data class CreateNote(val text: String) : UtteranceIntent

    // Device utilities
    data class Flashlight(val enabled: Boolean?) : UtteranceIntent
    data class Volume(val action: String, val percent: Int? = null) : UtteranceIntent
    data class RingerMode(val mode: String) : UtteranceIntent
    data object BatteryStatus : UtteranceIntent
    data object TimeAndDate : UtteranceIntent
    data class Calculate(val result: PersianMathEvaluator.MathResult) : UtteranceIntent
    data class OpenSystemPanel(val panel: String) : UtteranceIntent
    data class WebSearch(val query: String, val youtube: Boolean = false) : UtteranceIntent
    data class ChitChat(val replyFa: String, val replyEn: String) : UtteranceIntent
    data object ShowCapabilities : UtteranceIntent

    // Optional Layer 3 Accessibility fallback
    data class AccessibilityAction(val kind: String, val arg: String = "") : UtteranceIntent

    // Multi-turn clarification follow-ups
    data class FollowUpChoice(val index: Int? = null, val text: String) : UtteranceIntent

    data class Unknown(val raw: String) : UtteranceIntent
}

data class ParsedUtterance(
    val raw: String,
    val prepared: String,
    val intent: UtteranceIntent,
    val confidence: Int,
)

/**
 * Pure-Kotlin Unicode-safe Persian & English intent parser.
 * Zero ASCII \\b bugs, handles casual AND formal Persian, fuzzy ASR slips,
 * verb-less app names, relative timers/alarms, focus timer, calendar & tasks,
 * SOS, OTP/bank SMS, Neshan/Balad/Waze/Maps, music search, SMS reading/filtering,
 * and contact/carrier disambiguation replies.
 */
object NavaIntentParser {

    private val MESSENGERS: List<Pair<String, Regex>> = listOf(
        "telegram" to Regex("(?<![\\p{L}\\p{N}])(?:تلگرام|telegram)(?![\\p{L}\\p{N}])"),
        "whatsapp" to Regex("(?<![\\p{L}\\p{N}])(?:واتساپ|whatsapp)(?![\\p{L}\\p{N}])"),
        "eitaa" to Regex("(?<![\\p{L}\\p{N}])(?:ایتا|eitaa)(?![\\p{L}\\p{N}])"),
        "bale" to Regex("(?<![\\p{L}\\p{N}])(?:بله|bale)(?![\\p{L}\\p{N}])"),
        "rubika" to Regex("(?<![\\p{L}\\p{N}])(?:روبیکا|rubika)(?![\\p{L}\\p{N}])"),
        "soroush" to Regex("(?<![\\p{L}\\p{N}])(?:سروش|soroush)(?![\\p{L}\\p{N}])"),
        "shad" to Regex("(?<![\\p{L}\\p{N}])(?:شاد|shad)(?![\\p{L}\\p{N}])"),
        "gap" to Regex("(?<![\\p{L}\\p{N}])(?:گپ|gap)(?![\\p{L}\\p{N}])"),
    )

    private val PHONE_RX = Regex("^\\+?\\d{7,15}$")

    fun parse(rawInput: String): ParsedUtterance {
        val raw = rawInput.trim()
        val text = PersianNormalizer.prepareForNlu(raw)
        if (text.isEmpty()) return ParsedUtterance(raw, "", UtteranceIntent.Unknown(raw), 0)

        // 0. Quick ordinal choice replies ("اولی", "دومی", "شماره 2", "1", "2")
        parseOrdinalChoice(text)?.let {
            return ParsedUtterance(raw, text, UtteranceIntent.FollowUpChoice(it, text), 88)
        }

        // 1. Chit-chat & capabilities
        if (Regex("^(?:سلام|درود|hi|hello|hey|صبح بخیر|عصر بخیر|شب بخیر)(?:\\s|$)").containsMatchIn(text) && text.length < 28) {
            return ParsedUtterance(
                raw, text,
                UtteranceIntent.ChitChat("سلام! من نوا هستم. چطور می‌تونم کمکت کنم؟", "Hi! I'm Nava. How can I help?"),
                96,
            )
        }
        if (Regex("چطور(?:\\s*است)?|حالت چطور|خوبی|چه خبر|how are you").containsMatchIn(text) && text.length < 30) {
            return ParsedUtterance(
                raw, text,
                UtteranceIntent.ChitChat("عالی و آماده! بگو چیکار برات انجام بدم؟", "Ready to help! What do you need?"),
                95,
            )
        }
        if (Regex("اسمت چیست|اسمت چیه|تو کی هستی|خودتو معرفی کن|who are you").containsMatchIn(text)) {
            return ParsedUtterance(
                raw, text,
                UtteranceIntent.ChitChat("من نوا، دستیار صوتی فارسی و کاملاً آفلاین تو هستم.", "I'm Nava, your offline Persian voice assistant."),
                96,
            )
        }
        if (Regex("مرسی|ممنون|دمت گرم|تشکر|thanks|thank you").containsMatchIn(text) && text.length < 28) {
            return ParsedUtterance(
                raw, text,
                UtteranceIntent.ChitChat("خواهش می‌کنم! هر وقت کاری داشتی بگو.", "You're welcome!"),
                95,
            )
        }
        if (Regex("چی کارا بلدی|چه کارایی|قابلیت هات|راهنما|help|capabilities").containsMatchIn(text) && text.length < 36) {
            return ParsedUtterance(raw, text, UtteranceIntent.ShowCapabilities, 94)
        }

        // 1b. SOS Emergency (highest safety priority — skill ALWAYS confirms before sending/calling)
        if (Regex("حالت اضطراری|کمک اضطراری|تماس اضطراری|پیام اضطراری|اس او اس|emergency sos|\\bsos\\b").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.TriggerSos, 99)
        }

        // 2. Math & Discounts (e.g., "15 درصد تخفیف روی 4 میلیون")
        PersianMathEvaluator.tryEvaluate(text)?.let {
            return ParsedUtterance(raw, text, UtteranceIntent.Calculate(it), 98)
        }

        // 2b. Explicit Reminders & Notes — checked BEFORE Call/SMS/Timer
        Regex("یاد(?:\\s*ام|\\s*م)?\\s*(?:بنداز|بینداز|بیار)(?:\\s*که)?\\s+(.+)").find(text)?.let { m ->
            val body = m.groupValues[1].trim()
            val delayMin = Regex("(\\d+)\\s*دقیقه").find(text)?.groupValues?.get(1)?.toIntOrNull()
                ?: Regex("(\\d+)\\s*ساعت").find(text)?.groupValues?.get(1)?.toIntOrNull()?.times(60)
                ?: 60
            return ParsedUtterance(raw, text, UtteranceIntent.CreateReminder(body, delayMin), 98)
        }
        Regex("(?:یادداشت کن|یادداشت بساز|یه یادداشت|take a note|create note)[:\\s]*(.+)").find(text)?.let { m ->
            return ParsedUtterance(raw, text, UtteranceIntent.CreateNote(m.groupValues[1].trim()), 97)
        }

        // 2c. Bank & OTP SMS (BEFORE generic SMS reading!)
        if (Regex("کد تایید|کد تاییدی|کد ورود|رمز پویا|رمز یک بار مصرف|otp code|verification code|last otp").containsMatchIn(text)) {
            val copy = !Regex("بدون کپی|کپی نکن").containsMatchIn(text)
            return ParsedUtterance(raw, text, UtteranceIntent.ReadLatestOtp(copy), 98)
        }
        if (Regex("(?:اخرین|آخرین|جدیدترین)\\s+(?:پیامک|پیام|اس ام اس)\\s+بانکی|پیامک بانکی|پیام بانکی|بانکی من|last bank sms|latest bank message").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.ReadLatestBankSms, 98)
        }

        // 3. SMS Reading (unread + specific contact)
        Regex("(?:پیام های|پیامک های|اس ام اس های|پیام|پیامک|اس ام اس)\\s+(?:از\\s+)?(.+?)\\s+(?:را\\s+)?(?:بخوان|بخون|بخوانید|نشان بده)").find(text)?.let { m ->
            val sender = m.groupValues[1].replace(Regex("^(?:جدید|اخرین|آخرین|خوانده نشده|من)\\s*"), "").trim()
            if (sender.isNotEmpty() && !Regex("^(?:جدید|خوانده نشده|همه|پیام|پیامک|هامو|هام|هایم|امو|اخیر)$").matches(sender)) {
                return ParsedUtterance(raw, text, UtteranceIntent.ReadSmsFrom(sender), 97)
            }
        }
        if (Regex("پیام(?:\\s*هایم|\\s*هامو|\\s*های|\\s*ک)?\\s*(?:را\\s*)?(?:بخوان|بخون|بخوانید)|پیامک\\s*جدید|خوانده نشده|read\\s+(?:my\\s+)?sms|read\\s+messages").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.ReadUnreadSms, 97)
        }

        // 3b. Focus / Pomodoro Timer (BEFORE generic SetTimer/SetAlarm!)
        if (Regex("تمرکز|پومودورو|pomodoro|focus\\s*timer|deep\\s*work").containsMatchIn(text)) {
            val mins = Regex("(\\d+)\\s*(?:دقیقه|min|minutes)?").find(text)?.groupValues?.get(1)?.toIntOrNull()
                ?.coerceIn(1, 180) ?: 25
            return ParsedUtterance(raw, text, UtteranceIntent.StartFocusTimer(mins), 98)
        }

        // 3c. Calendar & Daily Tasks
        Regex("تیک\\s+(.+?)\\s+(?:را\\s+)?بزن|(.+?)\\s+(?:را\\s+)?(?:تیک بزن|انجام شد|تموم شد|تمام شد)|complete task\\s+(.+)").find(text)?.let { m ->
            val q = (m.groupValues[1].ifEmpty { m.groupValues[2] }.ifEmpty { m.groupValues[3] }).trim()
            if (q.isNotEmpty()) {
                return ParsedUtterance(raw, text, UtteranceIntent.CompleteTask(q), 97)
            }
        }
        Regex("(.+?)\\s+(?:را\\s+)?به\\s+(?:کار هایم|کارهایم|کارها|لیست کارها)\\s+(?:اضافه کن|بزار|بذار|بگذار)|(?:اضافه کن به کارها|کار جدید|add task)[:\\s]*(.+)").find(text)?.let { m ->
            val title = m.groupValues[1].ifEmpty { m.groupValues[2] }.trim()
            if (title.isNotEmpty()) {
                return ParsedUtterance(raw, text, UtteranceIntent.AddTask(title), 97)
            }
        }
        if (Regex("برنامه\\s+(?:امروز|فردا|پس فردا)|کار های\\s+(?:امروز|فردا)|today schedule|my schedule").containsMatchIn(text) &&
            !Regex("ساعت\\s*\\d").containsMatchIn(text)
        ) {
            val dayOffset = when {
                text.contains("پس فردا") -> 2
                text.contains("فردا") -> 1
                else -> 0
            }
            return ParsedUtterance(raw, text, UtteranceIntent.ShowSchedule(dayOffset), 96)
        }
        if (Regex("(?:فردا|پس فردا|امروز)\\s+ساعت\\s*\\d").containsMatchIn(text) &&
            !Regex("بیدار|الارم|آلارم|alarm").containsMatchIn(text)
        ) {
            val dayOffset = when {
                text.contains("پس فردا") -> 2
                text.contains("فردا") -> 1
                else -> 0
            }
            val hm = Regex("ساعت\\s*(\\d{1,2})(?::(\\d{2}))?").find(text)
            var hour = (hm?.groupValues?.get(1)?.toIntOrNull() ?: 9).coerceIn(0, 23)
            var minute = (hm?.groupValues?.get(2)?.toIntOrNull() ?: 0).coerceIn(0, 59)
            if (text.contains("و نیم")) minute = 30
            else if (text.contains("و ربع")) minute = 15
            if (Regex("عصر|شب|بعدازظهر|بعد از ظهر|pm").containsMatchIn(text) && hour < 12) hour += 12
            if (!Regex("صبح|am").containsMatchIn(text) && hour in 1..6) hour += 12 // "ساعت ۴ جلسه" defaults to 16:00 naturally
            val displayText = PersianNormalizer.prepareForNlu(raw, preserveAlefMadda = true)
            val title = displayText
                .replace(Regex("(?:فردا|پس فردا|امروز|ساعت\\s*\\d{1,2}(?::\\d{2})?|و نیم|و ربع|عصر|شب|صبح|بعدازظهر|بعد از ظهر|بذار|بگذار|ثبت کن|توی تقویم|در تقویم|تقویم|را)"), " ")
                .replace(Regex("\\s+"), " ").trim()
                .ifBlank { "رویداد" }
            val openSys = text.contains("تقویم")
            return ParsedUtterance(raw, text, UtteranceIntent.AddCalendarEvent(title, dayOffset, hour, minute, openSys), 97)
        }

        // 4. Relative alarm/timer ("بیست دقیقه دیگه بیدارم کن", "تایمر 5 دقیقه")
        Regex("(\\d+)\\s*(ثانیه|دقیقه|ساعت)\\s*(?:دیگر|دیگه|بعد)?\\s*(?:بیدار(?:\\s*ام)?\\s*کن|زنگ بزن|یادم بیار|تایمر)").find(text)?.let { m ->
            val amount = m.groupValues[1].toIntOrNull() ?: 5
            val unit = m.groupValues[2]
            val secs = when (unit) {
                "ثانیه" -> amount
                "ساعت" -> amount * 3600
                else -> amount * 60
            }
            return ParsedUtterance(raw, text, UtteranceIntent.SetTimer(secs.coerceAtLeast(1)), 97)
        }
        Regex("تایمر\\s*(\\d+)\\s*(ثانیه|دقیقه|ساعت)|timer\\s*(\\d+)\\s*(s|sec|seconds|m|min|minutes|h|hr|hours)").find(text)?.let { m ->
            val amount = (m.groupValues[1].ifEmpty { m.groupValues[3] }).toIntOrNull() ?: 5
            val unit = m.groupValues[2].ifEmpty { m.groupValues[4] }
            val secs = when {
                unit.startsWith("ث") || unit.startsWith("s") -> amount
                unit.startsWith("سا") || unit.startsWith("h") -> amount * 3600
                else -> amount * 60
            }
            return ParsedUtterance(raw, text, UtteranceIntent.SetTimer(secs.coerceAtLeast(1)), 97)
        }

        // 5. Clock Alarm ("ساعت 7 و نیم بیدارم کن", "آلارم 6:30")
        if (Regex("الارم|آلارم|زنگ ساعت|زنگ بیدارباش|بیدار(?:\\s*ام)?\\s*کن|alarm").containsMatchIn(text)) {
            if (Regex("نشان بده|لیست|show alarms").containsMatchIn(text)) {
                return ParsedUtterance(raw, text, UtteranceIntent.ShowAlarms, 96)
            }
            val hm = Regex("(?:ساعت\\s*)?(\\d{1,2})(?::(\\d{2}))?").find(text)
            var hour = (hm?.groupValues?.get(1)?.toIntOrNull() ?: 8).coerceIn(0, 23)
            var minute = (hm?.groupValues?.get(2)?.toIntOrNull() ?: 0).coerceIn(0, 59)
            when {
                text.contains("و نیم") -> minute = 30
                text.contains("ربع به") -> {
                    hour = if (hour == 0) 23 else hour - 1
                    minute = 45
                }
                text.contains("و ربع") -> minute = 15
            }
            if (Regex("عصر|شب|بعدازظهر|بعد از ظهر|pm").containsMatchIn(text) && hour < 12) hour += 12
            if (Regex("صبح|am").containsMatchIn(text) && hour == 12) hour = 0
            return ParsedUtterance(raw, text, UtteranceIntent.SetAlarm(hour, minute), 96)
        }

        // 6. Messengers (Telegram, WhatsApp, Eitaa, Bale, Rubika, Soroush, Shad, Gap)
        val matchedMessenger = MESSENGERS.firstOrNull { it.second.containsMatchIn(text) }?.first
        if (matchedMessenger != null && Regex("پیام|بگو|بفرست|بنویس|send|message").containsMatchIn(text)) {
            val cleaned = text
                .replace(Regex("(?<![\\p{L}\\p{N}])(?:تو|در|داخل|از طریق|با|تلگرام|واتساپ|ایتا|بله|روبیکا|سروش|شاد|گپ|telegram|whatsapp|eitaa|bale|rubika|soroush|shad|gap)(?![\\p{L}\\p{N}])"), " ")
                .replace(Regex("\\s+"), " ").trim()
            val m = Regex("به\\s+(.+?)\\s+(?:پیام بده|پیام بفرست|پیام|بگو|بنویس)(?:\\s+که)?\\s*(.*)$").find(cleaned)
            return ParsedUtterance(
                raw, text,
                UtteranceIntent.SendMessengerMessage(
                    appKey = matchedMessenger,
                    recipient = m?.groupValues?.get(1)?.trim().orEmpty(),
                    body = m?.groupValues?.get(2)?.trim().orEmpty(),
                ),
                96,
            )
        }

        // 7. SMS Send (checked BEFORE CallContact)
        if (Regex("پیامک|اس ام اس|پیام بده|پیام بفرست|send sms|text ").containsMatchIn(text)) {
            val m = Regex("به\\s+(.+?)\\s+(?:پیامک بده|پیامک بفرست|اس ام اس بده|پیام بده|پیام بفرست|پیامک|اس ام اس|پیام|بگو)(?:\\s+که)?\\s*(.*)$").find(text)
            if (m != null) {
                return ParsedUtterance(
                    raw, text,
                    UtteranceIntent.SendSms(m.groupValues[1].trim(), m.groupValues[2].trim()),
                    96,
                )
            }
            val en = Regex("(?:send sms to|text)\\s+([\\p{L}0-9 +]+?)\\s+(?:saying\\s+)?(.+)$").find(text)
            if (en != null) {
                return ParsedUtterance(
                    raw, text,
                    UtteranceIntent.SendSms(en.groupValues[1].trim(), en.groupValues[2].trim()),
                    96,
                )
            }
        }

        // 8. Calling
        if (Regex("زنگ بزن(?:م|ید)?|بزنگ(?:م|ید)?|تماس بگیر(?:م|ید)?|تماس با|یه زنگ|شماره .+ بگیر|^call\\s+").containsMatchIn(text)) {
            val m = Regex("(?:(?:به\\s+)?(.+?)\\s+(?:زنگ بزنم|زنگ بزن|بزنگم|تماس بگیرم|تماس بگیر)|(?:زنگ بزن(?:\\s+به)?|بزنگ(?:\\s+به)?|تماس بگیر(?:\\s+با)?|تماس با|یه زنگ(?:\\s+به)?|شماره|call)\\s+(.+?)(?:\\s+زنگ بزن|\\s+تماس بگیر|\\s+را بگیر|\\s+بگیر|\\s+بزن)?$)").find(text)
            val target = (m?.groupValues?.get(1).orEmpty().ifEmpty { m?.groupValues?.get(2).orEmpty() })
                .replace(Regex("^(?:می خواهم|میخوام|لطفا|میشه)\\s+"), "")
                .replace(Regex("^به\\s+"), "")
                .trim()
            val digits = target.replace(" ", "").replace("-", "")
            if (target.isNotEmpty()) {
                return ParsedUtterance(
                    raw, text,
                    UtteranceIntent.CallContact(target, digits.takeIf { PHONE_RX.matches(it) }),
                    96,
                )
            }
        }

        // 9. Navigation & Nearest POI (Neshan, Balad, Google Maps, Waze)
        val explicitNav = when {
            Regex("نشان|neshan").containsMatchIn(text) -> NavigatorApp.NESHAN
            Regex("بلد|balad").containsMatchIn(text) -> NavigatorApp.BALAD
            Regex("ویز|waze").containsMatchIn(text) -> NavigatorApp.WAZE
            Regex("گوگل مپس|google maps").containsMatchIn(text) -> NavigatorApp.GOOGLE_MAPS
            else -> null
        }
        if (Regex("نزدیک\\s*ترین|نزدیکترین|nearest").containsMatchIn(text)) {
            val poi = text
                .replace(Regex("نزدیک\\s*ترین|نزدیکترین|کجاست|را نشان بده|نشان بده|ببر|منو ببر|مسیر|پیدا کن|nearest|find"), " ")
                .replace(Regex("\\s+"), " ").trim()
            if (poi.isNotEmpty()) {
                return ParsedUtterance(raw, text, UtteranceIntent.Navigate(poi, explicitNav, isPoiSearch = true), 97)
            }
        }
        if (explicitNav != null && Regex("ببر|برو|مسیر|مسیریابی|navigate|route").containsMatchIn(text) ||
            Regex("منو ببر|مرا ببر|مسیریابی|مسیر به|navigate to|directions to").containsMatchIn(text)
        ) {
            val displayText = PersianNormalizer.prepareForNlu(raw, preserveAlefMadda = true)
            val dest = displayText
                .replace(Regex("(?<![\\p{L}\\p{N}])(?:با|در|تو|نشان|بلد|ویز|گوگل مپس|نقشه|neshan|balad|waze|google maps|منو ببر|مرا ببر|مسیریابی کن|مسیریابی|مسیر به|برو به|برو|ببر به|ببر|navigate to|directions to|route to)(?![\\p{L}\\p{N}])"), " ")
                .replace(Regex("\\s+"), " ").trim()
            if (dest.isNotEmpty()) {
                return ParsedUtterance(raw, text, UtteranceIntent.Navigate(dest, explicitNav, isPoiSearch = false), 96)
            }
        }

        // 10. Music Play Search & Transport Controls
        if (Regex("اهنگ بعدی|آهنگ بعدی|ترک بعدی|موزیک بعدی|بعدی را بزن|next song|next track").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.MediaControl("next"), 97)
        }
        if (Regex("اهنگ قبلی|آهنگ قبلی|ترک قبلی|موزیک قبلی|قبلی را بزن|previous song|prev track").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.MediaControl("previous"), 97)
        }
        if (Regex("پاز کن|متوقف کن|توقف موزیک|اهنگ را نگه دار|موزیک را قطع کن|pause music|pause").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.MediaControl("pause"), 97)
        }
        if (Regex("^(?:ادامه بده|ادامه پخش|پخش کن|پلی کن|play|resume)$").matches(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.MediaControl("play"), 97)
        }
        Regex("(?:اهنگ|آهنگ|موزیک|ترک|song|music|play)\\s+(.+?)(?:\\s+(?:بذار|پخش کن|پلی کن|بگذار|را پخش کن))?$").find(text)?.let { m ->
            val q = m.groupValues[1]
                .replace(Regex("(?<![\\p{L}\\p{N}])(?:بذار|پخش کن|پلی کن|بگذار|بزار|را|یک|یه)(?![\\p{L}\\p{N}])"), " ")
                .replace(Regex("\\s+"), " ").trim()
            if (q.length >= 2 && !Regex("^(?:بعدی|قبلی|قطع|توقف|پاز)$").matches(q)) {
                return ParsedUtterance(raw, text, UtteranceIntent.PlayMusicSearch(q), 96)
            }
        }

        // 12. Device Utilities
        if (Regex("چراغ قوه|فلاش|flashlight|torch").containsMatchIn(text)) {
            val enabled = when {
                Regex("روشن|turn on").containsMatchIn(text) -> true
                Regex("خاموش|turn off").containsMatchIn(text) -> false
                else -> null
            }
            return ParsedUtterance(raw, text, UtteranceIntent.Flashlight(enabled), 96)
        }
        if (Regex("سایلنت|حالت سکوت|silent").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.RingerMode("silent"), 96)
        }
        if (Regex("ویبره|vibrate").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.RingerMode("vibrate"), 96)
        }
        if (Regex("صدا|ولوم|volume").containsMatchIn(text)) {
            val pct = Regex("(\\d{1,3})").find(text)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 100)
            val action = when {
                pct != null -> "set"
                Regex("زیاد|بلند|بالا|بیشتر|up|louder").containsMatchIn(text) -> "up"
                Regex("کم|پایین|کمتر|اروم|آروم|down|quieter").containsMatchIn(text) -> "down"
                Regex("قطع|میوت|mute").containsMatchIn(text) -> "mute"
                else -> "up"
            }
            return ParsedUtterance(raw, text, UtteranceIntent.Volume(action, pct), 96)
        }
        if (Regex("باتری|شارژ گوشی|چقدر شارژ|battery").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.BatteryStatus, 96)
        }
        if (Regex("ساعت چنده|الان ساعت|تاریخ امروز|امروز چندمه|چند شنبه|what time|today date").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.TimeAndDate, 96)
        }
        if (Regex("وای فای|wifi").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.OpenSystemPanel("wifi"), 95)
        }
        if (Regex("بلوتوث|bluetooth").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.OpenSystemPanel("bluetooth"), 95)
        }
        if (Regex("تنظیمات گوشی|تنظیمات سیستم|open settings").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.OpenSystemPanel("settings"), 95)
        }

        // 13. Accessibility Optional Actions
        if (Regex("اسکرین شات|از صفحه عکس بگیر|screenshot").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.AccessibilityAction("screenshot"), 95)
        }
        if (Regex("متن صفحه را بخون|روی صفحه چیه|read screen").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.AccessibilityAction("read_screen"), 95)
        }
        if (Regex("برگرد عقب|دکمه برگشت").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.AccessibilityAction("back"), 95)
        }

        // 14. Web Search / YouTube
        if (Regex("سرچ کن|بگرد دنبال|جستجو کن|search for").containsMatchIn(text)) {
            val yt = Regex("یوتیوب|youtube").containsMatchIn(text)
            val q = text
                .replace(Regex("(?<![\\p{L}\\p{N}])(?:تو|در|یوتیوب|گوگل|سرچ کن|بگرد دنبال|جستجو کن|search for|youtube|google)(?![\\p{L}\\p{N}])"), " ")
                .replace(Regex("\\s+"), " ").trim()
            if (q.isNotEmpty()) {
                return ParsedUtterance(raw, text, UtteranceIntent.WebSearch(q, yt), 94)
            }
        }

        // 15. Explicit App Launch ("باز کن", "اجرا کن", "برو تو", "open ...")
        if (Regex("باز کن|باز نمایید|اجرا کن|برو تو|open ").containsMatchIn(text)) {
            val appQuery = text
                .replace(Regex("(?<![\\p{L}\\p{N}])(?:اپلیکیشن|اپ|برنامه|را|باز کن|باز نمایید|اجرا کن|برو تو|open)(?![\\p{L}\\p{N}])"), " ")
                .replace(Regex("\\s+"), " ").trim()
            if (appQuery.length >= 2) {
                return ParsedUtterance(raw, text, UtteranceIntent.LaunchApp(appQuery), 94)
            }
        }

        // 16. VERB-LESS App Launch ("اسپاتیفای", "تلگرام", "اینستا", "پلد" -> "بلد")
        AppMatcher.isKnownAliasExact(text)?.let { alias ->
            return ParsedUtterance(raw, text, UtteranceIntent.LaunchApp(alias), 90)
        }

        return ParsedUtterance(raw, text, UtteranceIntent.Unknown(raw), 10)
    }

    private fun parseOrdinalChoice(text: String): Int? = when {
        Regex("^(?:اولی|اول|یکمی|1|شماره 1|first)$").matches(text) -> 0
        Regex("^(?:دومی|دوم|2|شماره 2|second)$").matches(text) -> 1
        Regex("^(?:سومی|سوم|3|شماره 3|third)$").matches(text) -> 2
        Regex("^(?:چهارمی|چهارم|4|شماره 4|fourth)$").matches(text) -> 3
        else -> null
    }
}
