package com.nava.lifeos.core.voice

/**
 * Single Source of Truth for converting display text into natural spoken Persian
 * right before sending text to Piper / Android TTS (while keeping crisp display digits on screen!).
 *
 * Handles:
 *  - Emoji & checkmark symbol stripping (never reads Unicode emoji names)
 *  - Jalali & Gregorian numeric/named dates ("1405/04/04" -> "چهارم تیر هزار و چهارصد و پنج")
 *  - Natural 12-hour Persian times ("07:30" -> "هفت و نیم صبح", "14:15" -> "دو و ربع بعدازظهر")
 *  - Full Iranian mobiles, landlines (02188776655), foreign phones (+44...), and SMS shortcodes (30001415, 9830001415, 50004000)
 *  - Contextual & explicit 4-digit phone suffixes ("5326" -> "پنجاه و سه، بیست و شش", "0402" -> "صفر چهار، صفر دو")
 *  - Pair-chunked OTP codes ("458210" -> "چهل و پنج، هشتاد و دو، ده")
 *  - Units & signs: °C -> "درجه سانتی‌گراد", $ -> "دلار", 23.5 -> "بیست و سه و نیم", negative numbers
 *  - Large numbers, comma-grouped currency, percentages, and decimals
 */
object PersianSpeechFormatter {

    private val JALALI_MONTHS = arrayOf(
        "", "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
        "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند",
    )

    private val GREGORIAN_MONTHS = arrayOf(
        "", "ژانویه", "فوریه", "مارس", "آوریل", "مه", "ژوئن",
        "ژوئیه", "اوت", "سپتامبر", "اکتبر", "نوامبر", "دسامبر",
    )

    private val ALL_MONTH_NAMES: Set<String> = (JALALI_MONTHS + GREGORIAN_MONTHS)
        .filter { it.isNotEmpty() }
        .toSet()

    private val MONTH_ALTERNATION = ALL_MONTH_NAMES.joinToString("|") { Regex.escape(it) }

    private val UNITS = arrayOf(
        "", "یک", "دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نه",
        "ده", "یازده", "دوازده", "سیزده", "چهارده", "پانزده", "شانزده", "هفده", "هجده", "نوزده",
    )
    private val TENS = arrayOf("", "", "بیست", "سی", "چهل", "پنجاه", "شصت", "هفتاد", "هشتاد", "نود")
    private val HUNDREDS = arrayOf("", "صد", "دویست", "سیصد", "چهارصد", "پانصد", "ششصد", "هفتصد", "هشتصد", "نهصد")

    private val ORDINALS_1_TO_31 = arrayOf(
        "", "یکم", "دوم", "سوم", "چهارم", "پنجم", "ششم", "هفتم", "هشتم", "نهم", "دهم",
        "یازدهم", "دوازدهم", "سیزدهم", "چهاردهم", "پانزدهم", "شانزدهم", "هفدهم", "هجدهم", "نوزدهم", "بیستم",
        "بیست و یکم", "بیست و دوم", "بیست و سوم", "بیست و چهارم", "بیست و پنجم",
        "بیست و ششم", "بیست و هفتم", "بیست و هشتم", "بیست و نهم", "سی\u200cام", "سی و یکم",
    )

    private val DIGIT_WORDS = arrayOf("صفر", "یک", "دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نه")

