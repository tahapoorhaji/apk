package com.nava.lifeos.core.nlu

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Complete, zero-eval Persian number, percentage, discount, tax & spoken arithmetic evaluator.
 *
 * Handles:
 *  - Multi-scale compound Persian numbers ("چهار میلیون و هشتصد هزار" -> 4,800,000)
 *  - Colloquial omitted-scale shorthand ("چهار میلیون و هشتصد" -> 4,800,000; "سه میلیارد و دویست" -> 3,200,000,000)
 *  - Half/quarter/decimal phrases ("سه و نیم میلیون" -> 3,500,000; "پنج و ربع میلیون" -> 5,250,000; "4.8 میلیون")
 *  - Chained / nested percentages ("۶۰٪ ۱۵٪ ۴۸۰۰" / "۶۰ درصد از ۱۵ درصد ۴۸۰۰" -> 432)
 *  - Single & stacked discounts ("پانزده درصد تخفیف روی چهار میلیون و هشتصد هزار تومان" -> 4,080,000, saved 720,000)
 *  - Tax / markup / profit ("۹ درصد مالیات روی دو میلیون و پانصد هزار تومن" -> 2,725,000)
 *  - Multiplier + discount combos ("دو تا ۳۵۰ هزار تومن با ۱۰ درصد تخفیف" -> 630,000)
 *  - Reverse percentage ("۷۲۰ هزار تومن چند درصد ۴ میلیون و ۸۰۰ هزار تومنه" -> 15%)
 *  - Fractions ("نصف چهار میلیون و هشتصد" -> 2,400,000)
 *  - Spoken operators & safe recursive-descent arithmetic with precedence
 *  - RTL-safe Persian formatting (zero reversed parentheses or redundant ".0")
 */
object PersianMathEvaluator {

    data class MathResult(
        val expression: String,
        val value: Double,
        val formattedFa: String,
        val formattedEn: String,
        val secondaryValue: Double? = null,
        val secondaryLabelFa: String? = null,
    )

    private const val LRI = "\u2066"
    private const val PDI = "\u2069"

    private val NUM_TOK = "(?:\\d+(?:\\.\\d+)?)"
    private val UNIT_WORDS_RX = Regex("(?<![\\p{L}\\p{N}])(?:تومان|تومن|ریال|ريال|دلار|یورو)(?![\\p{L}\\p{N}])")

    private val WHAT_PERCENT_RX = Regex(
        "($NUM_TOK)\\s+چند\\s*%\\s*(?:از\\s+|روی\\s+)?($NUM_TOK)"
    )

    private val FRACTION_OF_RX = Regex(
        "(?<![\\p{L}\\p{N}])(نصف|یک\\s+سوم|ثلث|یک\\s+چهارم|ربع|دو\\s+سوم|سه\\s+چهارم)(?![\\p{L}\\p{N}])\\s*(?:از\\s+)?($NUM_TOK)"
    )

    // Multiplier + optional discount: "2 تا 350000 با 10% تخفیف" or "2 تا 350000"
    private val MULTIPLIER_DISCOUNT_RX = Regex(
        "($NUM_TOK)\\s*(?:تا|عدد|بسته|پرس|دونه|برابر)\\s*($NUM_TOK)\\s+(?:با\\s+)?($NUM_TOK)\\s*%\\s*(تخفیف|مالیات|سود|افزایش)"
    )

    // Successive / stacked discounts: "10% و بعد 5% تخفیف روی 2000000" or "10% و 5% تخفیف روی 2000000"
    private val STACKED_DISCOUNT_RX = Regex(
        "((?:$NUM_TOK\\s*%\\s*(?:و\\s*(?:بعد(?:ش)?\\s*)?|بعد(?:ش)?\\s*|سپس\\s*)?){2,})\\s*تخفیف\\s*(?:روی|از|برای)?\\s*($NUM_TOK)"
    )

    // Single discount: "15% تخفیف روی 4800000" OR "4800000 با 15% تخفیف"
    private val DISCOUNT_PREFIX_RX = Regex(
        "($NUM_TOK)\\s*%\\s*(?:تخفیف|کسر|آف|off)\\s*(?:روی|از|برای|به)?\\s*($NUM_TOK)"
    )
    private val DISCOUNT_SUFFIX_RX = Regex(
        "($NUM_TOK)\\s+(?:با\\s+|منهای\\s+)?($NUM_TOK)\\s*%\\s*(?:تخفیف|کسر|آف|off)"
    )

