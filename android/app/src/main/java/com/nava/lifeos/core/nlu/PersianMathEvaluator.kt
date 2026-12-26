package com.nava.lifeos.core.nlu

import java.text.DecimalFormat
import java.util.Locale

/**
 * Zero-eval safe recursive-descent math & Persian discount evaluator.
 */
object PersianMathEvaluator {

    data class MathResult(val expression: String, val value: Double, val formattedFa: String, val formattedEn: String)

    private val DISCOUNT_RX = Regex(
        "(\\d+(?:\\.\\d+)?)\\s*(?:درصد|%)\\s*تخفیف\\s*(?:روی|از)?\\s*(\\d+(?:\\.\\d+)?)\\s*(میلیون|هزار|میلیارد)?"
    )
    private val PERCENT_OF_RX = Regex(
        "(\\d+(?:\\.\\d+)?)\\s*(?:درصد|%)\\s*(?:از|روی)?\\s*(\\d+(?:\\.\\d+)?)\\s*(میلیون|هزار|میلیارد)?"
    )

    fun tryEvaluate(rawPrepared: String): MathResult? {
        val text = rawPrepared
            .replace("×", "*")
            .replace("ضربدر", "*")
            .replace("ضرب در", "*")
            .replace("÷", "/")
            .replace("تقسیم بر", "/")
            .replace("به اضافه", "+")
            .replace("بعلاوه", "+")
            .replace("منهای", "-")
            .replace("منها", "-")
            .replace("−", "-")

        // 1. Discount pattern: "15 درصد تخفیف روی 4 میلیون"
        DISCOUNT_RX.find(text)?.let { m ->
            val pct = m.groupValues[1].toDoubleOrNull() ?: return@let
            val baseNum = m.groupValues[2].toDoubleOrNull() ?: return@let
            val mult = unitMultiplier(m.groupValues[3])
            val base = baseNum * mult
            val saved = base * (pct / 100.0)
            val finalVal = base - saved
            val fmt = formatNumber(finalVal)
            val savedFmt = formatNumber(saved)
            return MathResult(
                expression = "$fmt (-$pct%)",
                value = finalVal,
                formattedFa = "${PersianNormalizer.toPersianDigits(fmt)} (تخفیف: ${PersianNormalizer.toPersianDigits(savedFmt)})",
                formattedEn = "$fmt (saved: $savedFmt)",
            )
        }

        // 2. Percent-of pattern: "20 درصد 500 هزار"
        PERCENT_OF_RX.find(text)?.let { m ->
            val pct = m.groupValues[1].toDoubleOrNull() ?: return@let
            val baseNum = m.groupValues[2].toDoubleOrNull() ?: return@let
            val mult = unitMultiplier(m.groupValues[3])
            val res = baseNum * mult * (pct / 100.0)
            val fmt = formatNumber(res)
            return MathResult(
                expression = "$pct% * ${formatNumber(baseNum * mult)}",
                value = res,
                formattedFa = PersianNormalizer.toPersianDigits(fmt),
                formattedEn = fmt,
            )
        }

        // 3. Pure arithmetic expression
        val expr = text.filter { it in '0'..'9' || it in "+-*/(). " }.trim()
        if (!expr.any { it in "+-*/" } || !expr.any { it in '0'..'9' }) return null
        val value = runCatching { Parser(expr).parse() }.getOrNull() ?: return null
        if (value.isNaN() || value.isInfinite()) return null
        val fmt = formatNumber(value)
        return MathResult(
            expression = expr,
            value = value,
            formattedFa = PersianNormalizer.toPersianDigits(fmt),
            formattedEn = fmt,
        )
    }

    private fun unitMultiplier(unit: String): Double = when (unit) {
        "میلیارد" -> 1_000_000_000.0
        "میلیون" -> 1_000_000.0
        "هزار" -> 1_000.0
        else -> 1.0
    }

    private fun formatNumber(value: Double): String {
        val rounded = kotlin.math.abs(value - value.toLong()) < 1e-6
        return if (rounded) {
            DecimalFormat("#,###").format(value.toLong())
        } else {
            String.format(Locale.US, "%,.2f", value)
        }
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