    private val NUMERIC_DATE_RX = Regex("(?<!\\d)(1[34]\\d{2}|20\\d{2})[/-](0?[1-9]|1[0-2])[/-](0?[1-9]|[12]\\d|3[01])(?!\\d)")
    private val YEAR_MONTH_DAY_RX = Regex("(?<!\\d)(1[34]\\d{2}|20\\d{2})\\s+($MONTH_ALTERNATION)\\s+(0?[1-9]|[12]\\d|3[01])(?!\\d)")
    private val DAY_MONTH_YEAR_RX = Regex("(?<!\\d)(0?[1-9]|[12]\\d|3[01])\\s+($MONTH_ALTERNATION)\\s+(1[34]\\d{2}|20\\d{2})(?!\\d)")
    private val TIME_RX = Regex("(?<![\\d:])([01]?\\d|2[0-3]):([0-5]\\d)(?![\\d:])")
    private val IRAN_PHONE_RX = Regex("(?<!\\d)(?:\\+?98|0098|0)9\\d{9}(?!\\d)")
    private val IRAN_LANDLINE_RX = Regex("(?<!\\d)0[1-8]\\d{9}(?!\\d)")
    private val FOREIGN_PHONE_RX = Regex("(?<!\\d)(?:\\+(?!98)\\d{7,15}|00(?!98)\\d{7,15})(?!\\d)")
    private val SMS_SHORTCODE_RX = Regex("(?<!\\d)(?:\\+?98)?(?:1000|2000|3000|5000|9000)\\d{2,10}(?!\\d)")
    private val CONTEXT_SUFFIX_4_RX = Regex("(آخرش|شماره|خط|کد)\\s+(\\d{4})(?!\\d)")
    private val TEMP_C_RX = Regex("(-?\\d+(?:\\.\\d+)?)\\s*°\\s*[cC]")
    private val TEMP_F_RX = Regex("(-?\\d+(?:\\.\\d+)?)\\s*°\\s*[fF]")
    private val DOLLAR_PREFIX_RX = Regex("\\$\\s*(\\d{1,3}(?:,\\d{3})*(?:\\.\\d+)?)")
    private val DOLLAR_SUFFIX_RX = Regex("(\\d{1,3}(?:,\\d{3})*(?:\\.\\d+)?)\\s*\\$")
    private val PERCENT_RX = Regex("(\\d{1,3}(?:,\\d{3})*(?:\\.\\d+)?)\\s*%")
    private val NEG_NUM_RX = Regex("(?<![\\d\\p{L}])-(\\d{1,3}(?:,\\d{3})*(?:\\.\\d+)?|\\d+)(?!\\d)")
    private val DECIMAL_RX = Regex("(?<!\\d)(\\d{1,3}(?:,\\d{3})*|\\d+)\\.(\\d+)(?!\\d)")
    private val NUMBER_RX = Regex("(?<!\\d)(\\d{1,3}(?:,\\d{3})+|\\d+)(?!\\d)")
    private val SYMBOLS_TO_STRIP_RX = Regex("[✓✔✗✘⚡●•▪▸►★☆►◄↑↓→←✅❌⚠🔥✨🎉💡📍📞💬🎵⏰⏱()«»\\u2066\\u2069]")
    private val MULTI_SPACE_RX = Regex("[ \\t]+")

