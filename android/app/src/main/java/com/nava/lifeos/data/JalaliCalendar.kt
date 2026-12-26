package com.nava.lifeos.data

import java.util.Calendar
import java.util.TimeZone

/**
 * Lightweight zero-dependency Gregorian -> Jalali calendar converter + localized numeral formatter.
 */
object JalaliCalendar {
    data class JalaliDate(val year: Int, val month: Int, val day: Int, val weekdayFa: String, val monthNameFa: String)

    private val MONTHS_FA = arrayOf(
        "", "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
        "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
    )

    private val WEEKDAYS_FA = mapOf(
        Calendar.SATURDAY to "شنبه",
        Calendar.SUNDAY to "یکشنبه",
        Calendar.MONDAY to "دوشنبه",
        Calendar.TUESDAY to "سه‌شنبه",
        Calendar.WEDNESDAY to "چهارشنبه",
        Calendar.THURSDAY to "پنج‌شنبه",
        Calendar.FRIDAY to "جمعه",
    )

    fun nowTehran(): JalaliDate {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran"))
        return fromCalendar(cal)
    }

    fun fromCalendar(cal: Calendar): JalaliDate {
        val gy = cal.get(Calendar.YEAR)
        val gm = cal.get(Calendar.MONTH) + 1
        val gd = cal.get(Calendar.DAY_OF_MONTH)
        val (jy, jm, jd) = gregorianToJalali(gy, gm, gd)
        val wd = WEEKDAYS_FA[cal.get(Calendar.DAY_OF_WEEK)] ?: ""
        return JalaliDate(jy, jm, jd, wd, MONTHS_FA.getOrElse(jm) { "" })
    }

    fun formatPersianDate(date: JalaliDate = nowTehran()): String =
        toPersianDigits("${date.weekdayFa} ${date.day} ${date.monthNameFa} ${date.year}")

    fun formatPersianTime(millis: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tehran")).apply { timeInMillis = millis }
        val h = cal.get(Calendar.HOUR_OF_DAY)
        val m = cal.get(Calendar.MINUTE)
        return toPersianDigits(String.format("%02d:%02d", h, m))
    }

    fun toPersianDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (c in input) {
            sb.append(if (c in '0'..'9') ('۰' + (c - '0')) else c)
        }
        return sb.toString()
    }

    fun formatBytes(bytes: Long, isPersian: Boolean): String {
        val mb = bytes / (1024.0 * 1024.0)
        val formatted = String.format(java.util.Locale.US, "%.1f MB", mb)
        return if (isPersian) toPersianDigits(formatted.replace("MB", "مگابایت")) else formatted
    }

    fun gregorianToJalali(gy: Int, gm: Int, gd: Int): Triple<Int, Int, Int> {
        val gdm = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val gy2 = if (gm > 2) gy + 1 else gy
        var days = 355666 + (365 * gy) + ((gy2 + 3) / 4) - ((gy2 + 99) / 100) + ((gy2 + 399) / 400) + gd + gdm[gm - 1]
        var jy = -1595 + (33 * (days / 12053))
        days %= 12053
        jy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            jy += (days - 1) / 365
            days = (days - 1) % 365
        }
        val jm: Int
        val jd: Int
        if (days < 186) {
            jm = 1 + (days / 31)
            jd = 1 + (days % 31)
        } else {
            jm = 7 + ((days - 186) / 30)
            jd = 1 + ((days - 186) % 30)
        }
        return Triple(jy, jm, jd)
    }
}