    // Tax / markup / profit / increase: "9% مالیات روی 2500000" OR "2500000 با 9% مالیات"
    private val MARKUP_PREFIX_RX = Regex(
        "($NUM_TOK)\\s*%\\s*(مالیات|سود|افزایش|کارمزد|ارزش\\s*افزوده|اضافه)\\s*(?:روی|از|به|برای)?\\s*($NUM_TOK)"
    )
    private val MARKUP_SUFFIX_RX = Regex(
        "($NUM_TOK)\\s+(?:با\\s+|بعلاوه\\s+|به\\s+اضافه\\s+)?($NUM_TOK)\\s*%\\s*(مالیات|سود|افزایش|کارمزد|ارزش\\s*افزوده)"
    )

    // Chained or single percentages of a value: "60% 15% 4800", "60% از 15% 4800", "15% 4800"
    private val CHAINED_PERCENT_OF_RX = Regex(
        "((?:$NUM_TOK\\s*%\\s*(?:از|روی|در|ضربدر|×|\\*|و)?\\s*)+)($NUM_TOK)"
    )

    private val PURE_MULT_RX = Regex(
        "^\\s*($NUM_TOK)\\s*(?:تا|عدد|برابر)\\s*($NUM_TOK)\\s*$"
    )

    private val NON_MATH_GUARD_RX = Regex(
        "(?<![\\p{L}\\p{N}])(?:ساعت|آلارم|الارم|بیدار|تایمر|تمرکز|پومودورو|زنگ|پیامک|اس\\s*ام\\s*اس|تماس|قرار|جلسه|رویداد|تقویم|دقیقه|ثانیه|فردا|امروز|دیروز|نور|صدا|ولوم|روشنایی|شارژ|باتری|هوا|مخاطب|یادداشت|ببر|بریم|برو|کیلومتر|متر|کیلوگرم|گرم|گیگابایت|مگابایت|سلسیوس|فارنهایت|مایل|پوند)(?![\\p{L}\\p{N}])"
    )

    private val MATH_FILLER_RX = Regex(
        "(?<![\\p{L}\\p{N}])(?:چقدر\\s*میشه|چقدر\\s*می\\s*شود|چقدره|چنده|میشه|می\\s*شود|حساب\\s*کن|محاسبه\\s*کن|برام|برای\\s*من|بگو|لطفا|لطفاً|تومان|تومن|ریال|ريال|است|هست|میشود)(?![\\p{L}\\p{N}])"
    )

