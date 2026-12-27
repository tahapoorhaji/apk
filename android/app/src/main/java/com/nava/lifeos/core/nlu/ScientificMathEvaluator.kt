package com.nava.lifeos.core.nlu

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Zero-eval scientific math evaluator (full port of legacy evalMath.ts) + offline unit converter.
 */
object ScientificMathEvaluator {

    data class EvalResult(val expression: String, val value: Double, val formattedFa: String, val formattedEn: String)

    private val FUNCTIONS = setOf("sin", "cos", "tan", "ln", "log", "sqrt")

    private sealed interface Tok {
        data class Num(val v: Double) : Tok
        data class Op(val op: String) : Tok
        data class Func(val name: String) : Tok
        data object LParen : Tok
        data object RParen : Tok
    }

    fun tryEvaluateScientificOrUnit(rawInput: String): EvalResult? {
        tryUnitConvert(rawInput)?.let { return it }
        return tryScientificMath(rawInput)
    }

    fun tryScientificMath(rawInput: String): EvalResult? {
        val norm = PersianNormalizer.prepareForNlu(rawInput)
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
            .replace("سینوس", "sin")
            .replace("کسینوس", "cos")
            .replace("تانژانت", "tan")
            .replace("رادیکال", "sqrt")
            .replace("جذر", "sqrt")
            .replace("لگاریتم", "log")
            .replace("توان", "^")
            .replace("درجه", "")
            .replace("چنده", "")
            .replace("چقدره", "")
            .replace("میشه", "")
            .replace("حساب کن", "")
            .replace("π", "pi")
            .replace("√", "sqrt")
            .trim()

        // Allow implicit parens: "sin 30" -> "sin(30)", "sqrt 144" -> "sqrt(144)"
        val prepped = Regex("\\b(sin|cos|tan|ln|log|sqrt)\\s+(\\d+(?:\\.\\d+)?)")
            .replace(norm) { "${it.groupValues[1]}(${it.groupValues[2]})" }

        val hasSci = Regex("(sin|cos|tan|ln|log|sqrt|\\^|pi)").containsMatchIn(prepped)
        if (!hasSci) return null

        val compact = prepped.replace(" ", "")
        if (compact.isEmpty()) return null
        val value = runCatching { evaluateRpn(compact, degMode = true) }.getOrNull() ?: return null
        if (!value.isFinite()) return null
        val fmt = formatVal(value)
        return EvalResult(
            expression = compact,
            value = value,
            formattedFa = PersianNormalizer.toPersianDigits(fmt),
            formattedEn = fmt,
        )
    }

    fun tryUnitConvert(rawInput: String): EvalResult? {
        val t = PersianNormalizer.prepareForNlu(rawInput)
        val m = Regex("(-?\\d+(?:\\.\\d+)?)\\s*(کیلومتر|km|متر|m|سانتی متر|سانتیمتر|cm|مایل|mile|کیلوگرم|کیلو|kg|گرم|g|پوند|lb|گیگابایت|گیگ|gb|مگابایت|مگ|mb|کیلوبایت|kb|سلسیوس|سانتیگراد|c|فارنهایت|f)\\s+(?:به|چند|چنده|in|to)\\s*(کیلومتر|km|متر|m|سانتی متر|سانتیمتر|cm|مایل|mile|کیلوگرم|کیلو|kg|گرم|g|پوند|lb|گیگابایت|گیگ|gb|مگابایت|مگ|mb|کیلوبایت|kb|سلسیوس|سانتیگراد|c|فارنهایت|f)").find(t)
            ?: return null
        val num = m.groupValues[1].toDoubleOrNull() ?: return null
        val from = canonicalUnit(m.groupValues[2])
        val to = canonicalUnit(m.groupValues[3])
        if (from == to) return null

        val converted = convertUnit(num, from, to) ?: return null
        val fmt = formatVal(converted)
        val toLabelFa = unitLabelFa(to)
        val fromLabelFa = unitLabelFa(from)
        return EvalResult(
            expression = "$num $from → $to",
            value = converted,
            formattedFa = "${PersianNormalizer.toPersianDigits(formatVal(num))} $fromLabelFa میشه ${PersianNormalizer.toPersianDigits(fmt)} $toLabelFa",
            formattedEn = "${formatVal(num)} $from = $fmt $to",
        )
    }

    private fun canonicalUnit(u: String): String = when (u) {
        "کیلومتر", "km" -> "km"
        "متر", "m" -> "m"
        "سانتی متر", "سانتیمتر", "cm" -> "cm"
        "مایل", "mile" -> "mile"
        "کیلوگرم", "کیلو", "kg" -> "kg"
        "گرم", "g" -> "g"
        "پوند", "lb" -> "lb"
        "گیگابایت", "گیگ", "gb" -> "gb"
        "مگابایت", "مگ", "mb" -> "mb"
        "کیلوبایت", "kb" -> "kb"
        "سلسیوس", "سانتیگراد", "c" -> "c"
        "فارنهایت", "f" -> "f"
        else -> u
    }

    private fun unitLabelFa(u: String): String = when (u) {
        "km" -> "کیلومتر"
        "m" -> "متر"
        "cm" -> "سانتی‌متر"
        "mile" -> "مایل"
        "kg" -> "کیلوگرم"
        "g" -> "گرم"
        "lb" -> "پوند"
        "gb" -> "گیگابایت"
        "mb" -> "مگابایت"
        "kb" -> "کیلوبایت"
        "c" -> "درجه سانتی‌گراد"
        "f" -> "درجه فارنهایت"
        else -> u
    }

