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

    // Calling (with single-shot carrier filter!)
    data class CallContact(
        val query: String,
        val directNumber: String? = null,
        val carrierFilter: String? = null,
    ) : UtteranceIntent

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

    // Knowledge, Weather, Crypto & Site Search (online-when-connected, polite offline fallback)
    data class KnowledgeQuery(val topic: String) : UtteranceIntent
    data object ReadMore : UtteranceIntent
    data class WeatherQuery(val city: String? = null, val dayOffset: Int = 0) : UtteranceIntent
    data class SetDefaultWeatherCity(val city: String) : UtteranceIntent
    data class CryptoPrice(val symbol: String) : UtteranceIntent
    data class SiteSearch(val siteKey: String, val query: String) : UtteranceIntent
    data class OpenWebsite(val url: String, val label: String) : UtteranceIntent

    // Zero-OAuth Email / Gmail Notifications
    data class ReadEmails(val appFilter: String? = null) : UtteranceIntent

    // Battery & Charging Reminders + In-App Voice Settings Control
    data class SetBatteryReminder(val enabled: Boolean, val thresholdPercent: Int? = null, val isLowBattery: Boolean = false) : UtteranceIntent
    data class ChangeNavaSetting(val setting: String, val boolValue: Boolean? = null, val stringValue: String? = null) : UtteranceIntent
    data class OpenNavaScreen(val screen: String) : UtteranceIntent

    // Routines & Personal Memory
    data class SaveMemory(val topic: String, val content: String) : UtteranceIntent
    data class RecallMemory(val query: String) : UtteranceIntent
    data class RunRoutine(val routineId: String) : UtteranceIntent

    // Voice Finance (Room-backed headless skill)
    data class FinanceLog(val amountToman: Long, val isIncome: Boolean, val categoryFa: String, val note: String) : UtteranceIntent
    data object FinanceSummary : UtteranceIntent
    data class FinanceSplit(val totalToman: Long, val peopleCount: Int) : UtteranceIntent

    // Device utilities
    data class Flashlight(val enabled: Boolean?) : UtteranceIntent
    data class Volume(val action: String, val percent: Int? = null) : UtteranceIntent
    data class Brightness(val action: String, val percent: Int? = null) : UtteranceIntent
    data class RingerMode(val mode: String) : UtteranceIntent
    data object BatteryStatus : UtteranceIntent
    data object TimeAndDate : UtteranceIntent
    data class Calculate(val result: PersianMathEvaluator.MathResult) : UtteranceIntent
    data class ScientificCalc(val result: ScientificMathEvaluator.EvalResult) : UtteranceIntent
    data class UnitConvert(val result: ScientificMathEvaluator.EvalResult) : UtteranceIntent
    data class OpenSystemPanel(val panel: String) : UtteranceIntent
    data class ReadNotifications(val limit: Int = 5) : UtteranceIntent
    data object ClearNotifications : UtteranceIntent
    data class ClipboardAction(val action: String, val text: String = "") : UtteranceIntent
    data class SaveContact(val name: String, val phone: String) : UtteranceIntent
    data object ExportBackup : UtteranceIntent
    data class WebSearch(val query: String, val youtube: Boolean = false) : UtteranceIntent
    data class ChitChat(val replyFa: String, val replyEn: String) : UtteranceIntent
    data object ShowCapabilities : UtteranceIntent

    // Optional Layer 3 Accessibility / UI Macro
    data class AccessibilityAction(val kind: String, val arg: String = "") : UtteranceIntent
    data class UiMacro(val macroName: String, val query: String = "") : UtteranceIntent

    // Multi-turn clarification follow-ups & semantic disambiguation
    data class FollowUpChoice(val index: Int? = null, val text: String) : UtteranceIntent
    data class ClarifyIntent(val match: SemanticIntentMatch) : UtteranceIntent

    data class Unknown(val raw: String) : UtteranceIntent
}

data class ParsedUtterance(
    val raw: String,
    val prepared: String,
    val intent: UtteranceIntent,
    val confidence: Int,
)

