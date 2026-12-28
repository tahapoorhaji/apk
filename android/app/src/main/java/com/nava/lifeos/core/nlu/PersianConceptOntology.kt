package com.nava.lifeos.core.nlu

/**
 * Conceptual synonym ontology for formal and colloquial Persian commands.
 * Maps diverse phrasings ("بریم", "ببرم", "چطوری برم", "ترافیک به") to canonical concepts.
 */
object PersianConceptOntology {

    enum class Concept {
        NAVIGATE,
        CALL,
        CARRIER,
        SMS_READ,
        SMS_SEND,
        MESSENGER,
        MUSIC,
        ALARM,
        TIMER,
        REMINDER,
        FOCUS,
        CALENDAR,
        TASK,
        BRIGHTNESS,
        VOLUME,
        RINGER_NORMAL,
        CONNECTIVITY_WIFI,
        CONNECTIVITY_BT,
        CONNECTIVITY_DATA,
        CONNECTIVITY_HOTSPOT,
        CONNECTIVITY_AIRPLANE,
        FLASHLIGHT,
        KNOWLEDGE,
        WEATHER,
        CRYPTO,
        SITE_SEARCH,
        FINANCE_LOG,
        FINANCE_SUMMARY,
        FINANCE_SPLIT,
        MEMORY_SAVE,
        MEMORY_RECALL,
        ROUTINE,
        NOTIFICATION,
        CLIPBOARD,
        CONTACT_SAVE,
        BACKUP,
        MACRO,
        SCIENTIFIC_CALC,
        UNIT_CONVERT,
    }

    private fun wbAny(vararg phrases: String): Regex {
        val alt = phrases.joinToString("|") { Regex.escape(it) }
        return Regex("(?<![\\p{L}\\p{N}])(?:$alt)(?![\\p{L}\\p{N}])")
    }