    private fun convertUnit(v: Double, from: String, to: String): Double? {
        val lenToM = mapOf("km" to 1000.0, "m" to 1.0, "cm" to 0.01, "mile" to 1609.344)
        if (from in lenToM && to in lenToM) return v * lenToM[from]!! / lenToM[to]!!

        val wtToKg = mapOf("kg" to 1.0, "g" to 0.001, "lb" to 0.45359237)
        if (from in wtToKg && to in wtToKg) return v * wtToKg[from]!! / wtToKg[to]!!

        val dataToMb = mapOf("gb" to 1024.0, "mb" to 1.0, "kb" to 1.0 / 1024.0)
        if (from in dataToMb && to in dataToMb) return v * dataToMb[from]!! / dataToMb[to]!!

        return when {
            from == "c" && to == "f" -> (v * 9.0 / 5.0) + 32.0
            from == "f" && to == "c" -> (v - 32.0) * 5.0 / 9.0
            else -> null
        }
    }

    private fun evaluateRpn(expr: String, degMode: Boolean): Double {
        val tokens = tokenize(expr)
        val out = ArrayList<Tok>()
        val ops = ArrayDeque<Tok>()
        val prec = mapOf("+" to 1, "-" to 1, "*" to 2, "/" to 2, "%" to 2, "^" to 3, "u-" to 4)
        val rightAssoc = setOf("^", "u-")

        for (tok in tokens) {
            when (tok) {
                is Tok.Num -> out.add(tok)
                is Tok.Func -> ops.addLast(tok)
                is Tok.Op -> {
                    while (ops.isNotEmpty()) {
                        val top = ops.last()
                        if (top is Tok.Func) {
                            out.add(ops.removeLast())
                        } else if (top is Tok.Op &&
                            (prec.getValue(top.op) > prec.getValue(tok.op) ||
                                (prec.getValue(top.op) == prec.getValue(tok.op) && tok.op !in rightAssoc))
                        ) {
                            out.add(ops.removeLast())
                        } else break
                    }
                    ops.addLast(tok)
                }
                Tok.LParen -> ops.addLast(tok)
                Tok.RParen -> {
                    while (ops.isNotEmpty() && ops.last() !== Tok.LParen) out.add(ops.removeLast())
                    if (ops.isEmpty()) error("Mismatched parens")
                    ops.removeLast()
                    if (ops.isNotEmpty() && ops.last() is Tok.Func) out.add(ops.removeLast())
                }
            }
        }
        while (ops.isNotEmpty()) {
            val top = ops.removeLast()
            if (top === Tok.LParen || top === Tok.RParen) error("Mismatched parens")
            out.add(top)
        }

        val stack = ArrayDeque<Double>()
        fun rad(x: Double) = if (degMode) x * Math.PI / 180.0 else x
        for (tok in out) {
            when (tok) {
                is Tok.Num -> stack.addLast(tok.v)
                is Tok.Op -> {
                    if (tok.op == "u-") {
                        stack.addLast(-stack.removeLast())
                    } else {
                        val b = stack.removeLast()
                        val a = stack.removeLast()
                        stack.addLast(
                            when (tok.op) {
                                "+" -> a + b
                                "-" -> a - b
                                "*" -> a * b
                                "/" -> if (b == 0.0) error("div0") else a / b
                                "%" -> a * b / 100.0
                                "^" -> a.pow(b)
                                else -> error("op")
                            },
                        )
                    }
                }
                is Tok.Func -> {
                    val a = stack.removeLast()
                    stack.addLast(
                        when (tok.name) {
                            "sin" -> kotlin.math.sin(rad(a))
                            "cos" -> kotlin.math.cos(rad(a))
                            "tan" -> kotlin.math.tan(rad(a))
                            "ln" -> ln(a)
                            "log" -> log10(a)
                            "sqrt" -> if (a < 0.0) error("sqrt neg") else sqrt(a)
                            else -> error("fn")
                        },
                    )
                }
                else -> error("tok")
            }
        }
        if (stack.size != 1) error("bad expr")
        return stack.last()
    }

    private fun tokenize(s: String): List<Tok> {
        val out = ArrayList<Tok>()
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            when {
                ch in '0'..'9' || ch == '.' -> {
                    val start = i
                    while (i < s.length && (s[i] in '0'..'9' || s[i] == '.')) i++
                    out.add(Tok.Num(s.substring(start, i).toDouble()))
                }
                ch in 'a'..'z' -> {
                    val start = i
                    while (i < s.length && s[i] in 'a'..'z') i++
                    when (val id = s.substring(start, i)) {
                        "pi" -> out.add(Tok.Num(Math.PI))
                        "e" -> out.add(Tok.Num(Math.E))
                        in FUNCTIONS -> out.add(Tok.Func(id))
                        else -> error("Unknown ident: $id")
                    }
                }
                ch == '(' -> { out.add(Tok.LParen); i++ }
                ch == ')' -> { out.add(Tok.RParen); i++ }
                ch in "+-*/^%" -> {
                    val prev = out.lastOrNull()
                    val unary = ch == '-' && (prev == null || prev is Tok.Op || prev === Tok.LParen || prev is Tok.Func)
                    out.add(Tok.Op(if (unary) "u-" else ch.toString()))
                    i++
                }
                else -> error("Unexpected char: $ch")
            }
        }
        return out
    }

    private fun formatVal(v: Double): String {
        val clean = if (abs(v) < 1e-10) 0.0 else v
        val asLong = clean.toLong()
        return if (abs(clean - asLong) < 1e-6) {
            asLong.toString()
        } else {
            String.format(java.util.Locale.US, "%.4f", clean).trimEnd('0').trimEnd('.')
        }
    }
}
