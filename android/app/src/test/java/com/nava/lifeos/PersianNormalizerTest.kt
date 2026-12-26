package com.nava.lifeos

import com.nava.lifeos.core.nlu.PersianMathEvaluator
import com.nava.lifeos.core.nlu.PersianNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersianNormalizerTest {

    @Test
    fun `arabic chars and digits normalize to clean Persian form`() {
        val out = PersianNormalizer.normalizeBasic("سلام عَلیکم، كَتابِ ۱۲۳ و ٤٥٦")
        assertEquals("سلام علیکم کتاب 123 و 456", out)
    }

    @Test
    fun `clitic splits work with Unicode boundaries instead of broken ASCII b`() {
        assertEquals("صدا را", PersianNormalizer.repairAndSplitClitics("صدارو"))
        assertEquals("خاموش اش", PersianNormalizer.repairAndSplitClitics("خاموشش"))
        assertEquals("بیشتر اش", PersianNormalizer.repairAndSplitClitics("بیشترش"))
        assertEquals("به من", PersianNormalizer.repairAndSplitClitics("بهم"))
        assertEquals("پیام هایم را", PersianNormalizer.repairAndSplitClitics("پیامهامو"))
        assertEquals("بیدار ام", PersianNormalizer.repairAndSplitClitics("بیدارم"))
        assertEquals("می خواهم", PersianNormalizer.repairAndSplitClitics("میخوام"))
    }

    @Test
    fun `asr phonetic slips repair cleanly`() {
        assertEquals("بلوتوث", PersianNormalizer.repairAndSplitClitics("بلوتوس"))
        assertEquals("وای فای", PersianNormalizer.repairAndSplitClitics("وایفای"))
        assertEquals("واتساپ", PersianNormalizer.repairAndSplitClitics("واتس اپ"))
        assertEquals("chatgpt", PersianNormalizer.repairAndSplitClitics("چت جی پی تی"))
        assertEquals("دقیقه", PersianNormalizer.repairAndSplitClitics("دقه"))
    }

    @Test
    fun `persian word numbers convert including compounds`() {
        assertEquals("25 دقیقه", PersianNormalizer.prepareForNlu("بیست و پنج دقیقه"))
        assertEquals("20 دقیقه دیگر بیدار ام کن", PersianNormalizer.prepareForNlu("بیست دقیقه دیگه بیدارم کن"))
    }

    @Test
    fun `whole word check matches short Persian messengers cleanly`() {
        assertTrue(PersianNormalizer.containsWholeWord("تو بله به رضا پیام بده سلام", "بله"))
        assertTrue(PersianNormalizer.containsWholeWord("در شاد ارسال کن", "شاد"))
        assertTrue(PersianNormalizer.containsWholeWord("توی گپ بنویس", "گپ"))
    }

    @Test
    fun `math evaluator handles Persian discount safely without eval`() {
        val res = PersianMathEvaluator.tryEvaluate(PersianNormalizer.prepareForNlu("۱۵ درصد تخفیف روی ۴ میلیون"))
        assertNotNull(res)
        assertEquals(3_400_000.0, res!!.value, 0.01)
    }

    @Test
    fun `math evaluator computes arithmetic with operator precedence`() {
        val res = PersianMathEvaluator.tryEvaluate("2 + 3 * 4")
        assertNotNull(res)
        assertEquals(14.0, res!!.value, 0.001)
    }
}
