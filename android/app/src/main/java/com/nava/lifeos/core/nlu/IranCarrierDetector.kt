package com.nava.lifeos.core.nlu

import android.provider.ContactsContract

/**
 * Normalizes Iranian phone numbers (+989..., 00989..., 989..., 09...) and detects
 * Iranian mobile carriers & landlines with Android TYPE fallback.
 */
object IranCarrierDetector {

    fun normalizePhone(raw: String): String {
        val digits = PersianNormalizer.normalizeBasic(raw).filter { it in '0'..'9' }
        if (digits.isEmpty()) return ""
        return when {
            digits.startsWith("0098") && digits.length >= 13 -> "0" + digits.substring(4)
            digits.startsWith("98") && digits.length >= 12 -> "0" + digits.substring(2)
            digits.startsWith("9") && digits.length == 10 -> "0$digits"
            else -> digits
        }
    }

    /**
     * Converts an Iranian phone number to international digits without '+' (e.g. "989123456789")
     * suitable for Telegram `tg://resolve?phone=...` and WhatsApp `whatsapp://send?phone=...`.
     */
    fun toInternationalDigits(raw: String): String {
        val local = normalizePhone(raw)
        if (local.isEmpty()) return ""
        return when {
            local.startsWith("00") -> local.substring(2)
            local.startsWith("0") && local.length >= 10 -> "98" + local.substring(1)
            else -> local
        }
    }

    fun detectCarrier(rawNumber: String, androidType: Int = 0, customLabel: String? = null): String {
        val norm = normalizePhone(rawNumber)
        if (norm.startsWith("09") && norm.length >= 4) {
            val prefix = norm.substring(0, 4)
            val pNum = prefix.toIntOrNull()
            if (pNum != null) {
                return when {
                    pNum in 910..919 || pNum in 990..996 -> "همراه اول"
                    pNum == 930 || pNum == 933 || pNum in 935..939 || pNum in 900..905 || pNum == 941 -> "ایرانسل"
                    pNum in 920..923 -> "رایتل"
                    pNum == 998 -> "شاتل"
                    pNum == 999 -> "آپتل"
                    else -> fallbackTypeLabel(androidType, customLabel)
                }
            }
        }
        if (norm.startsWith("0") && !norm.startsWith("09") && norm.length >= 7) {
            return "خط ثابت"
        }
        return fallbackTypeLabel(androidType, customLabel)
    }

    fun detectCarrierEn(rawNumber: String, androidType: Int = 0, customLabel: String? = null): String {
        return when (detectCarrier(rawNumber, androidType, customLabel)) {
            "همراه اول" -> "Hamrah Aval"
            "ایرانسل" -> "Irancell"
            "رایتل" -> "Rightel"
            "شاتل" -> "Shatel"
            "آپتل" -> "Aptel"
            "خط ثابت" -> "Landline"
            "منزل" -> "Home"
            "محل کار" -> "Work"
            else -> "Mobile"
        }
    }

    fun fallbackTypeLabel(androidType: Int, customLabel: String?): String {
        val custom = customLabel?.trim().orEmpty()
        if (custom.isNotEmpty()) return custom
        return when (androidType) {
            ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> "منزل"
            ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> "محل کار"
            else -> "موبایل"
        }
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
            "شاتل" -> t.contains("شاتل") || t.contains("shatel")
            "آپتل", "اپتل" -> t.contains("اپتل") || t.contains("aptel")
            "خط ثابت" -> t.contains("ثابت") || t.contains("خونه") || t.contains("خانه") || t.contains("landline")
            "محل کار" -> t.contains("کار") || t.contains("اداره") || t.contains("شرکت") || t.contains("work")
            "منزل" -> t.contains("منزل") || t.contains("خونه") || t.contains("خانه") || t.contains("home")
            else -> false
        }
    }
}
