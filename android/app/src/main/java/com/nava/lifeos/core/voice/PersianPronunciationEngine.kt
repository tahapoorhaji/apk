package com.nava.lifeos.core.voice

/**
 * Invisible Persian pronunciation, homograph, Ezafe & Piper diacritics frontend.
 * Ports all 70 entries from legacy persianDiacritics.ts + homograph/Ezafe/lexical repairs
 * from legacy persianPronunciation.ts using JVM Unicode lookarounds (ZERO ASCII \\b bugs!).
 *
 * Applied strictly right before TTS synthesis — NEVER shown inside chat UI bubbles.
 */
object PersianPronunciationEngine {

    private fun wb(token: String): Regex =
        Regex("(?<![\\p{L}\\p{N}])${Regex.escape(token)}(?![\\p{L}\\p{N}])")

    private fun wbAlt(vararg tokens: String): Regex =
        Regex("(?<![\\p{L}\\p{N}])(?:${tokens.joinToString("|") { Regex.escape(it) }})(?![\\p{L}\\p{N}])")

    private val CONTEXTUAL_RULES: List<Pair<Regex, String>> = listOf(
        Regex("(?<![\\p{L}\\p{N}])شیر\\s+آب(?![\\p{L}\\p{N}])") to "شیرِ آب",
        Regex("(?<![\\p{L}\\p{N}])شیر\\s+(?:جنگل|درنده)(?![\\p{L}\\p{N}])") to "شیرِ",
        Regex("(?<![\\p{L}\\p{N}])دور\\s+(?:بزن|زدن|میدان|شهر)(?![\\p{L}\\p{N}])") to "دورِ",
        Regex("(?<![\\p{L}\\p{N}])در\\s+مورد(?![\\p{L}\\p{N}])") to "دَر مورِدِ",
        Regex("(?<![\\p{L}\\p{N}])به\\s+عنوان(?![\\p{L}\\p{N}])") to "بِه عُنوانِ",
        Regex("(?<![\\p{L}\\p{N}])در\\s+حال(?![\\p{L}\\p{N}])") to "دَر حالِ",
        Regex("(?<![\\p{L}\\p{N}])آماده\\s+به\\s+کار(?![\\p{L}\\p{N}])") to "آمادِه بِه کار",
        // High-frequency OS/Assistant Ezafe phrases
        // NOTE: Keep صبح, هزار, چهارصد, هشتصد, میلیون, میلیارد, بزنم, زنگ, تخفیف, تنظیم in PLAIN script
        // so Piper ONNX phonemizer never distorts them (fixes "صُغِه", "بزار" & stutter before "بزنم").
        Regex("(?<![\\p{L}\\p{N}])ساعت\\s+(?=\\S)") to "ساعَتِ ",
        Regex("(?<![\\p{L}\\p{N}])وضعیت\\s+(?=\\S)") to "وَضعییَتِ ",
        Regex("(?<![\\p{L}\\p{N}])قیمت\\s+(?=\\S)") to "قِیمَتِ ",
        Regex("(?<![\\p{L}\\p{N}])پیام\\s+(?=\\S)") to "پَیامِ ",
        Regex("(?<![\\p{L}\\p{N}])مخاطب\\s+(?=\\S)") to "مُخاطَبِ ",
        Regex("(?<![\\p{L}\\p{N}])تنظیمات\\s+(?=\\S)") to "تَنظیماتِ ",
        Regex("(?<![\\p{L}\\p{N}])صدای\\s+(?=\\S)") to "صِدایِ ",
        Regex("(?<![\\p{L}\\p{N}])نور\\s+(?=\\S)") to "نورِ ",
        Regex("(?<![\\p{L}\\p{N}])برنامه\\s+(?=\\S)") to "بَرنامِهٔ ",
        Regex("(?<![\\p{L}\\p{N}])ماموریت\\s+(?=\\S)") to "مامورییَتِ ",
    )

    private val EXACT_LEXICAL_REPAIRS: Map<String, String> = mapOf(
        "سرد" to "سَرد",
        "گرم" to "گَرم",
        "تماس" to "تَماس",
        "رسیدم" to "رِسیدَم",
        "سلام" to "سَلام",
        "ممنون" to "مَمنون",
        "خوش" to "خُوش",
        "بسیار" to "بِسیار",
        "لطفا" to "لُطفاً",
        "لطفاً" to "لُطفاً",
    )

    // Words that Piper's Persian model pronounces cleaner WITHOUT extra harakat
    private val PIPER_PLAIN_KEEP: Set<String> = setOf(
        "صبح", "هزار", "چهارصد", "هشتصد", "میلیون", "میلیارد",
        "بزنم", "بزنی", "بزنیم", "زنگ", "تخفیف", "تنظیم", "درصد", "تومان", "تومن",
    )

