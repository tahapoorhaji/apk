package com.nava.lifeos.core.nlu

import java.util.Locale

/**
 * Unicode-safe Persian/Arabic normalizer, clitic splitter, ASR phonetic repairer,
 * and Persian word-number converter.
 *
 * Uses JVM Unicode lookarounds (?<![\\p{L}\\p{N}]) ... (?![\\p{L}\\p{N}]) instead of ASCII \\b,
 * permanently fixing the JS regex boundary bug that broke Persian colloquial & messenger rules.
 */
object PersianNormalizer {

    private fun wb(token: String): Regex =
        Regex("(?<![\\p{L}\\p{N}])${Regex.escape(token)}(?![\\p{L}\\p{N}])")

    private fun wbPattern(pattern: String): Regex =
        Regex("(?<![\\p{L}\\p{N}])(?:$pattern)(?![\\p{L}\\p{N}])")

    private val DIACRITICS = Regex("[\u064B-\u065F\u0670\u0640]")
    private val INVISIBLE_BIDI = Regex("[\u200B\u200D-\u200F\u202A-\u202E\u2066-\u2069\uFEFF]")
    // Preserve decimal dots between digits (e.g. "4.8 میلیون") while stripping sentence punctuation!
    private val PUNCT_CLEAN = Regex("(?:[،؛؟!,…]+|(?<!\\d)\\.(?!\\d)|(?<!\\d)\\.|\\.(?!\\d))")
    private val MULTI_SPACE = Regex("\\s+")

    private val CLITIC_SPLITS: List<Pair<Regex, String>> = listOf(
        wb("صدارو") to "صدا را",
        wb("صداش") to "صدا اش",
        wb("نوررو") to "نور را",
        wb("نورو") to "نور را",
        wb("بلوتوثو") to "بلوتوث را",
        wb("بلوتوسو") to "بلوتوث را",
        wb("وایفایو") to "وای فای را",
        wb("بهم") to "به من",
        wb("بهش") to "به اش",
        wb("خاموشش") to "خاموش اش",
        wb("روشنش") to "روشن اش",
        wb("ببندش") to "ببند اش",
        wb("بازش") to "باز اش",
        wb("زیادش") to "زیاد اش",
        wb("کمش") to "کم اش",
        wb("بیشترش") to "بیشتر اش",
        wb("کمترش") to "کمتر اش",
        wb("بلندترش") to "بلندتر اش",
        wb("قطعش") to "قطع اش",
        wb("پخشش") to "پخش اش",
        wb("بیدارم") to "بیدار ام",
        wb("پیامهامو") to "پیام هایم را",
        wb("پیام هامو") to "پیام هایم را",
        wb("پیامک هامو") to "پیامک هایم را",
        wb("اس ام اس هامو") to "اس ام اس هایم را",
        wb("پیامامو") to "پیام هایم را",
        wb("پیام امو") to "پیام هایم را",
        wb("پیامهای") to "پیام های",
        wb("پیامای") to "پیام های",
        wb("برام") to "برای من",
        wb("برات") to "برای تو",
        wb("میخوام") to "می خواهم",
        wb("میخای") to "می خواهی",
        wb("واسه") to "برای",
        wb("دیگه") to "دیگر",
        wb("چطوری") to "چطور",
        wb("چطوره") to "چطور است",
        wb("چیه") to "چیست",
        wb("کیه") to "کیست",
        wb("رو") to "را",
    )

    private val PRE_ALEF_SLIPS: List<Pair<Regex, String>> = listOf(
        // Fix "آلان" (ASR slip for آلارم) BEFORE collapsing آ -> ا so "الان" ("now") stays intact!
        wb("آلان") to "آلارم",
        wb("آلاروم") to "آلارم",
        wb("آلارون") to "آلارم",
    )

