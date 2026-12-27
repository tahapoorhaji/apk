package com.nava.lifeos.core.nlu

import android.provider.ContactsContract

/**
 * Hardened Iranian phone number normalizer & carrier detector:
 *  - Fixes "+98 0912..." / "980912..." (NEVER becomes "00912..." landline!).
 *  - Labels foreign numbers ("00..." or non-+98 "+...") as "شماره بین‌المللی".
 *  - Respects non-blank customLabel FIRST (handles ported numbers / MNP!).
 *  - Complete official Iranian mobile prefix table (MCI, Irancell, Rightel, Shatel, Aptel, Samantel, Taliya, Kish).
 *  - Labels landline ONLY for the 31 official Iranian province area codes.
 */
object IranCarrierDetector {

    private val OFFICIAL_PROVINCE_AREA_CODES = setOf(
        "011", "013", "017", "021", "023", "024", "025", "026", "028",
        "031", "034", "035", "038", "041", "044", "045", "051", "054",
        "056", "058", "061", "066", "071", "074", "076", "077", "081",
        "083", "084", "086", "087",
    )

    fun normalizePhone(raw: String): String {
        val trimmed = PersianNormalizer.normalizeBasic(raw)
        val hasPlus = trimmed.contains('+')
        val digits = trimmed.filter { it in '0'..'9' }
        if (digits.isEmpty()) return ""

        // Foreign international numbers (non-+98 "+" OR "00" other than "0098")
        if (hasPlus && !digits.startsWith("98")) {
            return "+$digits"
        }
        if (digits.startsWith("00") && !digits.startsWith("0098")) {
            return "+${digits.substring(2)}"
        }

        // Iranian number normalization: strip 0098 / 98 and ANY redundant leading zeros!
        val nationalBody = when {
            digits.startsWith("0098") && digits.length >= 12 -> digits.substring(4).trimStart('0')
            digits.startsWith("98") && digits.length >= 11 -> digits.substring(2).trimStart('0')
            digits.startsWith("0") -> digits.trimStart('0')
            else -> digits
        }

        if (nationalBody.isEmpty()) return ""
        // Iranian mobile (10 digits starting with 9) or landline (10 digits starting with province code)
        if (nationalBody.startsWith("9") && nationalBody.length == 10) {
            return "0$nationalBody"
        }
        if (nationalBody.length in 7..10 && ("0${nationalBody.take(2)}") in OFFICIAL_PROVINCE_AREA_CODES) {
            return "0$nationalBody"
        }
        return if (digits.startsWith("0") && !digits.startsWith("00")) "0$nationalBody" else digits
    }

    fun isForeignNumber(raw: String): Boolean {
        val norm = normalizePhone(raw)
        return norm.startsWith("+") && !norm.startsWith("+98")
    }

    fun toInternationalDigits(raw: String): String {
        val local = normalizePhone(raw)
        if (local.isEmpty()) return ""
        return when {
            local.startsWith("+") -> local.substring(1)
            local.startsWith("00") -> local.substring(2)
            local.startsWith("0") && local.length >= 10 -> "98" + local.substring(1)
            else -> local
        }
    }

    fun detectCarrier(rawNumber: String, androidType: Int = 0, customLabel: String? = null): String {
        // 1. Respect custom contact label FIRST (ported numbers / MNP!)
        val custom = customLabel?.trim().orEmpty()
        if (custom.isNotEmpty()) return custom

        val norm = normalizePhone(rawNumber)
        if (norm.startsWith("+") && !norm.startsWith("+98")) {
            return "شماره بین‌المللی"
        }

        if (norm.startsWith("09") && norm.length >= 5) {
            val p5 = norm.substring(0, 5)
            val p4 = norm.substring(0, 4).toIntOrNull()
            // 5-digit MVNO prefixes first
            if (p5 == "09990" || p5 == "09991") return "آپتل"
            if (p5 == "09999") return "سامانتل"
            if (p4 != null) {
                return when {
                    p4 in 910..919 || p4 in 990..994 || p4 == 996 -> "همراه اول"
                    p4 == 930 || p4 == 931 || p4 == 933 || p4 in 935..939 || p4 in 900..905 || p4 in 940..942 -> "ایرانسل"
                    p4 in 920..923 -> "رایتل"
                    p4 == 998 -> "شاتل موبایل"
                    p4 == 932 -> "تالیا"
                    p4 == 934 -> "کیش"
                    else -> "موبایل" // NEVER tag any 09xx number as landline!
                }
            }
            return "موبایل"
        }

        // Landline ONLY for official 31 Iranian province area codes
        if (norm.length >= 7 && norm.startsWith("0") && norm.take(3) in OFFICIAL_PROVINCE_AREA_CODES) {
            return "خط ثابت"
        }

        return fallbackTypeLabel(androidType)
    }

    fun detectCarrierEn(rawNumber: String, androidType: Int = 0, customLabel: String? = null): String {
        return when (val fa = detectCarrier(rawNumber, androidType, customLabel)) {
            "همراه اول" -> "Hamrah Aval"
            "ایرانسل" -> "Irancell"
            "رایتل" -> "Rightel"
            "شاتل موبایل", "شاتل" -> "Shatel"
            "آپتل", "اپتل" -> "Aptel"
            "سامانتل" -> "Samantel"
            "تالیا" -> "Taliya"
            "کیش" -> "Kish"
            "شماره بین‌المللی" -> "International"
            "خط ثابت" -> "Landline"
            "منزل" -> "Home"
            "محل کار" -> "Work"
            "موبایل" -> "Mobile"
            else -> fa
        }
    }

    private fun fallbackTypeLabel(androidType: Int): String = when (androidType) {
        ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> "منزل"
        ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> "محل کار"
        else -> "موبایل"
    }

    fun possessiveFa(label: String): String = when {
        label.endsWith("ه") -> "${label}\u200cاش"
        label.endsWith("ی") || label.endsWith("ا") || label.endsWith("و") -> "${label}ش"
        else -> "${label}ش"
    }

    fun matchesCarrierKeyword(spokenText: String, carrierLabel: String): Boolean {
        val t = PersianNormalizer.normalizeBasic(spokenText)
        val c = PersianNormalizer.normalizeBasic(carrierLabel)
        if (t.isEmpty() || c.isEmpty()) return false
        if (t.contains(c) || c.contains(t)) return true
        return when (c) {
            "همراه اول" -> t.contains("همراه") || t.contains("hamrah") || t.contains("mci")
            "ایرانسل" -> t.contains("ایرانسل") || t.contains("irancell") || t.contains("mtn")
            "رایتل" -> t.contains("رایتل") || t.contains("rightel")
            "شاتل موبایل", "شاتل" -> t.contains("شاتل") || t.contains("shatel")
            "آپتل", "اپتل" -> t.contains("اپتل") || t.contains("aptel")
            "سامانتل" -> t.contains("سامانتل") || t.contains("samantel")
            "تالیا" -> t.contains("تالیا") || t.contains("taliya")
            "کیش" -> t.contains("کیش") || t.contains("kish")
            "خط ثابت" -> t.contains("ثابت") || t.contains("خونه") || t.contains("خانه") || t.contains("landline")
            "محل کار" -> t.contains("کار") || t.contains("اداره") || t.contains("شرکت") || t.contains("work")
            "منزل" -> t.contains("منزل") || t.contains("خونه") || t.contains("خانه") || t.contains("home")
            "شماره بین المللی" -> t.contains("بین المللی") || t.contains("خارجی") || t.contains("international")
            else -> false
        }
    }
}