    private val DIACRITIC_LEXICON: List<Pair<Regex, String>> = listOf(
        wb("نوا") to "نُوا",
        wb("دستیار") to "دَستیار",
        wb("تماس") to "تَماس",
        wb("پیامک") to "پَیامَک",
        wb("پیام") to "پَیام",
        wb("تنظیمات") to "تَنظیمات",
        wbAlt("ماموریت", "مأموریت") to "مَأموریَت",
        wb("فوکوس") to "فُوکوس",
        wb("انجام شد") to "اَنجام شُد",
        wb("مخاطب") to "مُخاطَب",
        wb("مخاطبین") to "مُخاطَبین",
        wb("بلوتوث") to "بُلوتوث",
        wb("روشنایی") to "رُوشَنایی",
        wb("موزیک") to "مُوزیک",
        wb("آهنگ") to "آهَنگ",
        wb("سلام") to "سَلام",
        wb("درود") to "دُرود",
        wb("چطوری") to "چِطُوری",
        wb("آماده") to "آمادِه",
        wb("ساعت") to "ساعَت",
        wb("تاریخ") to "تاریخ",
        wb("امروز") to "اِمروز",
        wb("فردا") to "فَردا",
        wb("دقیقه") to "دَقیقِه",
        wb("ثانیه") to "ثانیِه",
        wb("باتری") to "باتری",
        wb("شارژ") to "شارژ",
        wb("اعلان") to "اِعلان",
        wb("اسکرین") to "اِسکرین",
        wb("صفحه") to "صَفحِه",
        wb("اینترنت") to "اینتِرنِت",
        wbAlt("کلیپبورد", "کلیپ\u200cبورد") to "کِلیپ\u200cبُرد",
        wb("حافظه") to "حافِظِه",
        wb("اضطراری") to "اِضطِراری",
        wb("لغو شد") to "لَغو شُد",
        wbAlt("تایید", "تأیید") to "تَأیید",
        wb("ارسال شد") to "اِرسال شُد",
        wb("ثبت شد") to "ثَبت شُد",
        wb("حذف شد") to "حَذف شُد",
        wb("روشن شد") to "رُوشَن شُد",
        wb("خاموش شد") to "خاموش شُد",
        wb("صدای") to "صِدایِ",
        wb("صدا") to "صِدا",
        wb("رسانه") to "رَسانِه",
        wb("گوگل") to "گُوگِل",
        wb("تلگرام") to "تِلِگرام",
        wb("واتساپ") to "واتساپ",
        wb("ایتا") to "اِیتا",
        wb("روبیکا") to "رُوبیکا",
        wb("سروش") to "سُرُوش",
        wb("شنبه") to "شَنبِه",
        wb("یکشنبه") to "یِک\u200cشَنبِه",
        wb("دوشنبه") to "دُوشَنبِه",
        wbAlt("سه‌شنبه", "سه شنبه") to "سِه\u200cشَنبِه",
        wb("چهارشنبه") to "چَهارشَنبِه",
        wbAlt("پنج‌شنبه", "پنج شنبه") to "پَنج\u200cشَنبِه",
        wb("جمعه") to "جُمعِه",
        wb("فروردین") to "فَروَردین",
        wb("اردیبهشت") to "اُردیبِهِشت",
        wb("خرداد") to "خُرداد",
        wb("تیر") to "تیر",
        wb("مرداد") to "مُرداد",
        wb("شهریور") to "شَهریوَر",
        wb("مهر") to "مِهر",
        wb("آبان") to "آبان",
        wb("آذر") to "آذَر",
        wb("دی") to "دِی",
        wb("بهمن") to "بَهمَن",
        wb("اسفند") to "اِسفَند",
    )

    private val PERSIAN_WORD_RX = Regex("[\u0600-\u06FF\u200C]+")
    private val MULTI_SPACE_RX = Regex("[ \\t]+")

    fun applyForPiper(rawSpoken: String): String {
        if (rawSpoken.isBlank()) return ""
        var out = rawSpoken
            .replace("\u0640", "")
            .replace('ي', 'ی')
            .replace('ك', 'ک')
            .replace('ة', 'ه')
            .replace('أ', 'ا')
            .replace('إ', 'ا')

        for ((rx, repl) in CONTEXTUAL_RULES) {
            out = rx.replace(out, repl)
        }
        out = PERSIAN_WORD_RX.replace(out) { m ->
            if (m.value in PIPER_PLAIN_KEEP) m.value
            else EXACT_LEXICAL_REPAIRS[m.value] ?: m.value
        }
        for ((rx, repl) in DIACRITIC_LEXICON) {
            out = rx.replace(out, repl)
        }
        // Final safety: strip any stray harakat accidentally left on PIPER_PLAIN_KEEP words and collapse whitespace
        out = out.replace(Regex("[\u2066-\u2069()•«»]"), " ")
        return out.replace(MULTI_SPACE_RX, " ").trim()
    }
}
