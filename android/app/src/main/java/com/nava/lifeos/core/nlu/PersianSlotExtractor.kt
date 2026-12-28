package com.nava.lifeos.core.nlu

import com.nava.lifeos.data.JalaliCalendar
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToLong

enum class MoneyUnit { TOMAN, RIAL, NONE }

data class ParsedPersianAmount(
    val value: Double,
    val unit: MoneyUnit,
) {
    fun toToman(): Long = when (unit) {
        MoneyUnit.RIAL -> (value / 10.0).roundToLong()
        MoneyUnit.TOMAN -> if (value < 1000.0 && value == value.toLong().toDouble()) {
            // Leave explicit small amounts like 250 تومان -> 250; only callers infer if needed
            value.roundToLong()
        } else {
            value.roundToLong()
        }
        MoneyUnit.NONE -> value.roundToLong()
    }

    fun toRial(): Long = when (unit) {
        MoneyUnit.RIAL -> value.roundToLong()
        else -> (value * 10.0).roundToLong()
    }
}

data class CarrierCallSlot(
    val query: String,
    val carrierFilter: String?,
)

data class FlexibleDateTimeSlot(
    val dayOffset: Int,
    val hour: Int,
    val minute: Int,
    val isRelativeDelay: Boolean = false,
    val relativeDelayMinutes: Int = 0,
    val cleanedTitleSource: String = "",
)

/**
 * Rich Persian slot extractor:
 *  - Full port of legacy persianNumbers.ts (compound amounts, preserves "و نیم" after "ساعت").
 *  - Single-shot carrier filter extraction ("به ایرانسل متین زنگ بزن" -> query="متین", carrier="ایرانسل").
 *  - Order-independent Persian date/time parsing ("ساعت ۴ امروز", "فردا ساعت ۱۰", "یک ساعت دیگه", "نیم ساعت بعد", "یه ربع دیگه", "دوشنبه ساعت ۹", "۴ تیر").
 */
object PersianSlotExtractor {

    private val UNITS = mapOf(
        "صفر" to 0.0, "یک" to 1.0, "یکی" to 1.0, "یه" to 1.0, "دو" to 2.0, "سه" to 3.0,
        "چهار" to 4.0, "پنج" to 5.0, "شش" to 6.0, "شیش" to 6.0, "هفت" to 7.0, "هشت" to 8.0,
        "نه" to 9.0, "ده" to 10.0, "یازده" to 11.0, "دوازده" to 12.0, "سیزده" to 13.0,
        "چهارده" to 14.0, "پانزده" to 15.0, "پونزده" to 15.0, "شانزده" to 16.0, "شونزده" to 16.0,
        "هفده" to 17.0, "هجده" to 18.0, "هژده" to 18.0, "نوزده" to 19.0,
    )
    private val TENS = mapOf(
        "بیست" to 20.0, "سی" to 30.0, "چهل" to 40.0, "پنجاه" to 50.0,
        "شصت" to 60.0, "هفتاد" to 70.0, "هشتاد" to 80.0, "نود" to 90.0,
    )
    private val HUNDREDS = mapOf(
        "صد" to 100.0, "یکصد" to 100.0, "دویست" to 200.0, "سیصد" to 300.0, "چهارصد" to 400.0,
        "پانصد" to 500.0, "پونصد" to 500.0, "ششصد" to 600.0, "شیشصد" to 600.0,
        "هفتصد" to 700.0, "هشتصد" to 800.0, "نهصد" to 900.0,
    )
    private val SCALES = mapOf(
        "هزار" to 1_000.0,
        "میلیون" to 1_000_000.0,
        "میلیارد" to 1_000_000_000.0,
    )

