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
    fun `detects all major Iranian carriers, foreign numbers, landlines and MNP override`() {
        // +98 0912... / 980912... MUST normalize to 0912... (NEVER 00912 landline!)
        assertEquals("09123456789", IranCarrierDetector.normalizePhone("+98 09123456789"))
        assertEquals("همراه اول", IranCarrierDetector.detectCarrier("+98 09123456789"))
        assertEquals("همراه اول", IranCarrierDetector.detectCarrier("9809123456789"))
        assertEquals("همراه اول", IranCarrierDetector.detectCarrier("+989123456789"))
        assertEquals("همراه اول", IranCarrierDetector.detectCarrier("00989911234567"))

        assertEquals("ایرانسل", IranCarrierDetector.detectCarrier("09351234567"))
        assertEquals("ایرانسل", IranCarrierDetector.detectCarrier("989021234567"))
        assertEquals("ایرانسل", IranCarrierDetector.detectCarrier("09411234567"))
        assertEquals("رایتل", IranCarrierDetector.detectCarrier("09211234567"))
        assertEquals("شاتل موبایل", IranCarrierDetector.detectCarrier("09981234567"))
        assertEquals("آپتل", IranCarrierDetector.detectCarrier("09990123456"))
        assertEquals("سامانتل", IranCarrierDetector.detectCarrier("09999123456"))
        assertEquals("تالیا", IranCarrierDetector.detectCarrier("09321234567"))
        assertEquals("کیش", IranCarrierDetector.detectCarrier("09341234567"))
        // Unknown 09xx MUST be موبایل, NEVER خط ثابت!
        assertEquals("موبایل", IranCarrierDetector.detectCarrier("09551234567"))

        // Foreign numbers
        assertEquals("شماره بین‌المللی", IranCarrierDetector.detectCarrier("+442079460958"))
        assertEquals("شماره بین‌المللی", IranCarrierDetector.detectCarrier("00442079460958"))

        // Official 31 province landline codes
        assertEquals("خط ثابت", IranCarrierDetector.detectCarrier("02188776655"))
        assertEquals("خط ثابت", IranCarrierDetector.detectCarrier("03132221100"))

        // Custom label (MNP ported number) ALWAYS wins!
        assertEquals("ایرانسل", IranCarrierDetector.detectCarrier("09123456789", customLabel = "ایرانسل"))
    }

    @Test
    fun `groups 5 Matins with duplicate normalized numbers into exactly 5 ContactPersons`() {
        val rows = listOf(
            RawPhoneRow(1L, "متین رضایی", "+98 09121112822"),
            RawPhoneRow(1L, "متین رضایی", "09121112822"),
            RawPhoneRow(1L, "متین رضایی", "09351110402"),
            RawPhoneRow(2L, "متین احمدی", "00989122222822"),
            RawPhoneRow(2L, "متین احمدی", "09122221328"),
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

        // Single-shot carrier filter narrows ONLY to Matin 1's Irancell line!
        val irancellOnly = ContactMatcher.filterByCarrier(people, "ایرانسل")
        assertEquals(1, irancellOnly.size)
        assertEquals("09351110402", irancellOnly.first().numbers.first().normalizedNumber)
    }

    @Test
    fun `single contact with distinct carriers asks by carrier name`() {
        val rows = listOf(
            RawPhoneRow(10L, "متین", "09351112233"),
            RawPhoneRow(10L, "متین", "09984445566"),
        )
        val people = ContactMatcher.groupAndMatchPeople(rows, "متین")
        val dis = ContactMatcher.buildDisambiguation(people, "زنگ بزنم", "call", isFa = true)
        assertTrue(dis.displayPrompt.contains("ایرانسلش"))
        assertTrue(dis.displayPrompt.contains("شاتل"))
        assertEquals(2, dis.options.size)

        val picked = ContactMatcher.matchFollowUpChoice(dis.options, null, "ایرانسل")
        assertNotNull(picked)
        assertEquals("09351112233", picked?.payload)
    }

    @Test
    fun `single contact with two same-carrier Irancell lines asks last four digits as TTS pairs`() {
        val rows = listOf(
            RawPhoneRow(20L, "متین", "09350005326"),
            RawPhoneRow(20L, "متین", "09350001328"),
        )
        val people = ContactMatcher.groupAndMatchPeople(rows, "متین")
        val dis = ContactMatcher.buildDisambiguation(people, "زنگ بزنم", "call", isFa = true)
        assertTrue(dis.displayPrompt.contains("ایرانسل"))
        assertTrue(dis.displayPrompt.contains("۵۳۲۶"))
        assertTrue(dis.spokenPrompt.contains("پنجاه و سه، بیست و شش"))
        assertTrue(dis.spokenPrompt.contains("سیزده، بیست و هشت"))

        val picked = ContactMatcher.matchFollowUpChoice(dis.options, null, "1328")
        assertNotNull(picked)
        assertEquals("09350001328", picked?.payload)
    }
}