    val CONCEPT_PATTERNS: Map<Concept, Regex> = mapOf(
        Concept.NAVIGATE to wbAny(
            "بریم", "ببر", "ببرم", "منو ببر", "مرا ببر", "برسون", "برسونی", "راه بیفت",
            "چطوری برم", "چجوری برم", "چطور برم", "مسیر تا", "مسیر به", "مسیریابی",
            "راه بده", "ترافیک به", "ترافیک تا", "آدرس", "لوکیشن", "نزدیک ترین", "نزدیکترین",
            "navigate", "directions", "route to", "take me to", "how to get to",
        ),
        Concept.CALL to wbAny(
            "زنگ بزن", "زنگ بزنم", "بزنگ", "بزنگم", "تماس بگیر", "تماس بگیرم", "تماس با",
            "تلفن کن", "تک زنگ", "وصل شو به", "بگیر شماره", "شماره بگیر", "یه زنگ", "call",
        ),
        Concept.CARRIER to wbAny(
            "همراه اول", "همراه", "ایرانسل", "رایتل", "شاتل موبایل", "شاتل", "اپتل", "آپتل",
            "سامانتل", "تالیا", "کیش", "خط ثابت", "تلفن ثابت", "منزل", "محل کار", "خونه",
            "irancell", "mtn", "hamrah", "mci", "rightel", "shatel", "aptel", "samantel", "landline",
        ),
        Concept.SMS_READ to wbAny(
            "پیام هامو", "پیامک جدید", "پیام نخوانده", "خوانده نشده", "اس ام اس جدید",
            "پیام هایم را بخوان", "پیام های", "read sms", "unread sms", "read messages",
        ),
        Concept.SMS_SEND to wbAny(
            "پیامک", "اس ام اس", "پیام بده", "پیام بفرست", "اس بده", "متن بفرست", "send sms", "text",
        ),
        Concept.MESSENGER to wbAny(
            "تلگرام", "واتساپ", "ایتا", "بله", "روبیکا", "سروش", "شاد", "گپ",
            "telegram", "whatsapp", "eitaa", "bale", "rubika", "soroush", "shad", "gap",
        ),
        Concept.MUSIC to wbAny(
            "آهنگ", "اهنگ", "موزیک", "ترک", "پخش کن", "پلی کن", "پاز کن", "song", "music", "track",
        ),
        Concept.ALARM to wbAny(
            "آلارم", "الارم", "زنگ ساعت", "بیدارباش", "بیدارم کن", "بیدار ام کن", "alarm", "wake me",
        ),
        Concept.TIMER to wbAny(
            "تایمر", "زمان سنج", "کرنومتر", "timer", "countdown",
        ),
        Concept.REMINDER to wbAny(
            "یادم بنداز", "یاد ام بنداز", "یادم بیار", "یادآور", "یاداور", "remind me", "reminder",
        ),
        Concept.FOCUS to wbAny(
            "تمرکز", "پومودورو", "مطالعه عمیق", "pomodoro", "focus timer", "deep work",
        ),
        Concept.CALENDAR to wbAny(
            "تقویم", "جلسه", "قرار", "برنامه امروز", "برنامه فردا", "رویداد", "schedule", "meeting", "calendar",
        ),
        Concept.TASK to wbAny(
            "تسک", "لیست کارها", "کار جدید", "کارهایم", "کار هایم", "تیک بزن", "انجام شد", "add task", "complete task",
        ),
        Concept.BRIGHTNESS to wbAny(
            "نور صفحه", "روشنایی صفحه", "روشنایی", "نور گوشی", "brightness", "screen light",
        ),
        Concept.VOLUME to wbAny(
            "صدا", "ولوم", "بلندتر", "آرومتر", "ارومتر", "میوت", "volume", "mute", "louder", "quieter",
        ),
        Concept.RINGER_NORMAL to wbAny(
            "صدا را عادی", "حالت عادی", "زنگ را عادی", "از سایلنت دربیار", "از سکوت دربیار", "normal mode", "unmute ringer",
        ),
        Concept.CONNECTIVITY_WIFI to wbAny("وای فای", "وایفای", "wifi", "wi-fi"),
        Concept.CONNECTIVITY_BT to wbAny("بلوتوث", "بلوتوس", "bluetooth"),
        Concept.CONNECTIVITY_DATA to wbAny("دیتا", "اینترنت همراه", "اینترنت گوشی", "داده همراه", "mobile data"),
        Concept.CONNECTIVITY_HOTSPOT to wbAny("هات اسپات", "هاتاسپات", "نقطه اتصال", "hotspot", "tethering"),
        Concept.CONNECTIVITY_AIRPLANE to wbAny("حالت هواپیما", "پرواز", "airplane mode", "flight mode"),
        Concept.FLASHLIGHT to wbAny("چراغ قوه", "فلاش", "فلش", "flashlight", "torch"),
        Concept.KNOWLEDGE to wbAny(
            "چیست", "چیه", "کیست", "کی بود", "که بود", "درباره", "راجع به", "توضیح بده",
            "معنی", "تاریخچه", "زندگینامه", "مخترع", "پایتخت", "ویکی پدیا", "ویکیپدیا", "who is", "what is",
        ),
        Concept.WEATHER to wbAny(
            "آب و هوا", "اب و هوا", "دمای هوا", "هوا چطوره", "هوا چطور است",
            "هوای امروز", "هوای فردا", "هوای پس فردا", "هوا امروز", "هوا فردا", "هوا پس فردا",
            "وضعیت هوا", "پیش بینی هوا", "دمای", "باران", "بارش", "برف", "آفتابی", "ابری",
            "weather", "temperature", "forecast",
        ),
        Concept.CRYPTO to wbAny(
            "بیت کوین", "بیتکوین", "اتریوم", "تتر", "دلار", "طلا", "سکه", "بورس", "شاخص کل",
            "قیمت ارز", "crypto", "bitcoin", "ethereum", "btc", "eth", "usdt",
        ),
        Concept.SITE_SEARCH to wbAny("دیوار", "دیجیکالا", "ترب", "اپارات", "آپارات", "گیتهاب", "یوتیوب", "اسنپ", "تپسی"),
        Concept.FINANCE_LOG to wbAny("خرج کردم", "هزینه ثبت", "پول دادم", "پرداخت کردم", "درآمد", "درآمد داشتم", "واریز شد", "حقوق گرفتم", "expense", "spent"),
        Concept.FINANCE_SUMMARY to wbAny("جمع خرج", "چقدر خرج", "گزارش مالی", "خرج این ماه", "هزینه این ماه", "spending summary"),
        Concept.FINANCE_SPLIT to wbAny("دنگ", "تقسیم هزینه", "نفری چقدر", "split bill"),
        Concept.MEMORY_SAVE to wbAny("یادت باشه", "ذخیره کن که", "حفظ کن", "خاطرت باشه", "remember that"),
        Concept.MEMORY_RECALL to wbAny("چی درباره", "یادت هست", "چی بهت گفتم", "what did i tell you"),
        Concept.ROUTINE to wbAny("شب بخیر", "حالت رانندگی", "حالت مطالعه", "روتین", "driving mode", "study mode", "good night"),
        Concept.NOTIFICATION to wbAny("اعلان", "اعلان ها", "نوتیف", "نوتیفیکیشن", "notifications"),
        Concept.CLIPBOARD to wbAny("کلیپ بورد", "کلیپبورد", "حافظه کپی", "clipboard"),
        Concept.CONTACT_SAVE to wbAny("مخاطب جدید", "ذخیره شماره", "شماره را ذخیره", "save contact", "add contact"),
        Concept.BACKUP to wbAny("بکاپ", "پشتیبان", "پشتیبان گیری", "backup", "export data"),
        Concept.MACRO to wbAny("چت جی پی تی", "chatgpt", "duolingo", "دولینگو", "اسکرول", "روی صفحه", "اسکرین شات"),
        Concept.SCIENTIFIC_CALC to wbAny("sin", "cos", "tan", "sqrt", "log", "ln", "رادیکال", "سینوس", "کسینوس", "تانژانت", "لگاریتم", "توان"),
        Concept.UNIT_CONVERT to wbAny("تبدیل", "کیلومتر", "متر", "سانتی", "مایل", "کیلوگرم", "گرم", "پوند", "گیگ", "مگابایت", "فارنهایت", "سلسیوس", "سانتیگراد"),
    )

    fun matches(preparedText: String, concept: Concept): Boolean =
        CONCEPT_PATTERNS[concept]?.containsMatchIn(preparedText) == true

    fun findAll(preparedText: String): Set<Concept> {
        val norm = PersianNormalizer.repairAndSplitClitics(preparedText)
        return CONCEPT_PATTERNS.entries
            .filter { (_, rx) -> rx.containsMatchIn(norm) }
            .map { it.key }
            .toSet()
    }
}