/**
 * Pure-Kotlin Unicode-safe conceptual Persian & English intent parser.
 * Zero ASCII \\b on Persian tokens. Combines normalizer, ontology, slot extractor,
 * and priority rule parsing; SkillRegistry layers DialogStateManager + SemanticPrototypeRouter on top.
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

        // 0. Quick ordinal / universal follow-up replies ("اولی رو بگیر", "خط دومی", "همه رو بخون", "بیشتر بگو")
        parseOrdinalChoice(text)?.let {
            return ParsedUtterance(raw, text, UtteranceIntent.FollowUpChoice(it, text), 88)
        }
        if (Regex("^(?:همه\\s*(?:را\\s*)?(?:بخون|بخوان)|همش\\s*(?:را\\s*)?(?:بخون|بخوان)|read all)$").matches(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.FollowUpChoice(null, "ALL"), 90)
        }
        if (Regex("^(?:بیشتر بگو|ادامه بده|ادامه‌اش|کاملش|کاملشو بخون|کاملش را بخون|read more)$").matches(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.ReadMore, 90)
        }

        // 1. Voice Routines (checked BEFORE chit-chat so "شب بخیر" triggers the real routine!)
        when {
            Regex("^(?:شب بخیر|good night|sleep mode|حالت خواب)$").containsMatchIn(text) ->
                return ParsedUtterance(raw, text, UtteranceIntent.RunRoutine("good_night"), 97)
            Regex("حالت رانندگی|driving mode|روتین رانندگی").containsMatchIn(text) ->
                return ParsedUtterance(raw, text, UtteranceIntent.RunRoutine("driving"), 97)
            Regex("حالت مطالعه|روتین مطالعه|study mode").containsMatchIn(text) ->
                return ParsedUtterance(raw, text, UtteranceIntent.RunRoutine("study"), 97)
        }

        // 1b. Chit-chat & capabilities
        if (Regex("^(?:سلام|درود|hi|hello|hey|صبح بخیر|عصر بخیر)(?:\\s|$)").containsMatchIn(text) && text.length < 28) {
            return ParsedUtterance(
                raw, text,
                UtteranceIntent.ChitChat("سلام! من نوا هستم. چطور می‌تونم کمکت کنم؟", "Hi! I'm Nava. How can I help?"),
                96,
            )
        }
        if (Regex("حالت چطور|خوبی|چه خبر|how are you").containsMatchIn(text) && text.length < 30) {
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

        // 1c. SOS Emergency (highest safety priority — skill ALWAYS confirms before sending/calling)
        if (Regex("حالت اضطراری|کمک اضطراری|تماس اضطراری|پیام اضطراری|اس او اس|emergency sos|(?<![\\p{L}\\p{N}])sos(?![\\p{L}\\p{N}])").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.TriggerSos, 99)
        }

        // 2. Finance Split (دنگ), Summary & Expense/Income Logging (BEFORE generic math!)
        if (Regex("دنگ|تقسیم هزینه|split bill").containsMatchIn(text)) {
            val people = Regex("(\\d+)\\s*نفر").find(text)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(2, 100)
            val amtRaw = text.replace(Regex("\\d+\\s*نفر"), " ")
            val amount = PersianSlotExtractor.parseCompoundPersianAmount(amtRaw)
            if (people != null && amount != null && amount.value > 0) {
                val toman = normalizeConversationalToman(amount)
                return ParsedUtterance(raw, text, UtteranceIntent.FinanceSplit(toman, people), 98)
            }
        }
        if (Regex("جمع خرج|چقدر خرج|خرج این ماه|هزینه این ماه|گزارش مالی|spending summary").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.FinanceSummary, 97)
        }
        if (Regex("خرج(?:\\s+[\\p{L}\\s]{0,25})?\\s+کردم|هزینه(?:\\s+[\\p{L}\\s]{0,25})?\\s+ثبت|پول(?:\\s+[\\p{L}\\s]{0,20})?\\s+دادم|پرداخت\\s+کردم|درامد|درآمد|حقوق(?:\\s+[\\p{L}\\s]{0,20})?\\s+گرفتم|واریز\\s+شد").containsMatchIn(text)) {
            val isIncome = Regex("درامد|درآمد|حقوق|واریز شد").containsMatchIn(text)
            val amount = PersianSlotExtractor.parseCompoundPersianAmount(raw)
            if (amount != null && amount.value > 0) {
                val toman = normalizeConversationalToman(amount)
                val cat = detectFinanceCategory(text, isIncome)
                val note = PersianNormalizer.prepareForNlu(raw, preserveAlefMadda = true)
                    .replace(Regex("(?:\\d+(?:\\.\\d+)?|میلیون|میلیارد|هزار|تومان|تومن|ریال|خرج کردم|خرج|کردم|هزینه ثبت کن|هزینه|ثبت کن|ثبت|پول دادم|پرداخت کردم|درآمد داشتم|درآمد|حقوق گرفتم|واریز شد|بابت|برای|روی|و|را)"), " ")
                    .replace(Regex("\\s+"), " ").trim().ifBlank { cat }
                return ParsedUtterance(raw, text, UtteranceIntent.FinanceLog(toman, isIncome, cat, note), 97)
            }
        }

        // 2b. Unit conversion, Scientific math & Discount/Chained-Percent/Arithmetic (passes RAW input!)
        ScientificMathEvaluator.tryUnitConvert(raw)?.let {
            return ParsedUtterance(raw, text, UtteranceIntent.UnitConvert(it), 98)
        }
        ScientificMathEvaluator.tryScientificMath(raw)?.let {
            return ParsedUtterance(raw, text, UtteranceIntent.ScientificCalc(it), 98)
        }
        PersianMathEvaluator.tryEvaluate(raw)?.let {
            return ParsedUtterance(raw, text, UtteranceIntent.Calculate(it), 98)
        }

        // 2c. Personal Memory Save & Recall
        Regex("(?:یادت باشه|ذخیره کن|حفظ کن|خاطرت باشه)\\s*(?:که)?\\s+(.+)").find(text)?.let { m ->
            val content = PersianNormalizer.prepareForNlu(raw, preserveAlefMadda = true)
                .replace(Regex("^(?:یادت باشه|ذخیره کن|حفظ کن|خاطرت باشه)\\s*(?:که)?\\s*"), "")
                .trim()
            val topic = content.split(' ').take(3).joinToString(" ").ifBlank { "حافظه" }
            if (content.length >= 2) {
                return ParsedUtterance(raw, text, UtteranceIntent.SaveMemory(topic, content), 97)
            }
        }
        Regex("چی\\s+درباره\\s+(.+?)\\s+(?:به من|بهم|بهت)?\\s*(?:گفتم|ذخیره کردم)|درباره\\s+(.+?)\\s+یادت\\s+هست").find(text)?.let { m ->
            val q = (m.groupValues[1].ifEmpty { m.groupValues[2] }).trim()
            if (q.isNotEmpty()) {
                return ParsedUtterance(raw, text, UtteranceIntent.RecallMemory(q), 97)
            }
        }

        // 2d. Explicit Reminders & Notes
        Regex("یاد(?:\\s*ام|\\s*م)?\\s*(?:بنداز|بینداز|بیار)(?:\\s*که)?\\s+(.+)").find(text)?.let { m ->
            val body = m.groupValues[1].trim()
            val slot = PersianSlotExtractor.extractFlexibleDateTime(raw)
            val delayMin = when {
                slot?.isRelativeDelay == true -> slot.relativeDelayMinutes
                Regex("(\\d+)\\s*دقیقه").containsMatchIn(text) -> Regex("(\\d+)\\s*دقیقه").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 60
                Regex("(\\d+)\\s*ساعت").containsMatchIn(text) -> (Regex("(\\d+)\\s*ساعت").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 1) * 60
                else -> 60
            }
            return ParsedUtterance(raw, text, UtteranceIntent.CreateReminder(body, delayMin.coerceAtLeast(1)), 98)
        }
        Regex("(?:یادداشت کن|یادداشت بساز|یه یادداشت|take a note|create note)[:\\s]*(.+)").find(text)?.let { m ->
            return ParsedUtterance(raw, text, UtteranceIntent.CreateNote(m.groupValues[1].trim()), 97)
        }

        // 2e. Backup export trigger
        if (Regex("بکاپ|پشتیبان گیری|پشتیبان بگیر|export backup").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.ExportBackup, 96)
        }

        // 2f. Save Contact
        Regex("(?:مخاطب جدید|ذخیره شماره|شماره\\s+(.+?)\\s+(?:را\\s+)?ذخیره کن|save contact)").find(text)?.let {
            val phone = Regex("(\\+?\\d[\\d\\s-]{6,14})").find(text)?.groupValues?.get(1)?.filter { c -> c.isDigit() || c == '+' }.orEmpty()
            val name = PersianNormalizer.prepareForNlu(raw, preserveAlefMadda = true)
                .replace(Regex("مخاطب جدید|ذخیره شماره|شماره|ذخیره کن|به اسم|با نام|را|\\+?\\d[\\d\\s-]{6,14}"), " ")
                .replace(Regex("\\s+"), " ").trim()
            return ParsedUtterance(raw, text, UtteranceIntent.SaveContact(name, phone), 96)
        }

        // 2g. Bank & OTP SMS (BEFORE generic SMS reading!)
        if (Regex("کد تایید|کد تاییدی|کد ورود|رمز پویا|رمز یک بار مصرف|otp code|verification code|last otp").containsMatchIn(text)) {
            val copy = !Regex("بدون کپی|کپی نکن").containsMatchIn(text)
            return ParsedUtterance(raw, text, UtteranceIntent.ReadLatestOtp(copy), 98)
        }
        if (Regex("(?:اخرین|آخرین|جدیدترین)\\s+(?:پیامک|پیام|اس ام اس)\\s+بانکی|پیامک بانکی|پیام بانکی|بانکی من|last bank sms|latest bank message").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.ReadLatestBankSms, 98)
        }

        // 2h. Notifications & Clipboard
        if (Regex("اعلان|نوتیف|نوتیفیکیشن|notifications").containsMatchIn(text)) {
            return if (Regex("پاک|حذف|clear").containsMatchIn(text)) {
                ParsedUtterance(raw, text, UtteranceIntent.ClearNotifications, 96)
            } else {
                ParsedUtterance(raw, text, UtteranceIntent.ReadNotifications(5), 96)
            }
        }
        if (Regex("کلیپ بورد|کلیپبورد|متن کپی شده|clipboard").containsMatchIn(text)) {
            val copyMatch = Regex("(?:کپی کن|توی کلیپ بورد بذار)\\s+(.+)").find(text)
            return if (copyMatch != null) {
                ParsedUtterance(raw, text, UtteranceIntent.ClipboardAction("copy", copyMatch.groupValues[1].trim()), 96)
            } else {
                ParsedUtterance(raw, text, UtteranceIntent.ClipboardAction("read"), 96)
            }
        }

        // 2i. In-App Voice Settings Control & Nava Screens (BEFORE generic app launch & weather!)
        if (Regex("پاسخ صوتی|جواب صوتی|صدای نوا|voice repl").containsMatchIn(text)) {
            val enable = when {
                Regex("خاموش|قطع|ساکت|ببند|غیرفعال|disable|off|mute").containsMatchIn(text) -> false
                Regex("روشن|فعال|بذار|enable|on").containsMatchIn(text) -> true
                else -> null
            }
            if (enable != null) {
                return ParsedUtterance(raw, text, UtteranceIntent.ChangeNavaSetting("voice_replies", boolValue = enable), 98)
            }
        }
        if (Regex("^(?:ساکت شو|ساکت باش|خفه شو|هیس|be quiet|silence)$").matches(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.ChangeNavaSetting("voice_replies", boolValue = false), 98)
        }
        if (Regex("گوش دادن خودکار|گوش دادن مجدد|auto relisten").containsMatchIn(text)) {
            val enable = when {
                Regex("خاموش|غیرفعال|قطع|disable|off").containsMatchIn(text) -> false
                Regex("روشن|فعال|enable|on").containsMatchIn(text) -> true
                else -> null
            }
            if (enable != null) {
                return ParsedUtterance(raw, text, UtteranceIntent.ChangeNavaSetting("auto_relisten", boolValue = enable), 98)
            }
        }
        if (Regex("مسیریاب\\s*(?:پیش\\s*فرض|اصلی)|نقشه\\s*پیش\\s*فرض|default navigator").containsMatchIn(text)) {
            val navId = when {
                Regex("نشان|neshan").containsMatchIn(text) -> "neshan"
                Regex("بلد|balad").containsMatchIn(text) -> "balad"
                Regex("گوگل مپس|گوگل مپ|maps").containsMatchIn(text) -> "maps"
                Regex("ویز|waze").containsMatchIn(text) -> "waze"
                Regex("خودکار|auto").containsMatchIn(text) -> "auto"
                else -> null
            }
            if (navId != null) {
                return ParsedUtterance(raw, text, UtteranceIntent.ChangeNavaSetting("navigator", stringValue = navId), 98)
            }
        }
        if (Regex("تنظیمات\\s+نوا|تنظیمات\\s+برنامه|open nava settings").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.OpenNavaScreen("settings"), 98)
        }
        if (Regex("صفحه\\s+صدا(?:ها)?\\s*(?:و\\s*مدل\\s*(?:ها)?)?|مدل\\s*های\\s*آفلاین|مدل\\s*های\\s*صوتی|صفحه\\s+مدل|مدیریت\\s+صدا|open models").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.OpenNavaScreen("models"), 98)
        }

        // 2j. Zero-OAuth Email / Gmail Notifications
        if (Regex("ایمیل|جیمیل|gmail|email|اوت لوک|outlook").containsMatchIn(text) &&
            Regex("جدید|دارم|بخون|بخوان|اخرین|آخرین|چیه|چیست|نشان بده|چک کن|بررسی|read|check|latest|new").containsMatchIn(text)
        ) {
            val filter = if (Regex("جیمیل|gmail").containsMatchIn(text)) "gmail" else null
            return ParsedUtterance(raw, text, UtteranceIntent.ReadEmails(filter), 98)
        }

        // 2k. Battery Charging Reminders (BEFORE generic BatteryStatus!)
        if (Regex("یاداور\\s+شارژ|یادآور\\s+شارژ|هشدار\\s+شارژ|هشدار\\s+باتری|یاداور\\s+باتری|یادآور\\s+باتری|charging reminder|battery reminder").containsMatchIn(text)) {
            val isLow = Regex("کم|ضعیف|پانزده|15|low").containsMatchIn(text)
            val threshold = Regex("(\\d{2,3})").find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 50..100 }
            val enabled = !Regex("خاموش|غیرفعال|قطع|ببند|off|disable").containsMatchIn(text)
            return ParsedUtterance(raw, text, UtteranceIntent.SetBatteryReminder(enabled, threshold, isLow), 98)
        }

        // 2l. Save Default Weather City ("شهر من تهرانه", "من تو شیرازم", "شهر پیش‌فرضم رو بذار مشهد")
        Regex("(?:شهر\\s+پیش\\s*فرض(?:م|من)?\\s*(?:را\\s*)?(?:بذار|بگذار|تنظیم کن|بکن)|شهر\\s+من|من\\s+(?:تو|توی|در)\\s+شهر)\\s+([\\p{L}\\s]{2,24})").find(text)?.let { m ->
            val rawCity = m.groupValues[1]
                .replace(Regex("(?<![\\p{L}\\p{N}])(?:است|هست|باشه|هستم|می باشم|می مونم|زندگی می کنم)(?![\\p{L}\\p{N}])"), "")
                .trim()
            val city = if (rawCity != "ارومیه" && rawCity.endsWith("ه") && rawCity.length >= 4 && rawCity[rawCity.length - 2] != 'ی') {
                rawCity.dropLast(1)
            } else {
                rawCity.replace(Regex("(?<=\\p{L}{3})ام$"), "")
            }.trim()
            if (city.length >= 2) {
                return ParsedUtterance(raw, text, UtteranceIntent.SetDefaultWeatherCity(city), 98)
            }
        }
        Regex("^من\\s+(?:تو|توی|در)\\s+([\\p{L}]{2,18})(?:ام|م|هستم)$").find(text)?.let { m ->
            val city = m.groupValues[1].trim()
            if (city.length >= 2) {
                return ParsedUtterance(raw, text, UtteranceIntent.SetDefaultWeatherCity(city), 97)
            }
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

        // 3c. Calendar & Daily Tasks (order-independent date/time!)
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
        if (!Regex("بیدار|الارم|آلارم|alarm|تایمر|timer").containsMatchIn(text) &&
            Regex("جلسه|قرار|رویداد|تقویم").containsMatchIn(text) ||
            (!Regex("بیدار|الارم|آلارم|alarm|تایمر|timer|ساعت چنده|الان ساعت").containsMatchIn(text) &&
                Regex("(?:فردا|پس فردا|امروز)").containsMatchIn(text) &&
                Regex("ساعت\\s*\\d|\\d{1,2}:\\d{2}").containsMatchIn(text))
        ) {
            PersianSlotExtractor.extractFlexibleDateTime(raw)?.let { slot ->
                val title = slot.cleanedTitleSource.ifBlank { "رویداد" }
                val openSys = text.contains("تقویم")
                return ParsedUtterance(raw, text, UtteranceIntent.AddCalendarEvent(title, slot.dayOffset, slot.hour, slot.minute, openSys), 97)
            }
        }

        // 4. Relative alarm/timer ("بیست دقیقه دیگه بیدارم کن", "تایمر 5 دقیقه", "نیم ساعت دیگه تایمر")
        if (Regex("نیم\\s*ساعت\\s*(?:دیگه|دیگر|بعد)").containsMatchIn(text) && Regex("بیدار|زنگ|تایمر").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.SetTimer(1800), 97)
        }
        if (Regex("(?:1|یه|یک)?\\s*ربع\\s*(?:دیگه|دیگر|بعد)").containsMatchIn(text) && Regex("بیدار|زنگ|تایمر").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.SetTimer(900), 97)
        }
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

        // 5. Clock Alarm ("ساعت 7 و نیم بیدارم کن", "آلارم ربع به ۹ بذار")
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

        // 8. Calling (supports single-shot carrier filter: "به ایرانسل متین زنگ بزن" and "ضنگ بزن به علی"!)
        if (Regex("زنگ بزن(?:م|ید)?|بزنگ(?:م|ید)?|تماس بگیر(?:م|ید)?|تماس با|یه زنگ|تلفن کن|شماره .+ بگیر|^call\\s+|به\\s+(?:همراه\\s*اول|ایرانسل|رایتل|شاتل|اپتل|آپتل|سامانتل)\\s+.+\\s+بزن").containsMatchIn(text)) {
            val verbFirst = Regex("(?:زنگ بزن(?:\\s+به)?|بزنگ(?:\\s+به)?|تماس بگیر(?:\\s+با)?|تماس با|یه زنگ(?:\\s+به)?|تلفن کن(?:\\s+به)?|شماره|call)\\s+(.+?)(?:\\s+زنگ بزن|\\s+تماس بگیر|\\s+را بگیر|\\s+بگیر|\\s+بزن)?$").find(text)
            val verbLast = Regex("(?:به\\s+)?(.+?)\\s+(?:زنگ بزنم|زنگ بزن|بزنگم|تماس بگیرم|تماس بگیر|تلفن کن)$").find(text)
            val carrierShort = Regex("به\\s+((?!زنگ(?![\\p{L}\\p{N}])).+?)\\s+بزن$").find(text)
            val rawTarget = (verbFirst?.groupValues?.get(1) ?: verbLast?.groupValues?.get(1) ?: carrierShort?.groupValues?.get(1)).orEmpty()
                .replace(Regex("^(?:می خواهم|میخوام|لطفا|میشه)\\s+"), "")
                .replace(Regex("^به\\s+"), "")
                .replace(Regex("^(?:زنگ|بزنگ)\\s+"), "")
                .trim()
            val slot = PersianSlotExtractor.extractCarrierFilter(rawTarget)
            val target = slot.query.ifBlank { rawTarget }
            val digits = target.replace(" ", "").replace("-", "")
            if (target.isNotEmpty()) {
                return ParsedUtterance(
                    raw, text,
                    UtteranceIntent.CallContact(
                        query = target,
                        directNumber = digits.takeIf { PHONE_RX.matches(it) },
                        carrierFilter = slot.carrierFilter,
                    ),
                    96,
                )
            }
        }

        // 9. Navigation & Nearest POI (uses conceptual ontology: "بریم برج میلاد", "چطوری برم آزادی", "ترافیک تا ونک")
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
        if ((explicitNav != null && Regex("ببر|برو|بریم|مسیر|مسیریابی|ترافیک|navigate|route").containsMatchIn(text)) ||
            PersianConceptOntology.matches(text, PersianConceptOntology.Concept.NAVIGATE)
        ) {
            val displayText = PersianNormalizer.prepareForNlu(raw, preserveAlefMadda = true)
            val dest = displayText
                .replace(Regex("(?<![\\p{L}\\p{N}])(?:با|در|تو|نشان|بلد|ویز|گوگل مپس|نقشه|neshan|balad|waze|google maps|چطوری برم|چجوری برم|چطور برم|منو ببر|مرا ببر|ببرم به|ببرم|برسونم به|برسون به|برسون|راه بیفتیم به|بریم به|بریم|مسیر تا|مسیر به|مسیریابی کن به|مسیریابی به|مسیریابی کن|مسیریابی|ترافیک به|ترافیک تا|راه بده به|برو به|برو|ببر به|ببر|navigate to|directions to|route to|take me to)(?![\\p{L}\\p{N}])"), " ")
                .replace(Regex("\\s+"), " ").trim()
            if (dest.isNotEmpty() && !dest.contains("کدوم") && !Regex("^(?:پایتخت|هوا|قیمت|شارژ)").containsMatchIn(dest)) {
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

        // 11. Weather & Crypto/Gold/Dollar/Bourse
        if (PersianConceptOntology.matches(text, PersianConceptOntology.Concept.WEATHER) ||
            Regex("(?<![\\p{L}\\p{N}])هوای\\s+[\\p{L}\\s]{2,20}\\s*(?:چطور|چنده|چگونه)").containsMatchIn(text)
        ) {
            val dayOffset = when {
                text.contains("پس فردا") -> 2
                text.contains("فردا") -> 1
                else -> 0
            }
            val city = Regex("(?:هوای|آب و هوای|اب و هوای|weather in)\\s+([\\p{L}\\s]{2,25})").find(text)
                ?.groupValues?.get(1)
                ?.replace(Regex("(?<![\\p{L}\\p{N}])(?:امروز|الان|فردا|پس فردا|چطوره|چطور است|چطور|چنده|چگونه است|در|تو)(?![\\p{L}\\p{N}])"), " ")
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            return ParsedUtterance(raw, text, UtteranceIntent.WeatherQuery(city, dayOffset), 96)
        }
        if (PersianConceptOntology.matches(text, PersianConceptOntology.Concept.CRYPTO)) {
            val sym = when {
                text.contains("بیت کوین") || text.contains("بیتکوین") || text.contains("btc") || text.contains("bitcoin") -> "bitcoin"
                text.contains("اتریوم") || text.contains("eth") || text.contains("ethereum") -> "ethereum"
                text.contains("تتر") || text.contains("usdt") -> "tether"
                text.contains("بورس") || text.contains("شاخص") -> "bourse"
                text.contains("طلا") || text.contains("سکه") || text.contains("دلار") -> "tgju"
                else -> "bitcoin"
            }
            return ParsedUtterance(raw, text, UtteranceIntent.CryptoPrice(sym), 96)
        }

        // 12. Device Utilities (Flashlight, Brightness, Normal/Silent/Vibrate, Volume, Battery, Time, Connectivity)
        if (Regex("چراغ قوه|فلاش|فلش|flashlight|torch").containsMatchIn(text)) {
            val enabled = when {
                Regex("روشن|turn on").containsMatchIn(text) -> true
                Regex("خاموش|turn off").containsMatchIn(text) -> false
                else -> null
            }
            return ParsedUtterance(raw, text, UtteranceIntent.Flashlight(enabled), 96)
        }
        if (PersianConceptOntology.matches(text, PersianConceptOntology.Concept.BRIGHTNESS)) {
            val pct = Regex("(\\d{1,3})").find(text)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(5, 100)
            val action = when {
                pct != null -> "set"
                Regex("کم|پایین|کمتر|تاریک|down|lower|dim").containsMatchIn(text) -> "down"
                else -> "up"
            }
            return ParsedUtterance(raw, text, UtteranceIntent.Brightness(action, pct), 96)
        }
        if (PersianConceptOntology.matches(text, PersianConceptOntology.Concept.RINGER_NORMAL)) {
            return ParsedUtterance(raw, text, UtteranceIntent.RingerMode("normal"), 96)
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
        if (Regex("باتری|شارژ گوشی|چقدر شارژ|چند درصد شارژ|وضعیت باتری|battery").containsMatchIn(text)) {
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
        if (PersianConceptOntology.matches(text, PersianConceptOntology.Concept.CONNECTIVITY_DATA)) {
            return ParsedUtterance(raw, text, UtteranceIntent.OpenSystemPanel("data"), 95)
        }
        if (PersianConceptOntology.matches(text, PersianConceptOntology.Concept.CONNECTIVITY_HOTSPOT)) {
            return ParsedUtterance(raw, text, UtteranceIntent.OpenSystemPanel("hotspot"), 95)
        }
        if (PersianConceptOntology.matches(text, PersianConceptOntology.Concept.CONNECTIVITY_AIRPLANE)) {
            return ParsedUtterance(raw, text, UtteranceIntent.OpenSystemPanel("airplane"), 95)
        }
        if (Regex("تنظیمات گوشی|تنظیمات سیستم|open settings").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.OpenSystemPanel("settings"), 95)
        }

        // 13. Accessibility & UI Macros (ChatGPT prompt delivery, Duolingo, Files, Gallery)
        Regex("(?:از\\s+)?chatgpt\\s+بپرس\\s+(.+)|تو\\s+chatgpt\\s+بنویس\\s+(.+)").find(text)?.let { m ->
            val q = (m.groupValues[1].ifEmpty { m.groupValues[2] }).trim()
            return ParsedUtterance(raw, text, UtteranceIntent.UiMacro("chatgpt", q), 95)
        }
        if (Regex("اسکرول پایین|برو پایین|scroll down").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.AccessibilityAction("scroll_down"), 95)
        }
        if (Regex("اسکرول بالا|برو بالا|scroll up").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.AccessibilityAction("scroll_up"), 95)
        }
        if (Regex("صفحه را قفل|قفل کن گوشی|lock screen").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.AccessibilityAction("lock"), 95)
        }
        if (Regex("اسکرین شات|از صفحه عکس بگیر|screenshot").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.AccessibilityAction("screenshot"), 95)
        }
        if (Regex("متن صفحه را بخون|روی صفحه چیه|read screen").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.AccessibilityAction("read_screen"), 95)
        }
        if (Regex("برگرد عقب|دکمه برگشت").containsMatchIn(text)) {
            return ParsedUtterance(raw, text, UtteranceIntent.AccessibilityAction("back"), 95)
        }

        // 14. Site Search (دیوار، دیجیکالا، ترب، آپارات، اسنپ، تپسی، یوتیوب، ویکیپدیا، گیتهاب)
        val siteMatch = listOf(
            "divar" to Regex("(?<![\\p{L}\\p{N}])دیوار(?![\\p{L}\\p{N}])"),
            "digikala" to Regex("(?<![\\p{L}\\p{N}])دیجیکالا(?![\\p{L}\\p{N}])"),
            "torob" to Regex("(?<![\\p{L}\\p{N}])ترب(?![\\p{L}\\p{N}])"),
            "aparat" to Regex("(?<![\\p{L}\\p{N}])(?:اپارات|آپارات)(?![\\p{L}\\p{N}])"),
            "github" to Regex("(?<![\\p{L}\\p{N}])گیتهاب(?![\\p{L}\\p{N}])"),
            "wikipedia" to Regex("(?<![\\p{L}\\p{N}])ویکیپدیا(?![\\p{L}\\p{N}])"),
        ).firstOrNull { it.second.containsMatchIn(text) }
        if (siteMatch != null && Regex("سرچ|جستجو|بگرد|پیدا کن|ببین|قیمت").containsMatchIn(text)) {
            val q = text
                .replace(Regex("(?<![\\p{L}\\p{N}])(?:تو|در|داخل|توی|دیوار|دیجیکالا|ترب|اپارات|آپارات|گیتهاب|ویکیپدیا|سرچ کن|جستجو کن|بگرد دنبال|بگرد|پیدا کن|ببین|قیمت|را)(?![\\p{L}\\p{N}])"), " ")
                .replace(Regex("\\s+"), " ").trim()
            if (q.isNotEmpty()) {
                return ParsedUtterance(raw, text, UtteranceIntent.SiteSearch(siteMatch.first, q), 95)
            }
        }

        // 14b. Web Search / YouTube
        if (Regex("سرچ کن|بگرد دنبال|جستجو کن|search for").containsMatchIn(text)) {
            val yt = Regex("یوتیوب|youtube").containsMatchIn(text)
            val q = text
                .replace(Regex("(?<![\\p{L}\\p{N}])(?:تو|در|یوتیوب|گوگل|سرچ کن|بگرد دنبال|جستجو کن|search for|youtube|google)(?![\\p{L}\\p{N}])"), " ")
                .replace(Regex("\\s+"), " ").trim()
            if (q.isNotEmpty()) {
                return ParsedUtterance(raw, text, UtteranceIntent.WebSearch(q, yt), 94)
            }
        }

        // 14c. Knowledge / Persian Wikipedia ("دروازه چیه؟", "آلبرت انیشتین کیه؟", "حافظ کی بود")
        Regex("^(.+?)\\s+(?:چیست|کیست|کی بود|که بود|توضیح بده|what is|who is)$").find(text)?.let { m ->
            val topic = PersianNormalizer.prepareForNlu(raw, preserveAlefMadda = true)
                .replace(Regex("\\s+(?:چیست|چیه|کیست|کیه|کی بود|که بود|توضیح بده|what is|who is)$"), "")
                .replace(Regex("^(?:درباره|راجع به)\\s+"), "")
                .trim()
            if (topic.length >= 2 && !Regex("^(?:ساعت|تاریخ|شارژ|هوا|برنامه|وضعیت)").containsMatchIn(topic)) {
                return ParsedUtterance(raw, text, UtteranceIntent.KnowledgeQuery(topic), 93)
            }
        }
        Regex("^(?:توضیح بده درباره|اطلاعات بده درباره|درباره|راجع به|زندگینامه|تاریخچه|معنی)\\s+(.+)$").find(text)?.let { m ->
            val topic = PersianNormalizer.prepareForNlu(raw, preserveAlefMadda = true)
                .replace(Regex("^(?:توضیح بده درباره|اطلاعات بده درباره|درباره|راجع به|زندگینامه|تاریخچه|معنی)\\s+"), "")
                .replace(Regex("\\s+(?:چیست|چیه|بگو|توضیح بده)$"), "")
                .trim()
            if (topic.length >= 2) {
                return ParsedUtterance(raw, text, UtteranceIntent.KnowledgeQuery(topic), 92)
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

    private fun normalizeConversationalToman(amount: ParsedPersianAmount): Long {
        if (amount.unit == MoneyUnit.RIAL) return (amount.value / 10.0).toLong().coerceAtLeast(1L)
        return amount.value.toLong().coerceAtLeast(1L)
    }

    private fun detectFinanceCategory(text: String, isIncome: Boolean): String = when {
        isIncome -> "درآمد"
        Regex("ناهار|شام|صبحانه|غذا|رستوران|پیتزا|اسنپ فود").containsMatchIn(text) -> "خوراک"
        Regex("کافه|قهوه|چای|بستنی").containsMatchIn(text) -> "کافه"
        Regex("اسنپ|تپسی|بنزین|مترو|تاکسی|اتوبوس|بلیت").containsMatchIn(text) -> "حمل‌ونقل"
        Regex("سوپر|نان|نانوایی|هایپر|میوه").containsMatchIn(text) -> "خرید روزمره"
        Regex("دارو|دکتر|درمان|کلینیک").containsMatchIn(text) -> "سلامت"
        Regex("قبض|اینترنت|شارژ|برق|گاز|اب|آب").containsMatchIn(text) -> "قبوض"
        Regex("اجاره|رهن|قسط|وام").containsMatchIn(text) -> "مسکن و اقساط"
        else -> "سایر"
    }

    fun parseOrdinalChoice(text: String): Int? = when {
        Regex("^(?:(?:خط|شماره|مورد)?\\s*(?:اولی|اول|اولیش|یکمی|1)(?:\\s*(?:را|رو)?\\s*(?:بگیر|بزن|بخون|انتخاب کن))?|first)$").matches(text) -> 0
        Regex("^(?:(?:خط|شماره|مورد)?\\s*(?:دومی|دوم|دومیش|2)(?:\\s*(?:را|رو)?\\s*(?:بگیر|بزن|بخون|انتخاب کن))?|second)$").matches(text) -> 1
        Regex("^(?:(?:خط|شماره|مورد)?\\s*(?:سومی|سوم|سومیش|3)(?:\\s*(?:را|رو)?\\s*(?:بگیر|بزن|بخون|انتخاب کن))?|third)$").matches(text) -> 2
        Regex("^(?:(?:خط|شماره|مورد)?\\s*(?:چهارمی|چهارم|چهارمیش|4)(?:\\s*(?:را|رو)?\\s*(?:بگیر|بزن|بخون|انتخاب کن))?|fourth)$").matches(text) -> 3
        else -> null
    }
}