    fun formatForSpeech(rawDisplayText: String): String {
        if (rawDisplayText.isBlank()) return ""
        var s = normalizeDigitsAndPunctuation(rawDisplayText)
        // Strip emojis, pictographs, variation selectors & checkmarks
        s = stripEmojisAndCheckmarks(s)

        // 1. Numeric Jalali / Gregorian dates
        s = NUMERIC_DATE_RX.replace(s) { m ->
            val y = m.groupValues[1].toInt()
            val mo = m.groupValues[2].toInt()
            val d = m.groupValues[3].toInt()
            val monthName = if (y >= 1700) GREGORIAN_MONTHS[mo] else JALALI_MONTHS[mo]
            formatDateSpoken(d, monthName, y)
        }

        // 2. Year Month Day / Day Month Year
        s = YEAR_MONTH_DAY_RX.replace(s) { m ->
            formatDateSpoken(m.groupValues[3].toInt(), m.groupValues[2], m.groupValues[1].toInt())
        }
        s = DAY_MONTH_YEAR_RX.replace(s) { m ->
            formatDateSpoken(m.groupValues[1].toInt(), m.groupValues[2], m.groupValues[3].toInt())
        }

        // 3. Temperatures & Dollar signs
        s = TEMP_C_RX.replace(s) { m -> "${formatSignedOrDecimal(m.groupValues[1])} درجه سانتی\u200cگراد" }
        s = TEMP_F_RX.replace(s) { m -> "${formatSignedOrDecimal(m.groupValues[1])} درجه فارنهایت" }
        s = DOLLAR_PREFIX_RX.replace(s) { m -> "${formatSignedOrDecimal(m.groupValues[1].replace(",", ""))} دلار" }
        s = DOLLAR_SUFFIX_RX.replace(s) { m -> "${formatSignedOrDecimal(m.groupValues[1].replace(",", ""))} دلار" }

        // 4. Clock times
        s = TIME_RX.replace(s) { m -> formatTime(m.groupValues[1].toInt(), m.groupValues[2].toInt()) }

        // 5. Phones & Shortcodes (BEFORE generic NUMBER_RX so NEVER read as millions/billions!)
        s = IRAN_PHONE_RX.replace(s) { m -> formatPhoneNumber(m.value) }
        s = IRAN_LANDLINE_RX.replace(s) { m -> formatPhoneNumber(m.value) }
        s = FOREIGN_PHONE_RX.replace(s) { m -> formatPhoneNumber(m.value) }
        s = SMS_SHORTCODE_RX.replace(s) { m -> formatShortcode(m.value) }

        // 6. Contextual 4-digit phone endings / codes after "آخرش / شماره / خط / کد"
        s = CONTEXT_SUFFIX_4_RX.replace(s) { m ->
            "${m.groupValues[1]} ${formatLastFourDigits(m.groupValues[2])}"
        }

        // 7. Percentages
        s = PERCENT_RX.replace(s) { m ->
            "${formatSignedOrDecimal(m.groupValues[1].replace(",", ""))} درصد"
        }

        // 8. Negative numbers
        s = NEG_NUM_RX.replace(s) { m ->
            "منفی ${formatSignedOrDecimal(m.groupValues[1].replace(",", ""))}"
        }

        // 9. Decimals (special natural phrasing for .5 -> "و نیم")
        s = DECIMAL_RX.replace(s) { m ->
            formatDecimalWords(m.groupValues[1].replace(",", ""), m.groupValues[2])
        }

        // 10. Integers & comma-grouped currency (long unformatted 8+ digit runs chunk as pairs to avoid "billions")
        s = NUMBER_RX.replace(s) { m ->
            val rawTok = m.groupValues[1]
            val hasCommas = rawTok.contains(',')
            val digits = rawTok.replace(",", "")
            val n = digits.toLongOrNull()
            when {
                !hasCommas && digits.length >= 8 -> formatShortcode(digits)
                n != null && digits.length <= 12 -> numberToWords(n)
                else -> digits.chunked(2).joinToString("، ") { chunk ->
                    if (chunk.length == 2) formatTwoDigitPair(chunk) else DIGIT_WORDS[chunk[0] - '0']
                }
            }
        }

        // Strip stray colon pauses after labels ("تخفیف ۱۵٪: ۷۲۰,۰۰۰" -> "تخفیف ۱۵٪ ۷۲۰,۰۰۰") while keeping HH:MM intact!
        s = s.replace(Regex("(?<!\\d):|:(?!\\d)"), " ")
        // Remove awkward micro-pause commas between a word and a verb (keeps digit-chunk commas like "پنجاه و سه، بیست و شش")
        return s.replace(MULTI_SPACE_RX, " ")
            .replace(Regex("\\s+([،.؟!])"), "$1")
            .trim()
    }

    /** Formats for Piper ONNX TTS with invisible diacritics & homograph/Ezafe disambiguation. */
    fun formatForPiperTts(rawDisplayText: String): String =
        PersianPronunciationEngine.applyForPiper(formatForSpeech(rawDisplayText))

    fun formatDateSpoken(day: Int, monthName: String, year: Int): String {
        val ord = ORDINALS_1_TO_31.getOrElse(day) { numberToWords(day.toLong()) }
        return "$ord $monthName ${numberToWords(year.toLong())}"
    }

    fun formatTime(hour24: Int, minute: Int): String {
        val h = hour24.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val period = when (h) {
            0 -> "شب"
            in 1..4 -> "شب"
            in 5..11 -> "صبح"
            12 -> "ظهر"
            in 13..16 -> "بعدازظهر"
            in 17..19 -> "عصر"
            else -> "شب"
        }
        val h12 = when {
            h == 0 -> 12
            h > 12 -> h - 12
            else -> h
        }
        val hWord = numberToWords(h12.toLong())
        return when (m) {
            0 -> "$hWord $period"
            15 -> "$hWord و ربع $period"
            30 -> "$hWord و نیم $period"
            else -> "$hWord و ${numberToWords(m.toLong())} دقیقه $period"
        }
    }

    fun formatPhoneSuffix(rawDigits: String): String = formatLastFourDigits(rawDigits)