    private val CARRIER_SLOT_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("(?<![\\p{L}\\p{N}])(?:خط|شماره)?\\s*(?:همراه\\s*اول|همراه|mci|hamrah(?:\\s*aval)?)(?:ش|اش)?(?![\\p{L}\\p{N}])") to "همراه اول",
        Regex("(?<![\\p{L}\\p{N}])(?:خط|شماره)?\\s*(?:ایرانسل|irancell|mtn)(?:ش|اش)?(?![\\p{L}\\p{N}])") to "ایرانسل",
        Regex("(?<![\\p{L}\\p{N}])(?:خط|شماره)?\\s*(?:رایتل|rightel)(?:ش|اش)?(?![\\p{L}\\p{N}])") to "رایتل",
        Regex("(?<![\\p{L}\\p{N}])(?:خط|شماره)?\\s*(?:شاتل(?:\\s*موبایل)?|shatel)(?:ش|اش)?(?![\\p{L}\\p{N}])") to "شاتل موبایل",
        Regex("(?<![\\p{L}\\p{N}])(?:خط|شماره)?\\s*(?:اپتل|آپتل|aptel)(?:ش|اش)?(?![\\p{L}\\p{N}])") to "آپتل",
        Regex("(?<![\\p{L}\\p{N}])(?:خط|شماره)?\\s*(?:سامانتل|samantel)(?:ش|اش)?(?![\\p{L}\\p{N}])") to "سامانتل",
        Regex("(?<![\\p{L}\\p{N}])(?:خط\\s*ثابت|تلفن\\s*ثابت|ثابت|landline)(?:ش|اش)?(?![\\p{L}\\p{N}])") to "خط ثابت",
        Regex("(?<![\\p{L}\\p{N}])(?:شماره\\s*)?(?:منزل|خونه|خانه|home)(?:ش|اش)?(?![\\p{L}\\p{N}])") to "منزل",
        Regex("(?<![\\p{L}\\p{N}])(?:شماره\\s*)?(?:محل\\s*کار|سر\\s*کار|اداره|شرکت|work)(?:ش|اش)?(?![\\p{L}\\p{N}])") to "محل کار",
    )

    private val WEEKDAY_MAP = mapOf(
        "شنبه" to Calendar.SATURDAY,
        "یکشنبه" to Calendar.SUNDAY,
        "دوشنبه" to Calendar.MONDAY,
        "سه شنبه" to Calendar.TUESDAY,
        "سه‌شنبه" to Calendar.TUESDAY,
        "چهارشنبه" to Calendar.WEDNESDAY,
        "پنجشنبه" to Calendar.THURSDAY,
        "پنج شنبه" to Calendar.THURSDAY,
        "پنج‌شنبه" to Calendar.THURSDAY,
        "جمعه" to Calendar.FRIDAY,
    )

    private val JALALI_MONTH_MAP = mapOf(
        "فروردین" to 1, "اردیبهشت" to 2, "خرداد" to 3, "تیر" to 4,
        "مرداد" to 5, "شهریور" to 6, "مهر" to 7, "ابان" to 8, "آبان" to 8,
        "اذر" to 9, "آذر" to 9, "دی" to 10, "بهمن" to 11, "اسفند" to 12,
    )

    private fun isNumberToken(token: String): Boolean =
        token in UNITS || token in TENS || token in HUNDREDS || token in SCALES ||
            token == "نیم" || token == "ربع" || Regex("^\\d+(?:\\.\\d+)?$").matches(token)

    private fun parseNumberTokens(tokens: List<String>): Double? {
        if (tokens.isEmpty()) return null
        var total = 0.0
        var current = 0.0
        var lastScale = 0.0
        var sawNumber = false

        var idx = 0
        while (idx < tokens.size) {
            val tok = tokens[idx]
            if (tok == "و") {
                idx++
                continue
            }
            if (tok == "نیم" || tok == "ربع") {
                val frac = if (tok == "نیم") 0.5 else 0.25
                if (!sawNumber) {
                    current += frac
                    sawNumber = true
                } else {
                    val nextTok = tokens.getOrNull(idx + 1).orEmpty()
                    when {
                        nextTok in SCALES -> current += frac
                        lastScale > 0 -> total += frac * lastScale
                        else -> current += frac
                    }
                }
                idx++
                continue
            }
            val num = tok.toDoubleOrNull()
            when {
                num != null -> { current += num; sawNumber = true }
                tok in UNITS -> { current += UNITS[tok]!!; sawNumber = true }
                tok in TENS -> { current += TENS[tok]!!; sawNumber = true }
                tok in HUNDREDS -> { current += HUNDREDS[tok]!!; sawNumber = true }
                tok in SCALES -> {
                    val scale = SCALES[tok]!!
                    current = (if (current == 0.0) 1.0 else current) * scale
                    total += current
                    current = 0.0
                    lastScale = scale
                    sawNumber = true
                }
                else -> return null
            }
            idx++
        }

        // Persian colloquial omitted-scale shorthand:
        //  - "چهار میلیون و هشتصد" -> 4,800,000
        //  - "سه میلیارد و دویست"  -> 3,200,000,000
        when {
            lastScale == 1_000_000.0 && current > 0 && current < 1000.0 -> current *= 1_000.0
            lastScale == 1_000_000_000.0 && current > 0 && current < 1000.0 -> current *= 1_000_000.0
        }
        return if (sawNumber) total + current else null
    }

    /**
     * Converts compound spoken Persian numbers, omitted-scale shorthand, decimals ("دو ممیز پنج"),
     * and half/quarter scale phrases ("سه و نیم میلیون", "پنج و ربع میلیون") strictly for math!
     * Stops cleanly at "%" boundaries so "۶۰٪ ۱۵٪ ۴۸۰۰" NEVER collapses together.
     */
    fun replaceCompoundNumbersForMath(normalizedText: String): String {
        val rawWords = normalizedText.split(' ').filter { it.isNotBlank() }
        if (rawWords.isEmpty()) return ""

        // Step A: Collapse "X ممیز Y" decimals first (e.g., "دو ممیز پنج" -> "2.5")
        val stepA = ArrayList<String>(rawWords.size)
        var k = 0
        while (k < rawWords.size) {
            if (k + 2 < rawWords.size && rawWords[k + 1] == "ممیز") {
                val left = parseNumberTokens(listOf(rawWords[k]))
                val right = parseNumberTokens(listOf(rawWords[k + 2]))
                if (left != null && right != null) {
                    val leftStr = left.roundToLong().toString()
                    val rightStr = right.roundToLong().toString()
                    stepA.add("$leftStr.$rightStr")
                    k += 3
                    continue
                }
            }
            stepA.add(rawWords[k])
            k++
        }

        // Step B: Collapse multi-word number phrases while respecting '%' and operators
        val out = ArrayList<String>(stepA.size)
        var i = 0
        while (i < stepA.size) {
            val w = stepA[i]
            val hasPctSuffix = w.endsWith("%")
            if (hasPctSuffix) {
                val core = w.removeSuffix("%")
                val pctVal = if (core.isNotEmpty() && isNumberToken(core)) parseNumberTokens(listOf(core)) else null
                if (pctVal != null) {
                    val asLong = pctVal.roundToLong()
                    out.add("${if (kotlin.math.abs(pctVal - asLong) < 1e-6) asLong.toString() else pctVal.toString()}%")
                } else {
                    out.add(w)
                }
                i++
                continue
            }
            if (!isNumberToken(w)) {
                out.add(w)
                i++
                continue
            }
            // Don't swallow standalone fraction words ("نصف 4800000", "ربع 4000000") unless followed by scale!
            if ((w == "نیم" || w == "ربع") && stepA.getOrNull(i + 1) !in SCALES) {
                out.add(w)
                i++
                continue
            }
            val chunk = ArrayList<String>()
            chunk.add(w)
            var j = i + 1
            while (j < stepA.size) {
                val tok = stepA[j]
                if (tok.endsWith("%")) break
                if (tok == "ربع" && stepA.getOrNull(j + 1) !in SCALES && chunk.none { it in SCALES }) break
                if (isNumberToken(tok)) {
                    // Two consecutive standalone digits without scale ("15 4800") are separate numbers!
                    val prevTok = chunk.last()
                    val prevNum = Regex("^\\d+(?:\\.\\d+)?$").matches(prevTok)
                    val curNum = Regex("^\\d+(?:\\.\\d+)?$").matches(tok)
                    if (prevNum && curNum) break
                    // Two separate non-scale word numbers without "و" ("پانزده درصد..." or "سه چهار") stop cleanly
                    val prevIsScale = prevTok in SCALES
                    val curIsScale = tok in SCALES
                    if (!prevIsScale && !curIsScale && prevTok != "و" && tok != "نیم" && tok != "ربع") break
                    chunk.add(tok)
                    j++
                } else if (tok == "و" && j + 1 < stepA.size && !stepA[j + 1].endsWith("%") && isNumberToken(stepA[j + 1])) {
                    chunk.add("و")
                    j++
                } else {
                    break
                }
            }
            val parsed = parseNumberTokens(chunk)
            if (parsed != null) {
                val asLong = parsed.roundToLong()
                out.add(if (kotlin.math.abs(parsed - asLong) < 1e-6) asLong.toString() else parsed.toString())
                i = j
            } else {
                out.add(w)
                i++
            }
        }
        return out.joinToString(" ")
    }

    /**
     * Converts compound spoken Persian number phrases into digits while preserving "و نیم" after "ساعت".
     */
    fun replaceWordNumbersPreservingTime(normalizedText: String): String {
        val words = normalizedText.split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return ""
        val out = ArrayList<String>(words.size)
        var i = 0
        while (i < words.size) {
            val w = words[i]
            if (!isNumberToken(w) || w == "نیم") {
                out.add(w)
                i++
                continue
            }
            if (w == "یه") {
                val next = words.getOrNull(i + 1).orEmpty()
                if (!Regex("^(?:ساعت|دقیقه|دقه|ربع|ثانیه|روز|هفته|هزار|میلیون|میلیارد|صد|و)$").matches(next) && !isNumberToken(next)) {
                    out.add(w)
                    i++
                    continue
                }
            }
            val prev = out.lastOrNull().orEmpty()
            val isTimeContext = prev == "ساعت"
            val chunk = ArrayList<String>()
            chunk.add(w)
            var j = i + 1
            while (j < words.size) {
                val tok = words[j]
                if (tok == "نیم" && isTimeContext) break
                if (tok == "و" && words.getOrNull(j + 1) == "نیم" && isTimeContext) break
                if (isNumberToken(tok)) {
                    chunk.add(tok)
                    j++
                } else if (tok == "و" && j + 1 < words.size && isNumberToken(words[j + 1])) {
                    chunk.add("و")
                    j++
                } else {
                    break
                }
            }
            // Don't collapse bare "میلیون"/"هزار" without preceding digit inside discount sentences
            val parsed = parseNumberTokens(chunk)
            if (parsed != null) {
                val asLong = parsed.roundToLong()
                out.add(if (parsed == asLong.toDouble()) asLong.toString() else parsed.toString())
                i = j
            } else {
                out.add(w)
                i++
            }
        }
        return out.joinToString(" ")
    }

    /**
     * Parses compound monetary amounts like "چهار میلیون و هشتصد هزار تومن", "۲ میلیون و ۵۰۰", "۱.۵ میلیون ریال".
     */
    fun parseCompoundPersianAmount(rawText: String): ParsedPersianAmount? {
        val cleaned = PersianNormalizer.normalizeBasic(rawText)
            .replace(",", "")
            .replace("٬", "")
            .replace("،", "")
            .replace(Regex("(?<![\\p{L}\\p{N}])ملیون(?![\\p{L}\\p{N}])"), "میلیون")
            .replace(Regex("(?<![\\p{L}\\p{N}])ملیارد(?![\\p{L}\\p{N}])"), "میلیارد")
            .replace(Regex("(?<![\\p{L}\\p{N}])پونصد(?![\\p{L}\\p{N}])"), "پانصد")
        val withDigits = replaceCompoundNumbersForMath(cleaned)

        val decMillion = Regex("(\\d+(?:\\.\\d+)?)\\s*میلیون(?:\\s*و\\s*(\\d+))?").find(withDigits)
        val decThousand = Regex("(\\d+(?:\\.\\d+)?)\\s*هزار").find(withDigits)
        val decBillion = Regex("(\\d+(?:\\.\\d+)?)\\s*میلیارد").find(withDigits)

        val value: Double? = when {
            decBillion != null -> decBillion.groupValues[1].toDoubleOrNull()?.times(1_000_000_000.0)
            decMillion != null -> {
                val base = decMillion.groupValues[1].toDoubleOrNull()?.times(1_000_000.0) ?: 0.0
                val tail = decMillion.groupValues[2].toDoubleOrNull() ?: 0.0
                base + if (tail in 1.0..999.0) tail * 1000.0 else tail
            }
            decThousand != null -> decThousand.groupValues[1].toDoubleOrNull()?.times(1_000.0)
            else -> Regex("(\\d+(?:\\.\\d+)?)").find(withDigits)?.groupValues?.get(1)?.toDoubleOrNull()
        }

        if (value == null || !value.isFinite() || value <= 0.0) return null
        val hasToman = Regex("تومان|تومن").containsMatchIn(withDigits)
        val hasRial = Regex("ریال|ريال").containsMatchIn(withDigits) && !hasToman
        val unit = when {
            hasToman -> MoneyUnit.TOMAN
            hasRial -> MoneyUnit.RIAL
            else -> MoneyUnit.NONE
        }
        return ParsedPersianAmount(value, unit)
    }

    /**
     * Extracts carrier preference directly from single-shot calls:
     * "ایرانسل متین" -> CarrierCallSlot(query = "متین", carrierFilter = "ایرانسل")
     * "خط همراه اول علی" -> CarrierCallSlot(query = "علی", carrierFilter = "همراه اول")
     */
    fun extractCarrierFilter(rawTarget: String): CarrierCallSlot {
        var cleaned = rawTarget.trim()
        var foundCarrier: String? = null
        for ((rx, canonical) in CARRIER_SLOT_PATTERNS) {
            if (rx.containsMatchIn(cleaned)) {
                foundCarrier = canonical
                cleaned = rx.replace(cleaned, " ")
                break
            }
        }
        cleaned = cleaned
            .replace(Regex("(?<![\\p{L}\\p{N}])(?:خط|شماره|از|روی|به|با|را)(?![\\p{L}\\p{N}])"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return CarrierCallSlot(query = cleaned, carrierFilter = foundCarrier)
    }

    /**
     * Parses flexible Persian date/time expressions in ANY word order:
     * "ساعت ۴ امروز", "فردا ساعت ۱۰", "یک ساعت دیگه", "نیم ساعت بعد", "یه ربع دیگه",
     * "دوشنبه ساعت ۹", "۴ تیر".
     */
    fun extractFlexibleDateTime(
        rawInput: String,
        nowCal: Calendar = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran")),
    ): FlexibleDateTimeSlot? {
        val text = PersianNormalizer.prepareForNlu(rawInput)
        val displayText = PersianNormalizer.prepareForNlu(rawInput, preserveAlefMadda = true)

        // 1. Relative delays: "نیم ساعت دیگه", "یه ربع دیگه", "یک ساعت دیگه", "30 دقیقه بعد"
        if (Regex("نیم\\s*ساعت\\s*(?:دیگه|دیگر|بعد)").containsMatchIn(text)) {
            val target = (nowCal.clone() as Calendar).apply { add(Calendar.MINUTE, 30) }
            val title = displayText.replace(Regex("نیم\\s*ساعت\\s*(?:دیگه|دیگر|بعد)"), " ").replace(Regex("\\s+"), " ").trim()
            return FlexibleDateTimeSlot(0, target.get(Calendar.HOUR_OF_DAY), target.get(Calendar.MINUTE), true, 30, title)
        }
        if (Regex("(?:1|یه|یک)?\\s*ربع\\s*(?:ساعت\\s*)?(?:دیگه|دیگر|بعد)").containsMatchIn(text)) {
            val target = (nowCal.clone() as Calendar).apply { add(Calendar.MINUTE, 15) }
            val title = displayText.replace(Regex("(?:1|یه|یک)?\\s*ربع\\s*(?:ساعت\\s*)?(?:دیگه|دیگر|بعد)"), " ").replace(Regex("\\s+"), " ").trim()
            return FlexibleDateTimeSlot(0, target.get(Calendar.HOUR_OF_DAY), target.get(Calendar.MINUTE), true, 15, title)
        }
        Regex("(\\d+)\\s*(ساعت|دقیقه)\\s*(?:دیگه|دیگر|بعد)").find(text)?.let { m ->
            val n = m.groupValues[1].toIntOrNull() ?: return@let
            val mins = if (m.groupValues[2] == "ساعت") n * 60 else n
            val target = (nowCal.clone() as Calendar).apply { add(Calendar.MINUTE, mins) }
            val title = displayText.replace(Regex("\\d+\\s*(?:ساعت|دقیقه)\\s*(?:دیگه|دیگر|بعد)"), " ").replace(Regex("\\s+"), " ").trim()
            return FlexibleDateTimeSlot(0, target.get(Calendar.HOUR_OF_DAY), target.get(Calendar.MINUTE), true, mins, title)
        }

        // 2. Determine dayOffset (relative words, weekday names, or Jalali day+month)
        var dayOffset: Int? = when {
            text.contains("پس فردا") -> 2
            text.contains("فردا") -> 1
            text.contains("امروز") -> 0
            else -> null
        }

        if (dayOffset == null) {
            for ((wdName, calDay) in WEEKDAY_MAP) {
                if (PersianNormalizer.containsWholeWord(text, wdName)) {
                    val todayWd = nowCal.get(Calendar.DAY_OF_WEEK)
                    var diff = calDay - todayWd
                    if (diff <= 0) diff += 7
                    dayOffset = diff
                    break
                }
            }
        }

        if (dayOffset == null) {
            val monthAlt = JALALI_MONTH_MAP.keys.joinToString("|") { Regex.escape(it) }
            Regex("(?<!\\d)(0?[1-9]|[12]\\d|3[01])\\s+($monthAlt)(?![\\p{L}\\p{N}])").find(text)?.let { m ->
                val targetDay = m.groupValues[1].toIntOrNull() ?: return@let
                val targetMonth = JALALI_MONTH_MAP[m.groupValues[2]] ?: return@let
                val todayJ = JalaliCalendar.fromCalendar(nowCal)
                dayOffset = estimateJalaliDayOffset(todayJ.year, todayJ.month, todayJ.day, targetMonth, targetDay)
            }
        }

        // 3. Extract time in ANY position ("ساعت 4", "4:30", "ربع به 9", "ساعت 7 و نیم")
        val hasHour = Regex("ساعت\\s*\\d{1,2}|\\d{1,2}:\\d{2}|ربع\\s+به\\s+\\d{1,2}").containsMatchIn(text)
        if (dayOffset == null && !hasHour) return null

        var hour = 9
        var minute = 0
        val qTo = Regex("ربع\\s+به\\s+(\\d{1,2})").find(text)
        val hm = Regex("(?:ساعت\\s*)?(\\d{1,2})(?::(\\d{2}))?").find(text)
        if (qTo != null) {
            val h = (qTo.groupValues[1].toIntOrNull() ?: 9).coerceIn(1, 23)
            hour = if (h == 0) 23 else h - 1
            minute = 45
        } else if (hm != null && hasHour) {
            hour = (hm.groupValues[1].toIntOrNull() ?: 9).coerceIn(0, 23)
            minute = (hm.groupValues[2].toIntOrNull() ?: 0).coerceIn(0, 59)
            if (text.contains("و نیم")) minute = 30
            else if (text.contains("و ربع")) minute = 15
        }

        if (Regex("عصر|شب|بعدازظهر|بعد از ظهر|pm").containsMatchIn(text) && hour < 12) hour += 12
        else if (!Regex("صبح|am").containsMatchIn(text) && hasHour && hour in 1..6) hour += 12
        if (Regex("صبح|am").containsMatchIn(text) && hour == 12) hour = 0

        val weekdayAlt = WEEKDAY_MAP.keys.joinToString("|") { Regex.escape(it) }
        val monthAlt = JALALI_MONTH_MAP.keys.joinToString("|") { Regex.escape(it) }
        val title = displayText
            .replace(Regex("(?<![\\p{L}\\p{N}])(?:پس فردا|فردا|امروز|ساعت\\s*\\d{1,2}(?::\\d{2})?|ربع به \\d{1,2}|و نیم|و ربع|عصر|شب|صبح|بعدازظهر|بعد از ظهر|بذار|بگذار|ثبت کن|توی تقویم|در تقویم|تقویم|را|$weekdayAlt|\\d{1,2}\\s+(?:$monthAlt))(?![\\p{L}\\p{N}])"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        return FlexibleDateTimeSlot(
            dayOffset = dayOffset ?: 0,
            hour = hour.coerceIn(0, 23),
            minute = minute.coerceIn(0, 59),
            cleanedTitleSource = title,
        )
    }

    private fun estimateJalaliDayOffset(jy: Int, jm: Int, jd: Int, targetM: Int, targetD: Int): Int {
        fun doy(m: Int, d: Int): Int = if (m <= 6) (m - 1) * 31 + d else 186 + (m - 7) * 30 + d
        val cur = doy(jm, jd)
        var tgt = doy(targetM, targetD)
        if (tgt < cur) {
            val yearDays = if ((jy % 33) in setOf(1, 5, 9, 13, 17, 22, 26, 30)) 366 else 365
            tgt += yearDays
        }
        return (tgt - cur).coerceIn(0, 366)
    }
}