    fun tryEvaluate(rawInput: String): MathResult? {
        if (rawInput.isBlank()) return null

        // Guard out alarm/call/brightness/unit sentences before math extraction
        val basicCheck = PersianNormalizer.normalizeBasic(rawInput)
        if (NON_MATH_GUARD_RX.containsMatchIn(basicCheck)) return null

        val prepped = preprocessMathText(rawInput)
        if (prepped.isEmpty()) return null

        // 1. Reverse percent: "720000 چند درصد 4800000"
        WHAT_PERCENT_RX.find(prepped)?.let { m ->
            val part = m.groupValues[1].toDoubleOrNull() ?: return@let
            val total = m.groupValues[2].toDoubleOrNull() ?: return@let
            if (total == 0.0) return@let
            val pct = (part / total) * 100.0
            val pctEn = formatPercent(pct)
            val pctFa = PersianNormalizer.toPersianDigits(pctEn)
            return MathResult(
                expression = "$LRI${formatEn(part)} / ${formatEn(total)}$PDI",
                value = pct,
                formattedFa = "$pctFa درصد",
                formattedEn = "$pctEn%",
            )
        }

        // 2. Fraction of value: "نصف 4800000"
        FRACTION_OF_RX.find(prepped)?.let { m ->
            val word = m.groupValues[1].replace(Regex("\\s+"), " ")
            val base = m.groupValues[2].toDoubleOrNull() ?: return@let
            val factor = when (word) {
                "نصف" -> 0.5
                "یک سوم", "ثلث" -> 1.0 / 3.0
                "یک چهارم", "ربع" -> 0.25
                "دو سوم" -> 2.0 / 3.0
                "سه چهارم" -> 0.75
                else -> return@let
            }
            val result = base * factor
            val fmtEn = formatEn(result)
            val fmtFa = formatFa(result)
            return MathResult(
                expression = "$LRI${formatEn(base)} × $word$PDI",
                value = result,
                formattedFa = fmtFa,
                formattedEn = fmtEn,
            )
        }

        // 3. Multiplier + Discount / Tax combo: "2 تا 350000 با 10% تخفیف"
        MULTIPLIER_DISCOUNT_RX.find(prepped)?.let { m ->
            val count = m.groupValues[1].toDoubleOrNull() ?: return@let
            val unitPrice = m.groupValues[2].toDoubleOrNull() ?: return@let
            val pct = m.groupValues[3].toDoubleOrNull() ?: return@let
            val kind = m.groupValues[4]
            val base = count * unitPrice
            val delta = base * (pct / 100.0)
            val isDiscount = kind == "تخفیف"
            val finalVal = if (isDiscount) base - delta else base + delta
            val pctLabel = PersianNormalizer.toPersianDigits(formatPercent(pct)) + "٪"
            val kindLabel = if (isDiscount) "تخفیف" else kind
            return MathResult(
                expression = if (isDiscount) "$LRI${formatEn(count)}×${formatEn(unitPrice)} − ${formatPercent(pct)}%$PDI"
                else "$LRI${formatEn(count)}×${formatEn(unitPrice)} + ${formatPercent(pct)}%$PDI",
                value = finalVal,
                formattedFa = "مبلغ نهایی: ${formatFa(finalVal)} • $kindLabel $pctLabel: ${formatFa(delta)}",
                formattedEn = "${formatEn(finalVal)} (${formatPercent(pct)}% ${if (isDiscount) "off" else "added"}: ${formatEn(delta)})",
                secondaryValue = delta,
                secondaryLabelFa = "$kindLabel $pctLabel",
            )
        }

        // 4. Stacked / successive discounts: "10% و بعد 5% تخفیف روی 2000000"
        STACKED_DISCOUNT_RX.find(prepped)?.let { m ->
            val pctChain = Regex(NUM_TOK).findAll(m.groupValues[1])
                .mapNotNull { it.value.toDoubleOrNull() }
                .toList()
            val base = m.groupValues[2].toDoubleOrNull() ?: return@let
            if (pctChain.size < 2) return@let
            var finalVal = base
            for (p in pctChain) {
                finalVal *= (1.0 - p / 100.0)
            }
            val saved = base - finalVal
            val chainLabelEn = pctChain.joinToString(" + ") { "${formatPercent(it)}%" }
            val chainLabelFa = pctChain.joinToString(" و ") { "${PersianNormalizer.toPersianDigits(formatPercent(it))}٪" }
            return MathResult(
                expression = "$LRI${formatEn(base)} − [$chainLabelEn]$PDI",
                value = finalVal,
                formattedFa = "مبلغ نهایی: ${formatFa(finalVal)} • مجموع تخفیف $chainLabelFa: ${formatFa(saved)}",
                formattedEn = "${formatEn(finalVal)} (total saved: ${formatEn(saved)})",
                secondaryValue = saved,
                secondaryLabelFa = "تخفیف $chainLabelFa",
            )
        }

        // 5. Single discount (prefix & suffix forms)
        val discMatch = DISCOUNT_PREFIX_RX.find(prepped)?.let {
            Triple(it.groupValues[1].toDoubleOrNull(), it.groupValues[2].toDoubleOrNull(), true)
        } ?: DISCOUNT_SUFFIX_RX.find(prepped)?.let {
            Triple(it.groupValues[2].toDoubleOrNull(), it.groupValues[1].toDoubleOrNull(), true)
        }
        if (discMatch != null && discMatch.first != null && discMatch.second != null) {
            val pct = discMatch.first!!
            val base = discMatch.second!!
            val saved = base * (pct / 100.0)
            val finalVal = base - saved
            val pctEn = formatPercent(pct)
            val pctFa = "${PersianNormalizer.toPersianDigits(pctEn)}٪"
            return MathResult(
                expression = "$LRI${formatEn(base)} − $pctEn%$PDI",
                value = finalVal,
                formattedFa = "مبلغ نهایی: ${formatFa(finalVal)} • تخفیف $pctFa: ${formatFa(saved)}",
                formattedEn = "${formatEn(finalVal)} ($pctEn% off: ${formatEn(saved)})",
                secondaryValue = saved,
                secondaryLabelFa = "تخفیف $pctFa",
            )
        }

        // 6. Tax / markup / profit / increase
        val markupMatch = MARKUP_PREFIX_RX.find(prepped)?.let {
            Triple(it.groupValues[1].toDoubleOrNull(), it.groupValues[3].toDoubleOrNull(), it.groupValues[2])
        } ?: MARKUP_SUFFIX_RX.find(prepped)?.let {
            Triple(it.groupValues[2].toDoubleOrNull(), it.groupValues[1].toDoubleOrNull(), it.groupValues[3])
        }
        if (markupMatch != null && markupMatch.first != null && markupMatch.second != null) {
            val pct = markupMatch.first!!
            val base = markupMatch.second!!
            val kindRaw = markupMatch.third.replace(Regex("\\s+"), " ").trim()
            val kindFa = if (kindRaw == "روی" || kindRaw == "اضافه") "افزایش" else kindRaw
            val added = base * (pct / 100.0)
            val finalVal = base + added
            val pctEn = formatPercent(pct)
            val pctFa = "${PersianNormalizer.toPersianDigits(pctEn)}٪"
            return MathResult(
                expression = "$LRI${formatEn(base)} + $pctEn%$PDI",
                value = finalVal,
                formattedFa = "مبلغ نهایی: ${formatFa(finalVal)} • $kindFa $pctFa: ${formatFa(added)}",
                formattedEn = "${formatEn(finalVal)} (+$pctEn%: ${formatEn(added)})",
                secondaryValue = added,
                secondaryLabelFa = "$kindFa $pctFa",
            )
        }

        // 7. Chained OR single percentage of value ("60% 15% 4800", "60% از 15% 4800", "15% 4800")
        CHAINED_PERCENT_OF_RX.find(prepped)?.let { m ->
            val pctTokens = Regex(NUM_TOK).findAll(m.groupValues[1])
                .mapNotNull { it.value.toDoubleOrNull() }
                .toList()
            val base = m.groupValues[2].toDoubleOrNull() ?: return@let
            if (pctTokens.isEmpty()) return@let
            var res = base
            for (p in pctTokens) {
                res *= (p / 100.0)
            }
            val exprPct = pctTokens.joinToString(" × ") { "${formatPercent(it)}%" }
            return MathResult(
                expression = "$LRI$exprPct × ${formatEn(base)}$PDI",
                value = res,
                formattedFa = formatFa(res),
                formattedEn = formatEn(res),
            )
        }

        // 8. Pure spoken multiplier: "2 تا 350000" or "3 برابر 250000"
        val cleanedNoFiller = MATH_FILLER_RX.replace(prepped, " ").replace(Regex("\\s+"), " ").trim()
        PURE_MULT_RX.find(cleanedNoFiller)?.let { m ->
            val a = m.groupValues[1].toDoubleOrNull() ?: return@let
            val b = m.groupValues[2].toDoubleOrNull() ?: return@let
            val res = a * b
            return MathResult(
                expression = "$LRI${formatEn(a)} × ${formatEn(b)}$PDI",
                value = res,
                formattedFa = formatFa(res),
                formattedEn = formatEn(res),
            )
        }

        // 9. Replace remaining spoken multiplier ("2 تا 350000 + 100000") inside general arithmetic
        val arithPrep = cleanedNoFiller
            .replace(Regex("($NUM_TOK)\\s*(?:تا|عدد|برابر)\\s*($NUM_TOK)"), "$1*$2")
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")

        // Safety: reject sentences that still contain arbitrary Persian words (prevents accidental phone/chat math)
        if (Regex("[\\p{L}&&[^eE]]").containsMatchIn(arithPrep)) return null

        val expr = arithPrep.filter { it in '0'..'9' || it in "+-*/(). " }.trim()
        if (!expr.any { it in "+-*/" } || !expr.any { it in '0'..'9' }) return null
        val value = runCatching { Parser(expr).parse() }.getOrNull() ?: return null
        if (!value.isFinite()) return null
        return MathResult(
            expression = "$LRI$expr$PDI",
            value = value,
            formattedFa = formatFa(value),
            formattedEn = formatEn(value),
        )
    }

