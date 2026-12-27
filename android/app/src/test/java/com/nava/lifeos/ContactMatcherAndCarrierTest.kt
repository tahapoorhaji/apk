package com.nava.lifeos

import com.nava.lifeos.core.nlu.ContactMatcher
import com.nava.lifeos.core.nlu.IranCarrierDetector
import com.nava.lifeos.core.nlu.RawPhoneRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactMatcherAndCarrierTest {

    @Test
    fun `detects all major Iranian carriers and landlines`() {
        assertEquals("همراه اول", IranCarrierDetector.detectCarrier("+989123456789"))
        assertEquals("همراه اول", IranCarrierDetector.detectCarrier("00989911234567"))
        assertEquals("ایرانسل", IranCarrierDetector.detectCarrier("09351234567"))
        assertEquals("ایرانسل", IranCarrierDetector.detectCarrier("989021234567"))
        assertEquals("رایتل", IranCarrierDetector.detectCarrier("09211234567"))
        assertEquals("شاتل", IranCarrierDetector.detectCarrier("09981234567"))
        assertEquals("خط ثابت", IranCarrierDetector.detectCarrier("02188776655"))
    }

    @Test
    fun `groups 5 Matins with duplicate normalized numbers into exactly 5 ContactPersons`() {
        val rows = listOf(
            // Matin 1 has 2 unique numbers + 1 formatting duplicate (+98912... == 0912...)
            RawPhoneRow(1L, "متین رضایی", "+989121112822"),
            RawPhoneRow(1L, "متین رضایی", "09121112822"),
            RawPhoneRow(1L, "متین رضایی", "09351110402"),
            // Matin 2 has 2 unique Hamrah-e-Aval numbers
            RawPhoneRow(2L, "متین احمدی", "00989122222822"),
            RawPhoneRow(2L, "متین احمدی", "09122221328"),
            // Matins 3, 4, 5 have 1 number each (total rows = 9, unique people = 5!)
            RawPhoneRow(3L, "متین کریمی", "09213334455"),
            RawPhoneRow(4L, "متین حسینی", "09984445566"),
            RawPhoneRow(5L, "متین موسوی", "02155667788"),
            RawPhoneRow(5L, "متین موسوی", "982155667788"),
        )
        val people = ContactMatcher.groupAndMatchPeople(rows, "متین", limit = 10)
        assertEquals(5, people.size)
        assertEquals(2, people.first { it.contactId == 1L }.numbers.size)
        assertEquals(2, people.first { it.contactId == 2L }.numbers.size)
        assertEquals(1, people.first { it.contactId == 5L }.numbers.size)
    }

    @Test
    fun `single contact with distinct carriers asks by carrier name`() {
        val rows = listOf(
            RawPhoneRow(10L, "متین", "09351112233"), // Irancell
            RawPhoneRow(10L, "متین", "09984445566"), // Shatel
        )
        val people = ContactMatcher.groupAndMatchPeople(rows, "متین")
        val dis = ContactMatcher.buildDisambiguation(people, "زنگ بزنم", "call", isFa = true)
        assertTrue(dis.displayPrompt.contains("ایرانسلش"))
        assertTrue(dis.displayPrompt.contains("شاتلش"))
        assertEquals(2, dis.options.size)

        val picked = ContactMatcher.matchFollowUpChoice(dis.options, null, "ایرانسل")
        assertNotNull(picked)
        assertEquals("09351112233", picked?.payload)
    }

    @Test
    fun `single contact with same carrier asks by last four digits with natural TTS pairs`() {
        val rows = listOf(
            RawPhoneRow(20L, "متین", "09120002822"),
            RawPhoneRow(20L, "متین", "09120001328"),
        )
        val people = ContactMatcher.groupAndMatchPeople(rows, "متین")
        val dis = ContactMatcher.buildDisambiguation(people, "زنگ بزنم", "call", isFa = true)
        assertTrue(dis.displayPrompt.contains("همراه اول"))
        assertTrue(dis.displayPrompt.contains("۲۸۲۲"))
        assertTrue(dis.displayPrompt.contains("۱۳۲۸"))
        assertTrue(dis.spokenPrompt.contains("بیست و هشت، بیست و دو"))
        assertTrue(dis.spokenPrompt.contains("سیزده، بیست و هشت"))

        val picked = ContactMatcher.matchFollowUpChoice(dis.options, null, "1328")
        assertNotNull(picked)
        assertEquals("09120001328", picked?.payload)
    }
}