    private val ASR_REPAIRS: List<Pair<Regex, String>> = listOf(
        wb("چرغ قوه") to "چراغ قوه",
        wb("چراغقوه") to "چراغ قوه",
        wb("چراغوه") to "چراغ قوه",
        wb("چراغ قووه") to "چراغ قوه",
        wb("فلش لایت") to "چراغ قوه",
        wb("بلوتوس") to "بلوتوث",
        wb("بلوتوز") to "بلوتوث",
        wb("وای فا") to "وای فای",
        wb("وایفای") to "وای فای",
        wb("وایفا") to "وای فای",
        wb("واتس اپ") to "واتساپ",
        wb("تل گرام") to "تلگرام",
        wb("تلگرام ایکس") to "تلگرام",
        wb("اسنب") to "اسنپ",
        wb("پلد") to "بلد",
        wb("نشانم") to "نشان",
        wb("اسپوتی فای") to "اسپاتیفای",
        wb("اسپاتی فای") to "اسپاتیفای",
        wb("اسپوتیفا") to "اسپاتیفای",
        wb("ضنگ") to "زنگ",
        wb("الاروم") to "الارم",
        wb("الارون") to "الارم",
        wb("تومودورو") to "پومودورو",
        wb("پمودورو") to "پومودورو",
        wb("استراری") to "اضطراری",
        wb("اضطرری") to "اضطراری",
        wb("سروش پلاس") to "سروش",
        wb("ای گپ") to "ایگپ",
        wb("آی گپ") to "ایگپ",
        wb("اسکرین شاپ") to "اسکرین شات",
        wb("اسکرینشات") to "اسکرین شات",
        wb("دیجی کالا") to "دیجیکالا",
        wb("چت جی پی تی") to "chatgpt",
        wb("چت جی بی تی") to "chatgpt",
        wb("گوگل مپ") to "گوگل مپس",
        wb("نقشه گوگل") to "گوگل مپس",
        wb("دولینگو") to "duolingo",
        wb("دوولینگو") to "duolingo",
        wb("اسپاتيفاي") to "اسپاتیفای",
        wb("دقه") to "دقیقه",
        wb("کارهام") to "کار هایم",
        wb("کارامو") to "کار هایم را",
        wb("کارام") to "کار هایم",
        wb("پیاممو") to "پیام هایم را",
        wb("پیامام") to "پیام هایم",
        wb("فردام") to "فردای من",
        wb("امروزم") to "امروز من",
        wb("بانکیم") to "بانکی من",
        wb("بانکیمو") to "بانکی من را",
        wb("پسفردا") to "پس فردا",
        wb("توروب") to "ترب",
        wb("وای فایو") to "وای فای را",
        wb("وای فای رو") to "وای فای را",
        wb("چراغ قوه ای") to "چراغ قوه",
        wb("اسنپفود") to "اسنپ فود",
        wb("اسنپ پی") to "اسنپپی",
        wb("دیجی پی") to "دیجیپی",
        wb("بلو بانک") to "بلوبانک",
        wb("آپارات") to "اپارات",
        wb("گیت هاب") to "گیتهاب",
        wb("ویکی پدیا") to "ویکیپدیا",
        wb("دیجی کالا") to "دیجیکالا",
        wb("دنگ") to "دنگ",
        wb("ملیون") to "میلیون",
        wb("ملیارد") to "میلیارد",
        wb("پونصد") to "پانصد",
        wb("شیشصد") to "ششصد",
        wb("پونزده") to "پانزده",
        wb("شونزده") to "شانزده",
        wb("هژده") to "هجده",
        wb("دویس") to "دویست",
    )

    private val WORD_NUMBERS: List<Pair<String, Int>> = listOf(
        "یکصد" to 100, "دویست" to 200, "سیصد" to 300, "چهارصد" to 400, "پانصد" to 500,
        "پونصد" to 500, "ششصد" to 600, "هفتصد" to 700, "هشتصد" to 800, "نهصد" to 900,
        "نود" to 90, "هشتاد" to 80, "هفتاد" to 70, "شصت" to 60, "پنجاه" to 50,
        "چهل" to 40, "سی" to 30, "بیست" to 20,
        "نوزده" to 19, "هجده" to 18, "هفده" to 17, "شانزده" to 16, "پانزده" to 15,
        "پونزده" to 15, "چهارده" to 14, "سیزده" to 13, "دوازده" to 12, "یازده" to 11,
        "ده" to 10, "نه" to 9, "هشت" to 8, "هفت" to 7, "شش" to 6, "شیش" to 6,
        "پنج" to 5, "چهار" to 4, "سه" to 3, "دو" to 2, "یک" to 1, "یه" to 1, "صفر" to 0,
    )

