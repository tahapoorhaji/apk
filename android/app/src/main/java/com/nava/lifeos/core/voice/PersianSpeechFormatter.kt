package com.nava.lifeos.core.voice

/**
 * Pure-Kotlin Persian TTS text normalizer converting display strings into natural spoken Persian
 * right before sending text to Piper / Android TTS (while keeping crisp display digits on screen!).
 *
 * Handles:
 *  - Jalali & Gregorian numeric/named dates ("1405/04/04" or "1405 تیر 4" -> "چهارم تیر هزار و چهارصد و پنج")
 *  - Natural 12-hour Persian times ("07:30" -> "هفت و نیم صبح", "14:15" -> "دو و ربع بعدازظهر")
 *  - Large numbers, comma-grouped currency, percentages, and decimals
 *  - Iranian phone numbers, OTP codes, and last-4-digit disambiguation pairs ("2822" -> "بیست و هشت، بیست و دو")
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
    private val PERCENT_RX = Regex("(\\d{1,3}(?:,\\d{3})*(?:\\.\\d+)?)\\s*%")
    private val DECIMAL_RX = Regex("(?<!\\d)(\\d{1,3}(?:,\\d{3})*|\\d+)\\.(\\d+)(?!\\d)")
    private val NUMBER_RX = Regex("(?<!\\d)(\\d{1,3}(?:,\\d{3})+|\\d+)(?!\\d)")
    private val MULTI_SPACE_RX = Regex("[ \\t]+")

    fun formatForSpeech(rawDisplayText: String): String {
        if (rawDisplayText.isBlank()) return ""
        var s = normalizeDigitsAndPunctuation(rawDisplayText)

        // 1. Numeric Jalali / Gregorian dates (e.g., 1405/04/04 -> چهارم تیر هزار و چهارصد و پنج)
        s = NUMERIC_DATE_RX.replace(s) { m ->
            val y = m.groupValues[1].toInt()
            val mo = m.groupValues[2].toInt()
            val d = m.groupValues[3].toInt()
            val monthName = if (y >= 1700) GREGORIAN_MONTHS[mo] else JALALI_MONTHS[mo]
            formatDateSpoken(d, monthName, y)
        }

        // 2. Year Month Day (e.g., "1405 تیر 4" -> "چهارم تیر هزار و چهارصد و پنج")
        s = YEAR_MONTH_DAY_RX.replace(s) { m ->
            val y = m.groupValues[1].toInt()
            val monthName = m.groupValues[2]
            val d = m.groupValues[3].toInt()
            formatDateSpoken(d, monthName, y)
        }

        // 3. Day Month Year (e.g., "4 تیر 1405" -> "چهارم تیر هزار و چهارصد و پنج")
        s = DAY_MONTH_YEAR_RX.replace(s) { m ->
            val d = m.groupValues[1].toInt()
            val monthName = m.groupValues[2]
            val y = m.groupValues[3].toInt()
            formatDateSpoken(d, monthName, y)
        }

        // 4. Clock times (e.g., "07:30" -> "هفت و نیم صبح")
        s = TIME_RX.replace(s) { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            formatTime(h, min)
        }

        // 5. Full Iranian mobile phone numbers
        s = IRAN_PHONE_RX.replace(s) { m ->
            formatPhoneNumber(m.value)
        }

        // 6. Percentages (e.g., "15%" -> "پانزده درصد")
        s = PERCENT_RX.replace(s) { m ->
            val rawNum = m.groupValues[1].replace(",", "")
            if (rawNum.contains('.')) {
                val (intPart, fracPart) = rawNum.split('.', limit = 2)
                "${formatDecimalWords(intPart, fracPart)} درصد"
            } else {
                "${numberToWords(rawNum.toLongOrNull() ?: 0L)} درصد"
            }
        }

        // 7. Decimals (e.g., "23.5" -> "بیست و سه ممیز پنج")
        s = DECIMAL_RX.replace(s) { m ->
            val intPart = m.groupValues[1].replace(",", "")
            val fracPart = m.groupValues[2]
            formatDecimalWords(intPart, fracPart)
        }

        // 8. Integers & comma-grouped currency (e.g., "4,800,000" -> "چهار میلیون و هشتصد هزار")
        s = NUMBER_RX.replace(s) { m ->
            val digits = m.groupValues[1].replace(",", "")
            val n = digits.toLongOrNull()
            if (n != null && digits.length <= 12) {
                numberToWords(n)
            } else {
                digits.map { DIGIT_WORDS[it - '0'] }.joinToString(" ")
            }
        }

        return s.replace(MULTI_SPACE_RX, " ").trim()
    }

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

    /**
     * Natural spoken phone suffix for disambiguation:
     *  - "2822" -> "بیست و هشت، بیست و دو"
     *  - "1328" -> "سیزده، بیست و هشت"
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

    fun formatPhoneNumber(rawPhone: String): String {
        val clean = normalizeDigitsAndPunctuation(rawPhone).filter { it in '0'..'9' }
        if (clean.isEmpty()) return ""
        val local = when {
            clean.startsWith("0098") && clean.length >= 13 -> "0" + clean.substring(4)
            clean.startsWith("98") && clean.length == 12 -> "0" + clean.substring(2)
            else -> clean
        }
        return if (local.length == 11 && local.startsWith("09")) {
            val g1 = formatTwoDigitPair(local.substring(0, 2))
            val g2 = formatTwoDigitPair(local.substring(2, 4))
            val g3 = numberToWords(local.substring(4, 7).toLongOrNull() ?: 0L)
            val g4 = formatTwoDigitPair(local.substring(7, 9))
            val g5 = formatTwoDigitPair(local.substring(9, 11))
            "$g1، $g2، $g3، $g4، $g5"
        } else {
            local.chunked(2).joinToString("، ") { chunk ->
                if (chunk.length == 2) formatTwoDigitPair(chunk) else DIGIT_WORDS[chunk[0] - '0']
            }
        }
    }

    /**
     * Reads OTP verification codes digit-by-digit with crisp pauses.
     */
    fun formatOtpCode(code: String): String {
        val clean = normalizeDigitsAndPunctuation(code).filter { it in '0'..'9' }
        return clean.map { DIGIT_WORDS[it - '0'] }.joinToString("، ")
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

    private fun formatDecimalWords(intStr: String, fracStr: String): String {
        val intWord = numberToWords(intStr.toLongOrNull() ?: 0L)
        val fracWord = if (fracStr.startsWith('0') || fracStr.length > 3) {
            fracStr.map { DIGIT_WORDS[it - '0'] }.joinToString(" ")
        } else {
            numberToWords(fracStr.toLongOrNull() ?: 0L)
        }
        return "$intWord ممیز $fracWord"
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
                'ي', 'ى' -> sb.append('ی')
                'ك' -> sb.append('ک')
                'ة' -> sb.append('ه')
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }
}
