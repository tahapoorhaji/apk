package com.nava.lifeos

import com.nava.lifeos.core.nlu.NavaIntentParser
import com.nava.lifeos.core.nlu.PersianMathEvaluator
import com.nava.lifeos.core.nlu.PersianSlotExtractor
import com.nava.lifeos.core.nlu.UtteranceIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersianMathAndNumbersAuditTest {

    @Test
    fun `discount on compound multi-scale Persian number calculates exact final and saved amounts`() {
        val res = PersianMathEvaluator.tryEvaluate("پانزده درصد تخفیف روی چهار میلیون و هشتصد هزار تومان چقدر میشه")
        assertNotNull(res)
        assertEquals(4_080_000.0, res!!.value, 0.01)
        assertEquals(720_000.0, res.secondaryValue ?: 0.0, 0.01)
        assertTrue(res.formattedFa.contains("۴٬۰۸۰٬۰۰۰"))
        assertTrue(res.formattedFa.contains("۷۲۰٬۰۰۰"))
        assertTrue(res.formattedFa.contains("۱۵٪"))
        // Must NEVER produce broken RTL parentheses or redundant ".0%"
        assertFalse(res.formattedFa.contains("("))
        assertFalse(res.formattedFa.contains(")"))
        assertFalse(res.formattedFa.contains(".0"))
        assertFalse(res.expression.contains(".0%"))

        // Also verify NavaIntentParser routes RAW input cleanly without dropping "و هشتصد هزار"!
        val parsed = NavaIntentParser.parse("پانزده درصد تخفیف روی چهار میلیون و هشتصد هزار تومان چقدر میشه").intent as UtteranceIntent.Calculate
        assertEquals(4_080_000.0, parsed.result.value, 0.01)
    }

    @Test
    fun `chained percentages multiply all tokens without dropping any percentage`() {
        val r1 = PersianMathEvaluator.tryEvaluate("۶۰٪ ۱۵٪ ۴۸۰۰")
        assertNotNull(r1)
        assertEquals(432.0, r1!!.value, 0.001)
        assertEquals("۴۳۲", r1.formattedFa)

        val r2 = PersianMathEvaluator.tryEvaluate("۶۰ درصد از ۱۵ درصد ۴۸۰۰")
        assertNotNull(r2)
        assertEquals(432.0, r2!!.value, 0.001)

        val r3 = PersianMathEvaluator.tryEvaluate("شصت درصدِ پانزده درصدِ چهار هزار و هشتصد")
        assertNotNull(r3)
        assertEquals(432.0, r3!!.value, 0.001)

        val single = PersianMathEvaluator.tryEvaluate("۱۵ درصد ۴۸۰۰")
        assertNotNull(single)
        assertEquals(720.0, single!!.value, 0.001)

        val singleOn = PersianMathEvaluator.tryEvaluate("۱۵٪ روی ۴۸۰۰")
        assertNotNull(singleOn)
        assertEquals(720.0, singleOn!!.value, 0.001)
    }

    @Test
    fun `colloquial omitted-scale shorthand and fractional Persian numbers parse accurately`() {
        val shorthand1 = PersianSlotExtractor.parseCompoundPersianAmount("چهار میلیون و هشتصد")
        assertEquals(4_800_000.0, shorthand1?.value ?: 0.0, 0.01)

        val shorthand2 = PersianSlotExtractor.parseCompoundPersianAmount("دو میلیون و سیصد")
        assertEquals(2_300_000.0, shorthand2?.value ?: 0.0, 0.01)

        val shorthand3 = PersianSlotExtractor.parseCompoundPersianAmount("سه میلیارد و دویست")
        assertEquals(3_200_000_000.0, shorthand3?.value ?: 0.0, 0.01)

        val half1 = PersianSlotExtractor.parseCompoundPersianAmount("سه و نیم میلیون")
        assertEquals(3_500_000.0, half1?.value ?: 0.0, 0.01)

        val half2 = PersianSlotExtractor.parseCompoundPersianAmount("سه میلیون و نیم")
        assertEquals(3_500_000.0, half2?.value ?: 0.0, 0.01)

        val quarter = PersianSlotExtractor.parseCompoundPersianAmount("پنج و ربع میلیون")
        assertEquals(5_250_000.0, quarter?.value ?: 0.0, 0.01)

        val dec = PersianSlotExtractor.parseCompoundPersianAmount("۴.۸ میلیون تومن")
        assertEquals(4_800_000.0, dec?.value ?: 0.0, 0.01)

        val sep = PersianSlotExtractor.parseCompoundPersianAmount("۴٬۸۰۰٬۰۰۰ تومان")
        assertEquals(4_800_000.0, sep?.value ?: 0.0, 0.01)

        val mixed = PersianSlotExtractor.parseCompoundPersianAmount("۴ میلیون و ۸۰۰ هزار")
        assertEquals(4_800_000.0, mixed?.value ?: 0.0, 0.01)
    }

    @Test
    fun `stacked discounts, tax, profit, reverse percent and fractions evaluate correctly`() {
        val stacked = PersianMathEvaluator.tryEvaluate("۱۰ درصد و بعد ۵ درصد تخفیف روی ۲ میلیون")
        assertNotNull(stacked)
        assertEquals(1_710_000.0, stacked!!.value, 0.01)

        val tax = PersianMathEvaluator.tryEvaluate("۹ درصد مالیات روی دو میلیون و پانصد هزار تومن")
        assertNotNull(tax)
        assertEquals(2_725_000.0, tax!!.value, 0.01)

        val tax2 = PersianMathEvaluator.tryEvaluate("۹ درصد مالیات روی ۱۰ میلیون")
        assertNotNull(tax2)
        assertEquals(10_900_000.0, tax2!!.value, 0.01)

        val profit = PersianMathEvaluator.tryEvaluate("۲۰ درصد سود روی ۵۰۰ هزار تومن")
        assertNotNull(profit)
        assertEquals(600_000.0, profit!!.value, 0.01)

        val discSimple = PersianMathEvaluator.tryEvaluate("۲۰ درصد تخفیف روی ۴۸۰۰")
        assertNotNull(discSimple)
        assertEquals(3_840.0, discSimple!!.value, 0.01)
        assertEquals(960.0, discSimple.secondaryValue ?: 0.0, 0.01)

        val revPct = PersianMathEvaluator.tryEvaluate("۷۲۰ هزار تومن چند درصد ۴ میلیون و ۸۰۰ هزار تومنه؟")
        assertNotNull(revPct)
        assertEquals(15.0, revPct!!.value, 0.01)

        val half = PersianMathEvaluator.tryEvaluate("نصف چهار میلیون و هشتصد")
        assertNotNull(half)
        assertEquals(2_400_000.0, half!!.value, 0.01)
    }

    @Test
    fun `multipliers, spoken arithmetic and non-math guards work properly`() {
        val multDisc = PersianMathEvaluator.tryEvaluate("دو تا ۳۵۰ هزار تومن با ۱۰ درصد تخفیف")
        assertNotNull(multDisc)
        assertEquals(630_000.0, multDisc!!.value, 0.01)

        val mult = PersianMathEvaluator.tryEvaluate("دو تا ۳۵۰ هزار تومن")
        assertNotNull(mult)
        assertEquals(700_000.0, mult!!.value, 0.01)

        val triple = PersianMathEvaluator.tryEvaluate("سه برابر ۲۵۰ هزار")
        assertNotNull(triple)
        assertEquals(750_000.0, triple!!.value, 0.01)

        val sub = PersianMathEvaluator.tryEvaluate("پنج میلیون منهای یک میلیون و دویست هزار")
        assertNotNull(sub)
        assertEquals(3_800_000.0, sub!!.value, 0.01)

        val decMult = PersianMathEvaluator.tryEvaluate("دو ممیز پنج ضربدر چهار")
        assertNotNull(decMult)
        assertEquals(10.0, decMult!!.value, 0.001)

        val halfMult = PersianMathEvaluator.tryEvaluate("سه و نیم ضربدر دویست")
        assertNotNull(halfMult)
        assertEquals(700.0, halfMult!!.value, 0.001)

        val div = PersianMathEvaluator.tryEvaluate("۴ میلیون تقسیم بر ۳")
        assertNotNull(div)
        assertEquals(1_333_333.33, div!!.value, 0.05)

        // Guards MUST return null for non-math intents
        assertNull(PersianMathEvaluator.tryEvaluate("ساعت ۷ و نیم صبح بیدارم کن"))
        assertNull(PersianMathEvaluator.tryEvaluate("زنگ بزن به 09123456789"))
        assertNull(PersianMathEvaluator.tryEvaluate("۱۰ کیلومتر چند مایله"))
    }
}