    fun normalizeBasic(raw: String, preserveAlefMadda: Boolean = false): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length)
        for (c in raw) {
            when (c) {
                'ي', 'ى', 'ئ' -> sb.append('ی')
                'ك' -> sb.append('ک')
                'أ', 'إ' -> sb.append('ا')
                'آ' -> sb.append(if (preserveAlefMadda) 'آ' else 'ا')
                'ة', 'ۀ' -> sb.append('ه')
                'ؤ' -> sb.append('و')
                '\u200C' -> sb.append(' ')
                in '۰'..'۹' -> sb.append('0' + (c - '۰'))
                in '٠'..'٩' -> sb.append('0' + (c - '٠'))
                else -> sb.append(c)
            }
        }
        return sb.toString()
            .replace(INVISIBLE_BIDI, "")
            .replace(DIACRITICS, "")
            .replace(PUNCT_CLEAN, " ")
            .replace(MULTI_SPACE, " ")
            .trim()
            .lowercase(Locale.ROOT)
    }

    fun repairAndSplitClitics(raw: String, preserveAlefMadda: Boolean = false): String {
        var pre = raw
        for ((rx, repl) in PRE_ALEF_SLIPS) {
            pre = rx.replace(pre, repl)
        }
        var s = normalizeBasic(pre, preserveAlefMadda)
        if (s.isEmpty()) return ""
        for ((rx, repl) in ASR_REPAIRS) {
            s = rx.replace(s, repl)
        }
        for ((rx, repl) in CLITIC_SPLITS) {
            s = rx.replace(s, repl)
        }
        return s.replace(MULTI_SPACE, " ").trim()
    }

    fun replacePersianWordNumbers(input: String): String {
        var s = input
        // Handle compound tens + units like "بیست و پنج" -> "25"
        val tens = listOf("بیست" to 20, "سی" to 30, "چهل" to 40, "پنجاه" to 50, "شصت" to 60, "هفتاد" to 70, "هشتاد" to 80, "نود" to 90)
        val units = listOf("یک" to 1, "دو" to 2, "سه" to 3, "چهار" to 4, "پنج" to 5, "شش" to 6, "شیش" to 6, "هفت" to 7, "هشت" to 8, "نه" to 9)
        for ((tw, tv) in tens) {
            for ((uw, uv) in units) {
                val rx = wbPattern("$tw\\s+و\\s+$uw")
                s = rx.replace(s, (tv + uv).toString())
            }
        }
        for ((word, value) in WORD_NUMBERS) {
            if (word == "نه") {
                // Keep standalone "نه" ("no") and confirmation negations intact while still converting "ساعت نه", "ربع به نه", "نه دقیقه"!
                if (s.trim() == "نه") continue
                val protectedNo = Regex("(?<![\\p{L}\\p{N}])نه(?=\\s+(?:بگو|بنویس|تغییر|متنشو|لغو|نخیر|کنسل|بیخیال|ممنون|مرسی|می خواهم|میخوام|نمی خواهم|نمیخوام|لازم|باشه)(?![\\p{L}\\p{N}]))")
                if (protectedNo.containsMatchIn(s)) continue
            }
            s = wb(word).replace(s, value.toString())
        }
        return s.replace(MULTI_SPACE, " ").trim()
    }

    fun prepareForNlu(raw: String, preserveAlefMadda: Boolean = false): String =
        replacePersianWordNumbers(repairAndSplitClitics(raw, preserveAlefMadda))

    fun containsWholeWord(text: String, word: String): Boolean =
        wb(normalizeBasic(word)).containsMatchIn(normalizeBasic(text))

    fun removeWholeWord(text: String, word: String): String =
        wb(normalizeBasic(word)).replace(text, " ").replace(MULTI_SPACE, " ").trim()

    fun stripDigits(raw: String): String =
        normalizeBasic(raw).filter { it in '0'..'9' || it == '+' }

    fun toPersianDigits(raw: String): String = buildString(raw.length) {
        for (c in raw) {
            append(if (c in '0'..'9') ('۰' + (c - '0')) else c)
        }
    }

    fun tokenize(raw: String): List<String> =
        repairAndSplitClitics(raw)
            .split(' ')
            .filter { it.isNotBlank() }

    fun charNgrams(raw: String, minN: Int = 2, maxN: Int = 5): List<String> {
        val compact = normalizeBasic(raw).replace(" ", "")
        if (compact.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        for (n in minN..maxN) {
            if (compact.length < n) continue
            for (i in 0..compact.length - n) {
                out.add(compact.substring(i, i + n))
            }
        }
        return out
    }
}