    /**
     * Natural spoken phone suffix for disambiguation:
     *  - "5326" -> "پنجاه و سه، بیست و شش"
     *  - "0402" -> "صفر چهار، صفر دو"
     */
    fun formatLastFourDigits(rawDigits: String): String {
        val clean = normalizeDigitsAndPunctuation(rawDigits).filter { it in '0'..'9' }
        val last4 = if (clean.length > 4) clean.takeLast(4) else clean
        if (last4.length != 4) {
            return last4.map { DIGIT_WORDS[it - '0'] }.joinToString("، ")
        }
        val p1 = formatTwoDigitPair(last4.substring(0, 2))
        val p2 = formatTwoDigitPair(last4.substring(2, 4))
        return "$p1، $p2"
    }

    /**
     * Reads SMS shortcodes cleanly without EVER reading them as millions/billions:
     *  - "30001415" -> "سه هزار، چهارده، پانزده"
     *  - "50004000" -> "پنج هزار، چهل، صفر صفر"
     *  - generic long digits -> 2-digit chunks
     */
    fun formatShortcode(raw: String): String {
        val clean = normalizeDigitsAndPunctuation(raw).filter { it in '0'..'9' }
        if (clean.isEmpty()) return ""
        val noPrefix = if (clean.startsWith("98") && clean.length >= 8) clean.substring(2) else clean
        val knownPrefix = listOf("1000", "2000", "3000", "5000", "9000").firstOrNull { noPrefix.startsWith(it) }
        if (knownPrefix != null && noPrefix.length > 4) {
            val head = numberToWords(knownPrefix.toLong())
            val rest = noPrefix.substring(4).chunked(2).joinToString("، ") { chunk ->
                if (chunk.length == 2) formatTwoDigitPair(chunk) else DIGIT_WORDS[chunk[0] - '0']
            }
            return "$head، $rest"
        }
        return noPrefix.chunked(2).joinToString("، ") { chunk ->
            if (chunk.length == 2) formatTwoDigitPair(chunk) else DIGIT_WORDS[chunk[0] - '0']
        }
    }

    fun formatPhoneNumber(rawPhone: String): String {
        val normalizedRaw = normalizeDigitsAndPunctuation(rawPhone)
        val hasPlus = normalizedRaw.contains('+')
        val clean = normalizedRaw.filter { it in '0'..'9' }
        if (clean.isEmpty()) return ""
        if ((hasPlus && !clean.startsWith("98")) || (clean.startsWith("00") && !clean.startsWith("0098"))) {
            return clean.chunked(2).joinToString("، ") { chunk ->
                if (chunk.length == 2) formatTwoDigitPair(chunk) else DIGIT_WORDS[chunk[0] - '0']
            }
        }
        val local = when {
            clean.startsWith("0098") && clean.length >= 12 -> "0" + clean.substring(4).trimStart('0')
            clean.startsWith("98") && clean.length >= 11 -> "0" + clean.substring(2).trimStart('0')
            else -> clean
        }
        return when {
            local.length == 11 && local.startsWith("09") -> {
                val g1 = formatTwoDigitPair(local.substring(0, 2))
                val g2 = formatTwoDigitPair(local.substring(2, 4))
                val g3 = numberToWords(local.substring(4, 7).toLongOrNull() ?: 0L)
                val g4 = formatTwoDigitPair(local.substring(7, 9))
                val g5 = formatTwoDigitPair(local.substring(9, 11))
                "$g1، $g2، $g3، $g4، $g5"
            }
            local.length == 11 && local.startsWith("0") -> {
                // Landline: 3-digit area code + 2-digit pairs ("02188776655" -> "صفر بیست و یک، هشتاد و هشت، هفتاد و هفت، شصت و شش، پنجاه و پنج")
                val area = "صفر ${formatTwoDigitPair(local.substring(1, 3))}"
                val rest = local.substring(3).chunked(2).joinToString("، ") { chunk ->
                    if (chunk.length == 2) formatTwoDigitPair(chunk) else DIGIT_WORDS[chunk[0] - '0']
                }
                "$area، $rest"
            }
            else -> local.chunked(2).joinToString("، ") { chunk ->
                if (chunk.length == 2) formatTwoDigitPair(chunk) else DIGIT_WORDS[chunk[0] - '0']
            }
        }
    }