    /**
     * Converts raw Persian/mixed math text into clean normalized digits + canonical symbols
     * BEFORE running percentage/discount/arithmetic patterns, preserving ALL scales & decimals!
     */
    internal fun preprocessMathText(raw: String): String {
        // 1. Convert Persian/Arabic digits, normalize decimal/percent/operator symbols, remove thousands commas
        val sb = StringBuilder(raw.length)
        for (c in raw) {
            when (c) {
                in '۰'..'۹' -> sb.append('0' + (c - '۰'))
                in '٠'..'٩' -> sb.append('0' + (c - '٠'))
                '٪', '%' -> sb.append(" % ")
                '٫' -> sb.append('.')
                '٬', ',' -> { /* drop thousands separator */ }
                'ي', 'ى', 'ئ' -> sb.append('ی')
                'ك' -> sb.append('ک')
                'أ', 'إ', 'آ' -> sb.append('ا')
                'ة', 'ۀ' -> sb.append('ه')
                'ؤ' -> sb.append('و')
                '×' -> sb.append(" * ")
                '÷' -> sb.append(" / ")
                '−' -> sb.append(" - ")
                '\u200C' -> sb.append(' ')
                else -> sb.append(c)
            }
        }
        var s = sb.toString()
            .replace(Regex("[\u200B\u200D-\u200F\u202A-\u202E\u2066-\u2069\uFEFF\u064B-\u065F\u0670\u0640]"), "")
            .replace(Regex("[؟!،؛…]+"), " ")
            // Keep decimals between digits; strip other dots
            .replace(Regex("(?<!\\d)\\.(?!\\d)|(?<!\\d)\\.|\\.(?!\\d)"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .lowercase(java.util.Locale.ROOT)

        // 2. Canonicalize common Persian ASR slips & math keywords
        s = s
            .replace(Regex("(?<![\\p{L}\\p{N}])ملیون(?![\\p{L}\\p{N}])"), "میلیون")
            .replace(Regex("(?<![\\p{L}\\p{N}])ملیارد(?![\\p{L}\\p{N}])"), "میلیارد")
            .replace(Regex("(?<![\\p{L}\\p{N}])پونصد(?![\\p{L}\\p{N}])"), "پانصد")
            .replace(Regex("(?<![\\p{L}\\p{N}])شیشصد(?![\\p{L}\\p{N}])"), "ششصد")
            .replace(Regex("(?<![\\p{L}\\p{N}])پونزده(?![\\p{L}\\p{N}])"), "پانزده")
            .replace(Regex("(?<![\\p{L}\\p{N}])شونزده(?![\\p{L}\\p{N}])"), "شانزده")
            .replace(Regex("(?<![\\p{L}\\p{N}])هژده(?![\\p{L}\\p{N}])"), "هجده")
            .replace(Regex("(?<![\\p{L}\\p{N}])شیش(?![\\p{L}\\p{N}])"), "شش")
            .replace(Regex("(?<![\\p{L}\\p{N}])ضرب\\s*در(?![\\p{L}\\p{N}])"), " * ")
            .replace(Regex("(?<![\\p{L}\\p{N}])تقسیم\\s*بر(?![\\p{L}\\p{N}])"), " / ")
            .replace(Regex("(?<![\\p{L}\\p{N}])(?:به\\s*اضافه|بعلاوه|جمع\\s*با|با\\s*جمع|به\\s*علاوه)(?![\\p{L}\\p{N}])"), " + ")
            .replace(Regex("(?<![\\p{L}\\p{N}])(?:منهای|منها|کم\\s*کن)(?![\\p{L}\\p{N}])"), " - ")
            .replace(Regex("(?<![\\p{L}\\p{N}])درصد(?![\\p{L}\\p{N}])"), " % ")
            .replace(Regex("(?<![\\p{L}\\p{N}])ممیز(?![\\p{L}\\p{N}])"), " ممیز ")
            // Detach currency labels cleanly so they don't glue to numbers
            .replace(UNIT_WORDS_RX, " ")
            // Normalize trailing "تومنه"/"ریاله"/"چند درصده" (kasra already stripped above!)
            .replace(Regex("(?<![\\p{L}\\p{N}])(?:تومنه|تومانه|ریاله|چند\\s*درصده)(?![\\p{L}\\p{N}])")) { m ->
                if (m.value.contains("درصد")) "چند %" else " "
            }
            .replace(Regex("(?<![\\p{L}\\p{N}])رو(?![\\p{L}\\p{N}])"), "روی")
            .replace(Regex("\\s+"), " ")
            .trim()

        // 3. Convert spoken multi-scale compound numbers (INCLUDING omitted-scale shorthand, نیم, ربع, ممیز!)
        //    NOTE: "%" stays space-separated here so "پانزده %" -> "15 %" and "شصت % پانزده %" -> "60 % 15 %"
        s = PersianSlotExtractor.replaceCompoundNumbersForMath(s)

        // 4. Glue "%" back onto its preceding number ("15 %" -> "15%", "چند %" -> "چند%")
        s = s.replace(Regex("(\\d+(?:\\.\\d+)?)\\s*%"), "$1%")
            .replace(Regex("(?<![\\p{L}\\p{N}])چند\\s*%"), "چند%")

        // 5. Handle trailing "هزار"/"میلیون"/"میلیارد" attached to decimals (e.g. "4.8 میلیون" -> "4800000")
        s = Regex("($NUM_TOK)\\s*(میلیارد|میلیون|هزار)(?![\\p{L}\\p{N}])").replace(s) { m ->
            val v = m.groupValues[1].toDoubleOrNull() ?: return@replace m.value
            val mult = when (m.groupValues[2]) {
                "میلیارد" -> 1_000_000_000.0
                "میلیون" -> 1_000_000.0
                else -> 1_000.0
            }
            formatRawNumber(v * mult)
        }

        // 6. Ensure space after "%" when immediately glued to next number ("60%15%4800")
        s = s.replace(Regex("%(?=\\d)"), "% ")
            .replace(Regex("\\s+"), " ")
            .trim()

        return s
    }

    private fun formatRawNumber(v: Double): String {
        val rounded = abs(v - v.roundToLong()) < 1e-6
        return if (rounded) v.roundToLong().toString()
        else String.format(java.util.Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
    }

    fun formatPercent(pct: Double): String {
        val rounded = abs(pct - pct.roundToLong()) < 1e-6
        return if (rounded) pct.roundToLong().toString()
        else String.format(java.util.Locale.US, "%.2f", pct).trimEnd('0').trimEnd('.')
    }

    fun formatEn(value: Double): String {
        val clean = if (abs(value) < 1e-9) 0.0 else value
        val rounded = abs(clean - clean.roundToLong()) < 1e-6
        return if (rounded) {
            java.text.DecimalFormat("#,###").format(clean.roundToLong())
        } else {
            val s = String.format(java.util.Locale.US, "%,.2f", clean)
            if (s.contains('.')) s.trimEnd('0').trimEnd('.') else s
        }
    }

    fun formatFa(value: Double): String {
        val en = formatEn(value).replace(',', '٬')
        return PersianNormalizer.toPersianDigits(en)
    }

    private class Parser(private val src: String) {
        private var pos = 0

        fun parse(): Double {
            val res = parseExpr()
            skipWs()
            if (pos < src.length) error("Unexpected char")
            return res
        }

        private fun parseExpr(): Double {
            var x = parseTerm()
            while (true) {
                skipWs()
                x = when {
                    eat('+') -> x + parseTerm()
                    eat('-') -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                skipWs()
                x = when {
                    eat('*') -> x * parseFactor()
                    eat('/') -> {
                        val d = parseFactor()
                        if (d == 0.0) error("Divide by zero")
                        x / d
                    }
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            skipWs()
            if (eat('+')) return parseFactor()
            if (eat('-')) return -parseFactor()
            if (eat('(')) {
                val x = parseExpr()
                if (!eat(')')) error("Missing ')'")
                return x
            }
            val start = pos
            while (pos < src.length && (src[pos] in '0'..'9' || src[pos] == '.')) pos++
            if (pos == start) error("Expected number")
            return src.substring(start, pos).toDouble()
        }

        private fun eat(ch: Char): Boolean {
            if (pos < src.length && src[pos] == ch) {
                pos++
                return true
            }
            return false
        }

        private fun skipWs() {
            while (pos < src.length && src[pos] == ' ') pos++
        }
    }
}
