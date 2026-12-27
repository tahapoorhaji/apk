package com.nava.lifeos

import com.nava.lifeos.core.voice.PersianSpeechFormatter
import org.junit.Assert.assertEquals
import org.junit.Test

class PersianSpeechFormatterTest {

    @Test
    fun `formats numeric and named Jalali dates naturally`() {
        assertEquals(
            "چهارم تیر هزار و چهارصد و پنج",
            PersianSpeechFormatter.formatForSpeech("1405/04/04"),
        )
        assertEquals(
            "چهارم تیر هزار و چهارصد و پنج",
            PersianSpeechFormatter.formatForSpeech("۱۴۰۵/۰۴/۰۴"),
        )
        assertEquals(
            "چهارم تیر هزار و چهارصد و پنج",
            PersianSpeechFormatter.formatForSpeech("1405 تیر 4"),
        )
        assertEquals(
            "سی\u200cام دی هزار و چهارصد و پنج",
            PersianSpeechFormatter.formatForSpeech("1405/10/30"),
        )
    }

    @Test
    fun `formats times into natural 12-hour conversational Persian`() {
        assertEquals("هفت و نیم صبح", PersianSpeechFormatter.formatForSpeech("07:30"))
        assertEquals("هفت و نیم صبح", PersianSpeechFormatter.formatForSpeech("۷:۳۰"))
        assertEquals("دو و ربع بعدازظهر", PersianSpeechFormatter.formatForSpeech("14:15"))
        assertEquals("نه و چهل و پنج دقیقه شب", PersianSpeechFormatter.formatForSpeech("21:45"))
        assertEquals("هشت صبح", PersianSpeechFormatter.formatForSpeech("08:00"))
        assertEquals("دوازده ظهر", PersianSpeechFormatter.formatForSpeech("12:00"))
        assertEquals("دوازده شب", PersianSpeechFormatter.formatForSpeech("00:00"))
    }

    @Test
    fun `formats large numbers currency percentages and decimals`() {
        assertEquals("چهار میلیون و هشتصد هزار", PersianSpeechFormatter.formatForSpeech("4,800,000"))
        assertEquals("پانزده درصد", PersianSpeechFormatter.formatForSpeech("15%"))
        assertEquals("پانزده درصد", PersianSpeechFormatter.formatForSpeech("۱۵٪"))
        assertEquals("بیست و سه ممیز پنج", PersianSpeechFormatter.formatForSpeech("23.5"))
    }

    @Test
    fun `formats last four phone digits as paired numbers preserving leading zeros`() {
        assertEquals("بیست و هشت، بیست و دو", PersianSpeechFormatter.formatLastFourDigits("2822"))
        assertEquals("سیزده، بیست و هشت", PersianSpeechFormatter.formatLastFourDigits("1328"))
        assertEquals("صفر چهار، صفر دو", PersianSpeechFormatter.formatLastFourDigits("0402"))
        assertEquals("صفر نه، دوازده، سیصد و چهل و پنج، شصت و هفت، هشتاد و نه", PersianSpeechFormatter.formatPhoneNumber("+989123456789"))
    }

    @Test
    fun `formats OTP digits individually with pauses`() {
        assertEquals("چهار، هشت، دو، نه، یک، صفر", PersianSpeechFormatter.formatOtpCode("۴۸۲۹۱۰"))
    }
}