    /**
     * Reads OTP verification codes in clean 2-digit natural Persian chunks:
     *  - "458210" -> "چهل و پنج، هشتاد و دو، ده"
     *  - "04821"  -> "صفر چهار، هشتاد و دو، یک"
     */
    fun formatOtpCode(code: String): String {
        val clean = normalizeDigitsAndPunctuation(code).filter { it in '0'..'9' }
        if (clean.isEmpty()) return ""
        return clean.chunked(2).joinToString("، ") { chunk ->
            if (chunk.length == 2) formatTwoDigitPair(chunk) else DIGIT_WORDS[chunk[0] - '0']
        }
    }

    fun numberToWords(value: Long): String {
        if (value == 0L) return "صفر"
        if (value < 0L) return "منفی ${numberToWords(-value)}"

        val parts = ArrayList<String>()
        var rem = value
        val scales = arrayOf(
            1_000_000_000_000L to "تیلیارد",
            1_000_000_000L to "میلیارد",
            1_000_000L to "میلیون",
            1_000L to "هزار",
        )
        for ((div, name) in scales) {
            if (rem >= div) {
                val q = rem / div
                rem %= div
                if (div == 1_000L && q == 1L && parts.isEmpty()) {
                    parts.add("هزار")
                } else {
                    parts.add("${threeDigitsToWords(q.toInt())} $name")
                }
            }
        }
        if (rem > 0L) {
            parts.add(threeDigitsToWords(rem.toInt()))
        }
        return parts.joinToString(" و ")
    }

    private fun threeDigitsToWords(nInput: Int): String {
        var n = nInput
        val out = ArrayList<String>(3)
        if (n >= 100) {
            out.add(HUNDREDS[n / 100])
            n %= 100
        }
        if (n >= 20) {
            out.add(TENS[n / 10])
            n %= 10
        }
        if (n > 0) {
            out.add(UNITS[n])
        }
        return out.joinToString(" و ")
    }

    private fun formatTwoDigitPair(pair: String): String {
        val d1 = pair[0] - '0'
        val d2 = pair[1] - '0'
        return when {
            d1 == 0 && d2 == 0 -> "صفر صفر"
            d1 == 0 -> "صفر ${DIGIT_WORDS[d2]}"
            else -> numberToWords((d1 * 10 + d2).toLong())
        }
    }

    private fun formatSignedOrDecimal(numStr: String): String {
        val neg = numStr.startsWith('-')
        val absStr = if (neg) numStr.substring(1) else numStr
        val body = if (absStr.contains('.')) {
            val (i, f) = absStr.split('.', limit = 2)
            formatDecimalWords(i, f)
        } else {
            numberToWords(absStr.toLongOrNull() ?: 0L)
        }
        return if (neg) "منفی $body" else body
    }

    private fun formatDecimalWords(intStr: String, fracStr: String): String {
        val intWord = numberToWords(intStr.toLongOrNull() ?: 0L)
        if (fracStr == "5") return "$intWord و نیم"
        val fracWord = if (fracStr.startsWith('0') || fracStr.length > 3) {
            fracStr.map { DIGIT_WORDS[it - '0'] }.joinToString(" ")
        } else {
            numberToWords(fracStr.toLongOrNull() ?: 0L)
        }
        return "$intWord ممیز $fracWord"
    }

    private fun stripEmojisAndCheckmarks(input: String): String {
        val cleaned = SYMBOLS_TO_STRIP_RX.replace(input, " ")
        return buildString(cleaned.length) {
            var i = 0
            while (i < cleaned.length) {
                val cp = cleaned.codePointAt(i)
                val skip = cp in 0x1F000..0x1FAFF ||
                    cp in 0x2600..0x27BF ||
                    cp == 0xFE0F ||
                    cp == 0xFE0E ||
                    cp == 0x200D
                if (!skip) appendCodePoint(cp) else append(' ')
                i += Character.charCount(cp)
            }
        }
    }

    private fun normalizeDigitsAndPunctuation(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (c in raw) {
            when (c) {
                in '۰'..'۹' -> sb.append('0' + (c - '۰'))
                in '٠'..'٩' -> sb.append('0' + (c - '٠'))
                '٪' -> sb.append('%')
                '٫' -> sb.append('.')
                '٬' -> sb.append(',')
                '−' -> sb.append('-')
                'ي', 'ى' -> sb.append('ی')
                'ك' -> sb.append('ک')
                'ة' -> sb.append('ه')
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }
}
