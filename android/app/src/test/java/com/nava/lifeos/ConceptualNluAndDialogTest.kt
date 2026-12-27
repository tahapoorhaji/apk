package com.nava.lifeos

import com.nava.lifeos.core.nlu.NavaIntentParser
import com.nava.lifeos.core.nlu.PersianConceptOntology
import com.nava.lifeos.core.nlu.PersianSlotExtractor
import com.nava.lifeos.core.nlu.SemanticPrototypeRouter
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ClarificationKind
import com.nava.lifeos.core.skills.ClarificationOption
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.DialogStateManager
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.PendingClarification
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillRegistry
import com.nava.lifeos.core.skills.SkillResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConceptualNluAndDialogTest {

    @Test
    fun `conceptual natural Persian commands parse cleanly`() {
        val nav1 = NavaIntentParser.parse("بریم برج میلاد").intent as UtteranceIntent.Navigate
        assertEquals("برج میلاد", nav1.destination)

        val nav2 = NavaIntentParser.parse("چطوری برم آزادی").intent as UtteranceIntent.Navigate
        assertEquals("آزادی", nav2.destination)

        val call = NavaIntentParser.parse("به ایرانسل متین زنگ بزن").intent as UtteranceIntent.CallContact
        assertEquals("متین", call.query)
        assertEquals("ایرانسل", call.carrierFilter)

        val wiki = NavaIntentParser.parse("دروازه چیه؟").intent as UtteranceIntent.KnowledgeQuery
        assertEquals("دروازه", wiki.topic)

        val exp = NavaIntentParser.parse("۲۵۰ هزار تومن خرج ناهار کردم").intent as UtteranceIntent.FinanceLog
        assertEquals(250_000L, exp.amountToman)
        assertEquals("خوراک", exp.categoryFa)

        val split = NavaIntentParser.parse("دنگ ۴ نفر روی ۱ میلیون و ۲۰۰ هزار تومن چقدره؟").intent as UtteranceIntent.FinanceSplit
        assertEquals(4, split.peopleCount)
        assertEquals(1_200_000L, split.totalToman)

        val ev = NavaIntentParser.parse("ساعت ۴ امروز جلسه بذار").intent as UtteranceIntent.AddCalendarEvent
        assertEquals(0, ev.dayOffset)
        assertEquals(16, ev.hour)

        val sin = NavaIntentParser.parse("سینوس ۳۰ درجه چنده؟").intent as UtteranceIntent.ScientificCalc
        assertEquals(0.5, sin.result.value, 0.01)

        val unit = NavaIntentParser.parse("۱۰ کیلومتر چند مایله").intent as UtteranceIntent.UnitConvert
        assertEquals(6.2137, unit.result.value, 0.02)

        assertTrue(PersianConceptOntology.matches("بریم برج میلاد", PersianConceptOntology.Concept.NAVIGATE))
    }

    @Test
    fun `compound Persian money and semantic router classify correctly`() {
        val amt = PersianSlotExtractor.parseCompoundPersianAmount("چهار میلیون و هشتصد هزار تومن")
        assertNotNull(amt)
        assertEquals(4_800_000.0, amt!!.value, 0.1)

        val sem = SemanticPrototypeRouter.classifyPure("بریم برج میلاد")
        assertNotNull(sem)
        assertEquals("navigate", sem!!.intentId)

        val semWiki = SemanticPrototypeRouter.classifyPure("دروازه چیه")
        assertNotNull(semWiki)
        assertEquals("knowledge", semWiki!!.intentId)
    }

    @Test
    fun `DialogStateManager handles pronouns, more than 4 word replies, READ_MORE and post-TTS expiration`() = runTest {
        val dm = DialogStateManager()
        val now = 1_000_000L

        // 2-minute pronoun memory
        dm.recordAction("flashlight")
        val off = dm.resolveContextualFollowUp("خاموشش کن", nowMs = now)
        assertTrue(off is UtteranceIntent.Flashlight && off.enabled == false)

        dm.recordAction("brightness")
        val brighter = dm.resolveContextualFollowUp("بیشترش کن", nowMs = now)
        assertTrue(brighter is UtteranceIntent.Brightness && brighter.action == "up")

        dm.recordAction("music")
        val next = dm.resolveContextualFollowUp("بعدی", nowMs = now)
        assertTrue(next is UtteranceIntent.MediaControl && next.action == "next")

        dm.recordAction("call", targetName = "متین", targetValue = "09350001234")
        val textHim = dm.resolveContextualFollowUp("بهش پیام بده رسیدم", nowMs = now)
        assertTrue(textHim is UtteranceIntent.SendSms && textHim.recipient == "متین" && textHim.body == "رسیدم")

        // Post-TTS expiration window starts ONLY after onTtsEnded()
        val pending = PendingClarification(
            kind = ClarificationKind.CONTACT_DISAMBIGUATION,
            prompt = "کدوم خط متین؟",
            originalSkillId = "call",
            options = listOf(ClarificationOption("متین (ایرانسل)", payload = "09350001234", carrierHint = "ایرانسل")),
        )
        dm.setPending(pending)
        dm.onTtsEnded(nowMs = now)
        assertNotNull(dm.activePending(nowMs = now + 30_000L))
        assertEquals(null, dm.activePending(nowMs = now + 40_000L))

        // Long (>4-word) natural follow-up reply still routes cleanly!
        dm.setPending(pending)
        val callStub = object : NavaSkill {
            override val id = "call"
            override val category = SkillCategory.COMMUNICATION
            override val priority = 88
            override fun canHandle(parsed: com.nava.lifeos.core.nlu.ParsedUtterance, context: DialogContext): Boolean =
                parsed.intent is UtteranceIntent.FollowUpChoice && context.pending?.originalSkillId == id
            override suspend fun execute(parsed: com.nava.lifeos.core.nlu.ParsedUtterance, context: DialogContext): SkillResult =
                SkillResult.SpokenReply("matched:${(parsed.intent as UtteranceIntent.FollowUpChoice).text}")
        }
        val registry = SkillRegistry(setOf(callStub), dm)
        val res = registry.dispatch("به خط ایرانسلش لطفا زنگ بزن", DialogContext()) as SkillResult.SpokenReply
        assertTrue(res.replyText.startsWith("matched:"))

        // Edit-confirm ("نه بگو دارم میام")
        dm.setPending(
            PendingClarification(
                kind = ClarificationKind.CONFIRM_ACTION,
                prompt = "بفرستم؟",
                originalSkillId = "sms",
                options = listOf(ClarificationOption("تایید")),
            ),
        )
        val edit = dm.resolveContextualFollowUp("نه بگو دارم میام", nowMs = System.currentTimeMillis())
        assertTrue(edit is UtteranceIntent.FollowUpChoice && edit.text == "EDIT:دارم میام")

        // Wikipedia READ_MORE
        dm.setPending(
            PendingClarification(
                kind = ClarificationKind.READ_MORE,
                prompt = "بیشتر بخونم؟",
                originalSkillId = "knowledge_online",
                options = listOf(ClarificationOption("بیشتر بگو")),
                actionPayload = "ادامه متن",
            ),
        )
        val more = dm.resolveContextualFollowUp("بیشتر بگو", nowMs = System.currentTimeMillis())
        assertTrue(more is UtteranceIntent.FollowUpChoice && more.text == "READ_MORE")
    }
}
