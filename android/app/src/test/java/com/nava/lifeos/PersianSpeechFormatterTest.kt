package com.nava.lifeos

import com.nava.lifeos.core.sms.IranServiceAndBankParser
import com.nava.lifeos.core.voice.PersianPronunciationEngine
import com.nava.lifeos.core.voice.PersianSpeechFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersianSpeechFormatterTest {

    @Test
    fun `formats numeric and named Jalali dates naturally`() {
        assertEquals("چهارم تیر هزار و چهارصد و پنج", PersianSpeechFormatter.formatForSpeech("1405/04/04"))
        assertEquals("چهارم تیر هزار و چهارصد و پنج", PersianSpeechFormatter.formatForSpeech("۱۴۰۵/۰۴/۰۴"))
        assertEquals("چهارم تیر هزار و چهارصد و پنج", PersianSpeechFormatter.formatForSpeech("1405 تیر 4"))
        assertEquals("سی\u200cام دی هزار و چهارصد و پنج", PersianSpeechFormatter.formatForSpeech("1405/10/30"))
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
    fun `formats currency, units, negatives, half-decimals and strips emojis`() {
        assertEquals("چهار میلیون و هشتصد هزار", PersianSpeechFormatter.formatForSpeech("4,800,000"))
        assertEquals("پانزده درصد", PersianSpeechFormatter.formatForSpeech("15%"))
        assertEquals("پانزده درصد", PersianSpeechFormatter.formatForSpeech("۱۵٪"))
        assertEquals("بیست و سه و نیم", PersianSpeechFormatter.formatForSpeech("23.5"))
        assertEquals("بیست و سه ممیز هفت", PersianSpeechFormatter.formatForSpeech("23.7"))
        assertEquals("بیست و پنج درجه سانتی\u200cگراد", PersianSpeechFormatter.formatForSpeech("25°C"))
        assertEquals("صد و بیست دلار", PersianSpeechFormatter.formatForSpeech("$120"))
        assertEquals("منفی پنج", PersianSpeechFormatter.formatForSpeech("-5"))
        assertFalse(PersianSpeechFormatter.formatForSpeech("انجام شد ✅🔥").contains("✅"))
    }

    @Test
    fun `chunks shortcodes, landlines, foreign numbers and 4-digit endings without reading millions`() {
        val shortcode = PersianSpeechFormatter.formatForSpeech("30001415")
        assertFalse(shortcode.contains("میلیون"))
        assertEquals("سه هزار، چهارده، پانزده", shortcode)

        val ctxSuffix = PersianSpeechFormatter.formatForSpeech("آخرش 5326")
        assertTrue(ctxSuffix.contains("پنجاه و سه، بیست و شش"))

        assertEquals("پنجاه و سه، بیست و شش", PersianSpeechFormatter.formatLastFourDigits("5326"))
        assertEquals("صفر چهار، صفر دو", PersianSpeechFormatter.formatLastFourDigits("0402"))

        val landline = PersianSpeechFormatter.formatForSpeech("02188776655")
        assertFalse(landline.contains("میلیارد"))
        assertTrue(landline.contains("صفر بیست و یک"))

        assertEquals("چهل و پنج، هشتاد و دو، ده", PersianSpeechFormatter.formatOtpCode("458210"))
    }

    @Test
    fun `pronunciation engine applies diacritics and Ezafe rules without ASCII word boundaries`() {
        val out = PersianPronunciationEngine.applyForPiper("ساعت پیام سلام شیر آب")
        assertTrue(out.contains("ساعَتِ"))
        assertTrue(out.contains("پَیام"))
        assertTrue(out.contains("سَلام"))
        assertTrue(out.contains("شیرِ آب"))
    }

    @Test
    fun `piper keeps high-frequency words plain and strips stray punctuation from spoken discount text`() {
        val alarm = PersianSpeechFormatter.formatForPiperTts("آلارم برای ساعت ۰۷:۳۰ تنظیم شد.")
        assertTrue("Expected plain صبح without harakat, got: $alarm", alarm.contains("صبح"))
        assertFalse(alarm.contains("صُ"))
        assertTrue(alarm.contains("تنظیم"))

        val carrierQ = PersianSpeechFormatter.formatForPiperTts("به کدوم خط بابا جون زنگ بزنم؟")
        assertTrue(carrierQ.contains("بزنم"))
        assertFalse(carrierQ.contains("بَز"))

        val disc = PersianSpeechFormatter.formatForPiperTts("مبلغ نهایی: ۴٬۰۸۰٬۰۰۰ • تخفیف ۱۵٪: ۷۲۰٬۰۰۰")
        assertTrue(disc.contains("چهار میلیون و هشتاد هزار"))
        assertTrue(disc.contains("هفتصد و بیست هزار"))
        assertTrue(disc.contains("هزار"))
        assertFalse(disc.contains("•"))
        assertFalse(disc.contains("("))
        assertFalse(disc.contains(")"))
        assertFalse(disc.contains(":"))
        assertFalse(disc.contains("\u2066"))

        val chained = PersianSpeechFormatter.formatForPiperTts("۴۳۲")
        assertEquals("چهارصد و سی و دو", chained)
    }

    @Test
    fun `IranServiceAndBankParser extracts OTP services, BluBank before Saman, and rejects OTP from bank parser`() {
        assertEquals("اسنپ", IranServiceAndBankParser.detectServiceName("30001415", "کد ورود به اسنپ: ۴۵۸۲۱۰"))
        assertEquals("بانک ملت", IranServiceAndBankParser.detectServiceName("98300014", "برداشت از حساب بانک ملت"))
        assertEquals("دیجی‌کالا", IranServiceAndBankParser.detectServiceName("2000123", "کد تایید دیجیکالا: 12345"))
        assertTrue(IranServiceAndBankParser.isNumericShortcode("9830001415"))

        val blu = IranServiceAndBankParser.parseBankSms("BLUBANK", "برداشت مبلغ 2,000,000 ریال از کارت 6219861812345678 مانده 5,000,000 ریال")
        assertNotNull(blu)
        assertEquals(IranServiceAndBankParser.BankCode.BLUBANK, blu!!.bankCode)
        assertEquals(200_000L, blu.amountToman)
        assertEquals(500_000L, blu.balanceToman)
        assertTrue(blu.toNaturalSummaryFa().contains("بلوبانک"))

        // Mandatory safety: dynamic password / OTP MUST return null from bank parser!
        assertNull(IranServiceAndBankParser.parseBankSms("MELLAT", "رمز پویا: ۱۲۳۴۵۶ مبلغ ۵۰۰,۰۰۰ ریال"))
    }
}
