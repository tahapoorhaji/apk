package com.nava.lifeos

import com.nava.lifeos.core.nlu.NavaIntentParser
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ClarificationKind
import com.nava.lifeos.core.skills.ClarificationOption
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.PendingClarification
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillRegistry
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.data.NavigatorApp
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavaIntentParserAndSkillRoutingTest {

    @Test
    fun `alarm handles half past and quarter expressions`() {
        val half = NavaIntentParser.parse("ساعت ۷ و نیم بیدارم کن").intent as UtteranceIntent.SetAlarm
        assertEquals(7, half.hour)
        assertEquals(30, half.minute)

        val qTo = NavaIntentParser.parse("آلارم ربع به ۹ بذار").intent as UtteranceIntent.SetAlarm
        assertEquals(8, qTo.hour)
        assertEquals(45, qTo.minute)
    }

    @Test
    fun `relative wake-up timer parses Persian word numbers`() {
        val timer = NavaIntentParser.parse("بیست دقیقه دیگه بیدارم کن").intent as UtteranceIntent.SetTimer
        assertEquals(1200, timer.durationSeconds)
    }

    @Test
    fun `casual and formal call commands match cleanly`() {
        val c1 = NavaIntentParser.parse("میخوام به علی زنگ بزنم").intent as UtteranceIntent.CallContact
        assertEquals("علی", c1.query)

        val c2 = NavaIntentParser.parse("بزنگ به مامان").intent as UtteranceIntent.CallContact
        assertEquals("مامان", c2.query)
    }

    @Test
    fun `sms send takes priority over call when body says زنگ بزن`() {
        val sms = NavaIntentParser.parse("به علی پیامک بده زنگ بزن").intent
        assertTrue("Expected SendSms but got $sms", sms is UtteranceIntent.SendSms)
        sms as UtteranceIntent.SendSms
        assertEquals("علی", sms.recipient)
    }

    @Test
    fun `short Persian messengers bale shad gap match without broken word boundaries`() {
        val bale = NavaIntentParser.parse("تو بله به رضا پیام بده سلام").intent as UtteranceIntent.SendMessengerMessage
        assertEquals("bale", bale.appKey)
        assertEquals("رضا", bale.recipient)
        assertEquals("سلام", bale.body)

        val shad = NavaIntentParser.parse("تو شاد به سارا پیام بده رسیدم").intent as UtteranceIntent.SendMessengerMessage
        assertEquals("shad", shad.appKey)
    }

    @Test
    fun `navigation handles Neshan, Balad, and nearest POI`() {
        val generic = NavaIntentParser.parse("منو ببر برج میلاد").intent as UtteranceIntent.Navigate
        assertEquals("برج میلاد", generic.destination)

        val neshan = NavaIntentParser.parse("با نشان برو میدان آزادی").intent as UtteranceIntent.Navigate
        assertEquals(NavigatorApp.NESHAN, neshan.preferredApp)
        assertEquals("میدان آزادی", neshan.destination)

        val poi = NavaIntentParser.parse("نزدیک‌ترین پمپ بنزین").intent as UtteranceIntent.Navigate
        assertTrue(poi.isPoiSearch)
        assertTrue(poi.destination.contains("پمپ بنزین"))
    }

    @Test
    fun `music search and transport commands parse cleanly`() {
        val play = NavaIntentParser.parse("آهنگ چاوشی بذار").intent as UtteranceIntent.PlayMusicSearch
        assertEquals("چاوشی", play.query)

        val pause = NavaIntentParser.parse("پاز کن").intent as UtteranceIntent.MediaControl
        assertEquals("pause", pause.action)

        val next = NavaIntentParser.parse("آهنگ بعدی").intent as UtteranceIntent.MediaControl
        assertEquals("next", next.action)
    }

    @Test
    fun `sms reading handles unread and specific contact`() {
        assertTrue(NavaIntentParser.parse("پیام‌هامو بخون").intent is UtteranceIntent.ReadUnreadSms)
        val fromAli = NavaIntentParser.parse("پیام‌های علی رو بخون").intent as UtteranceIntent.ReadSmsFrom
        assertEquals("علی", fromAli.senderQuery)
    }

    @Test
    fun `verb-less app launch resolves known Persian app names`() {
        val app = NavaIntentParser.parse("اسپاتیفای").intent as UtteranceIntent.LaunchApp
        assertEquals("اسپاتیفای", app.query)
    }

    @Test
    fun `skill registry dispatches all 10 categories and honors disambiguation follow-up`() = runTest {
        fun stub(skillId: String, prio: Int, matcher: (UtteranceIntent) -> Boolean) = object : NavaSkill {
            override val id = skillId
            override val category = SkillCategory.UTILITIES
            override val priority = prio
            override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
                matcher(parsed.intent) || (parsed.intent is UtteranceIntent.FollowUpChoice && context.pending?.originalSkillId == skillId)
            override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult =
                SkillResult.SpokenReply(skillId)
        }

        val registry = SkillRegistry(
            setOf(
                stub("alarm_timer", 90) { it is UtteranceIntent.SetAlarm || it is UtteranceIntent.SetTimer },
                stub("messenger", 89) { it is UtteranceIntent.SendMessengerMessage },
                stub("call", 88) { it is UtteranceIntent.CallContact },
                stub("sms", 87) { it is UtteranceIntent.ReadUnreadSms || it is UtteranceIntent.ReadSmsFrom || it is UtteranceIntent.SendSms },
                stub("music", 86) { it is UtteranceIntent.PlayMusicSearch || it is UtteranceIntent.MediaControl },
                stub("navigation", 85) { it is UtteranceIntent.Navigate },
                stub("reminder_note", 82) { it is UtteranceIntent.CreateReminder || it is UtteranceIntent.CreateNote },
                stub("device_utility", 80) { it is UtteranceIntent.Flashlight || it is UtteranceIntent.Calculate || it is UtteranceIntent.BatteryStatus },
                stub("app_launch", 70) { it is UtteranceIntent.LaunchApp },
                stub("accessibility_macro", 40) { it is UtteranceIntent.AccessibilityAction },
            ),
        )

        val ctx = DialogContext()
        assertEquals("alarm_timer", (registry.dispatch("بیست دقیقه دیگه بیدارم کن", ctx) as SkillResult.SpokenReply).replyText)
        assertEquals("messenger", (registry.dispatch("تو بله به رضا پیام بده سلام", ctx) as SkillResult.SpokenReply).replyText)
        assertEquals("call", (registry.dispatch("میخوام به علی زنگ بزنم", ctx) as SkillResult.SpokenReply).replyText)
        assertEquals("sms", (registry.dispatch("پیام‌های علی رو بخون", ctx) as SkillResult.SpokenReply).replyText)
        assertEquals("music", (registry.dispatch("آهنگ چاوشی بذار", ctx) as SkillResult.SpokenReply).replyText)
        assertEquals("navigation", (registry.dispatch("منو ببر برج میلاد", ctx) as SkillResult.SpokenReply).replyText)
        assertEquals("reminder_note", (registry.dispatch("یادم بنداز ۳۰ دقیقه دیگه زنگ بزنم", ctx) as SkillResult.SpokenReply).replyText)
        assertEquals("device_utility", (registry.dispatch("۱۵ درصد تخفیف روی ۴ میلیون", ctx) as SkillResult.SpokenReply).replyText)
        assertEquals("app_launch", (registry.dispatch("اسپاتیفای", ctx) as SkillResult.SpokenReply).replyText)
        assertEquals("accessibility_macro", (registry.dispatch("اسکرین شات", ctx) as SkillResult.SpokenReply).replyText)

        // Contact disambiguation follow-up routes directly back to the owning skill!
        val followCtx = DialogContext(
            pending = PendingClarification(
                kind = ClarificationKind.CONTACT_DISAMBIGUATION,
                prompt = "کدوم علی؟",
                originalSkillId = "call",
                options = listOf(
                    ClarificationOption("علی احمدی", "09120000001", "09120000001"),
                    ClarificationOption("علی رضایی", "09120000002", "09120000002"),
                ),
            ),
        )
        assertEquals("call", (registry.dispatch("اولی", followCtx) as SkillResult.SpokenReply).replyText)
    }
}
