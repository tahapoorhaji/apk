package com.nava.lifeos

import android.content.Intent
import com.nava.lifeos.core.nlu.AppMatcher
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
import com.nava.lifeos.skills.BankOtpSkill
import com.nava.lifeos.skills.MessengerSkill
import com.nava.lifeos.skills.NavigationSkill
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
    fun `navigation handles Neshan, Balad, Google Maps, Waze and nearest POI`() {
        val generic = NavaIntentParser.parse("منو ببر برج میلاد").intent as UtteranceIntent.Navigate
        assertEquals("برج میلاد", generic.destination)

        val neshan = NavaIntentParser.parse("با نشان برو میدان آزادی").intent as UtteranceIntent.Navigate
        assertEquals(NavigatorApp.NESHAN, neshan.preferredApp)
        assertEquals("میدان آزادی", neshan.destination)

        val poi = NavaIntentParser.parse("نزدیک‌ترین پمپ بنزین").intent as UtteranceIntent.Navigate
        assertTrue(poi.isPoiSearch)
        assertTrue(poi.destination.contains("پمپ بنزین"))

        // Verify real package targeting for BOTH Play Store & Bazaar Neshan/Balad + Waze + Google Maps
        val installed = mapOf(
            NavigatorApp.NESHAN to "org.rajman.neshan.traffic.tehran.navigator",
            NavigatorApp.BALAD to "com.baladmaps",
            NavigatorApp.WAZE to "com.waze",
            NavigatorApp.GOOGLE_MAPS to "com.google.android.apps.maps",
        )
        val azadiPt = com.nava.lifeos.core.navigation.GeoPoint(35.6997, 51.3380, "میدان آزادی", "offline")
        val neshanPlan = NavigationSkill.buildNavigationPlan(
            destination = "میدان آزادی",
            preferred = NavigatorApp.NESHAN,
            isPoiSearch = false,
            installedByNav = installed,
            resolvedPoint = azadiPt,
        )
        assertEquals("org.rajman.neshan.traffic.tehran.navigator", neshanPlan.targetPackage)
        assertFalse(neshanPlan.uriString.contains("geo:0,0"))
        assertTrue(neshanPlan.uriString.startsWith("https://nshn.ir/?lat="))

        val miladPt = com.nava.lifeos.core.navigation.GeoPoint(35.7448, 51.3753, "برج میلاد", "offline")
        val baladPlan = NavigationSkill.buildNavigationPlan(
            destination = "برج میلاد",
            preferred = NavigatorApp.BALAD,
            isPoiSearch = false,
            installedByNav = installed,
            resolvedPoint = miladPt,
        )
        assertEquals("com.baladmaps", baladPlan.targetPackage)
        assertFalse(baladPlan.uriString.contains("geo:0,0"))
        assertTrue(baladPlan.uriString.startsWith("https://balad.ir/location?latitude="))

        val wazePlan = NavigationSkill.buildNavigationPlan("ونک", NavigatorApp.WAZE, false, installed)
        assertEquals("waze://?q=%D9%88%D9%86%DA%A9&navigate=yes", wazePlan.uriString)
        assertEquals("com.waze", wazePlan.targetPackage)

        val mapsPlan = NavigationSkill.buildNavigationPlan("Tehran", NavigatorApp.GOOGLE_MAPS, false, installed)
        assertEquals("google.navigation:q=Tehran", mapsPlan.uriString)
    }

    @Test
    fun `messenger deep-links use tg and whatsapp URIs when found and ACTION_SEND when missing`() {
        val tgFound = MessengerSkill.buildMessengerPlan(
            appKey = "telegram",
            installedPackage = "org.telegram.messenger",
            contactName = "علی",
            rawPhone = "09123456789",
            body = "سلام",
        )
        assertEquals(Intent.ACTION_VIEW, tgFound.action)
        assertTrue(tgFound.usedDirectDeepLink)
        assertTrue(tgFound.uriString?.startsWith("tg://resolve?phone=989123456789&text=") == true)

        val waFound = MessengerSkill.buildMessengerPlan(
            appKey = "whatsapp",
            installedPackage = "com.whatsapp",
            contactName = "علی",
            rawPhone = "+989351112233",
            body = "رسیدم",
        )
        assertEquals(Intent.ACTION_VIEW, waFound.action)
        assertTrue(waFound.uriString?.startsWith("whatsapp://send?phone=989351112233&text=") == true)

        val tgMissing = MessengerSkill.buildMessengerPlan(
            appKey = "telegram",
            installedPackage = "org.telegram.messenger",
            contactName = "کیان",
            rawPhone = null,
            body = "سلام",
        )
        assertEquals(Intent.ACTION_SEND, tgMissing.action)
        assertFalse(tgMissing.contactFound)
        assertTrue(tgMissing.replyFa.contains("کیان"))
        assertTrue(tgMissing.replyFa.contains("تلگرام"))
    }

    @Test
    fun `fuzzy ASR slips repair cleanly without breaking الان`() {
        val balad = NavaIntentParser.parse("پلد").intent as UtteranceIntent.LaunchApp
        assertEquals("بلد", balad.query)

        val spotify = NavaIntentParser.parse("اسپوتی فای").intent as UtteranceIntent.LaunchApp
        assertEquals("اسپاتیفای", spotify.query)

        val alarm = NavaIntentParser.parse("آلان ساعت ۸ بذار").intent as UtteranceIntent.SetAlarm
        assertEquals(8, alarm.hour)

        val timeNow = NavaIntentParser.parse("الان ساعت چنده").intent
        assertTrue("Expected TimeAndDate for الان ساعت چنده, got $timeNow", timeNow is UtteranceIntent.TimeAndDate)

        val call = NavaIntentParser.parse("ضنگ بزن به علی").intent as UtteranceIntent.CallContact
        assertEquals("علی", call.query)

        val neshan = NavaIntentParser.parse("با نشانم برو میدان آزادی").intent as UtteranceIntent.Navigate
        assertEquals(NavigatorApp.NESHAN, neshan.preferredApp)

        val sms = NavaIntentParser.parse("پیامامو بخون").intent
        assertTrue(sms is UtteranceIntent.ReadUnreadSms)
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
    fun `verb-less app launch resolves aliases and arbitrary installed apps`() {
        val app = NavaIntentParser.parse("اسپاتیفای").intent as UtteranceIntent.LaunchApp
        assertEquals("اسپاتیفای", app.query)

        val arbitrary = AppMatcher.findBestAmongLabels(
            entries = listOf("com.blubank.app" to "Blubank", "ir.mofid.app" to "Mofid"),
            rawQuery = "بلوبانک",
            minScore = 0.80,
        )
        assertNotNull(arbitrary)
        assertEquals("com.blubank.app", arbitrary?.packageName)
    }

    @Test
    fun `restored headless skills parse calendar, tasks, focus, sos and bank otp`() {
        val ev = NavaIntentParser.parse("فردا ساعت ۴ جلسه با متین بذار").intent as UtteranceIntent.AddCalendarEvent
        assertEquals(1, ev.dayOffset)
        assertEquals(16, ev.hour)
        assertTrue(ev.title.contains("جلسه با متین"))

        val sched = NavaIntentParser.parse("برنامه امروزم چیه؟").intent as UtteranceIntent.ShowSchedule
        assertEquals(0, sched.dayOffset)

        val addTask = NavaIntentParser.parse("خرید نون رو به کارهام اضافه کن").intent as UtteranceIntent.AddTask
        assertEquals("خرید نون", addTask.title)

        val doneTask = NavaIntentParser.parse("تیک خرید نون رو بزن").intent as UtteranceIntent.CompleteTask
        assertEquals("خرید نون", doneTask.titleQuery)

        val focus = NavaIntentParser.parse("۲۵ دقیقه تمرکز بذار").intent as UtteranceIntent.StartFocusTimer
        assertEquals(25, focus.durationMinutes)

        val pomodoro = NavaIntentParser.parse("تایمر پومودورو شروع کن").intent as UtteranceIntent.StartFocusTimer
        assertEquals(25, pomodoro.durationMinutes)

        assertTrue(NavaIntentParser.parse("حالت اضطراری").intent is UtteranceIntent.TriggerSos)
        assertTrue(NavaIntentParser.parse("کد تایید آخر رو بخون و کپی کن").intent is UtteranceIntent.ReadLatestOtp)
        assertTrue(NavaIntentParser.parse("آخرین پیامک بانکیم چیه؟").intent is UtteranceIntent.ReadLatestBankSms)

        assertEquals("482910", BankOtpSkill.extractOtpCode("کد تایید ورود شما: ۴۸۲۹۱۰"))
        assertTrue(BankOtpSkill.isIranianBankSms("MELLAT", "برداشت مبلغ ۵۰۰,۰۰۰ ریال از حساب"))
        assertFalse(BankOtpSkill.isIranianBankSms("MELLAT", "رمز پویا: ۱۲۳۴۵۶"))
    }

    @Test
    fun `skill registry dispatches all 14 categories and honors disambiguation follow-up`() = runTest {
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
                stub("sos", 99) { it is UtteranceIntent.TriggerSos },
                stub("bank_otp", 93) { it is UtteranceIntent.ReadLatestOtp || it is UtteranceIntent.ReadLatestBankSms },
                stub("focus_timer", 92) { it is UtteranceIntent.StartFocusTimer },
                stub("calendar_task", 91) {
                    it is UtteranceIntent.AddCalendarEvent || it is UtteranceIntent.ShowSchedule ||
                        it is UtteranceIntent.AddTask || it is UtteranceIntent.CompleteTask
                },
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
        assertEquals("sos", (registry.dispatch("حالت اضطراری", ctx) as SkillResult.SpokenReply).replyText)
        assertEquals("bank_otp", (registry.dispatch("کد تایید آخر رو بخون و کپی کن", ctx) as SkillResult.SpokenReply).replyText)
        assertEquals("focus_timer", (registry.dispatch("۲۵ دقیقه تمرکز بذار", ctx) as SkillResult.SpokenReply).replyText)
        assertEquals("calendar_task", (registry.dispatch("فردا ساعت ۴ جلسه با متین بذار", ctx) as SkillResult.SpokenReply).replyText)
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

        // Contact disambiguation follow-up routes ordinal, carrier, and last-4-digit replies cleanly!
        val followCtx = DialogContext(
            pending = PendingClarification(
                kind = ClarificationKind.CONTACT_DISAMBIGUATION,
                prompt = "کدوم خط متین؟",
                originalSkillId = "call",
                options = listOf(
                    ClarificationOption("متین (همراه اول)", "09120002822", "09120002822", carrierHint = "همراه اول", lastFourHint = "2822"),
                    ClarificationOption("متین (ایرانسل)", "09350001328", "09350001328", carrierHint = "ایرانسل", lastFourHint = "1328"),
                ),
            ),
        )
        assertEquals("call", (registry.dispatch("اولی", followCtx) as SkillResult.SpokenReply).replyText)
        assertEquals("call", (registry.dispatch("ایرانسل", followCtx) as SkillResult.SpokenReply).replyText)
        assertEquals("call", (registry.dispatch("۲۸۲۲", followCtx) as SkillResult.SpokenReply).replyText)

        // SOS confirmation routes "تایید" directly back to sos skill
        val sosConfirmCtx = DialogContext(
            pending = PendingClarification(
                kind = ClarificationKind.CONFIRM_ACTION,
                prompt = "مطمئنی؟",
                originalSkillId = "sos",
                options = listOf(ClarificationOption("تایید"), ClarificationOption("لغو")),
            ),
        )
        assertEquals("sos", (registry.dispatch("تایید", sosConfirmCtx) as SkillResult.SpokenReply).replyText)
    }

    @Test
    fun `battery reminders, email notifications, weather city and voice settings parse cleanly`() {
        assertTrue(NavaIntentParser.parse("شارژ گوشیم چقدره؟").intent is UtteranceIntent.BatteryStatus)
        assertTrue(NavaIntentParser.parse("چند درصد شارژ دارم؟").intent is UtteranceIntent.BatteryStatus)
        assertTrue(NavaIntentParser.parse("وضعیت باتری").intent is UtteranceIntent.BatteryStatus)

        val batOn = NavaIntentParser.parse("یادآور شارژ رو روشن کن").intent as UtteranceIntent.SetBatteryReminder
        assertTrue(batOn.enabled)

        val batOff = NavaIntentParser.parse("یادآور شارژ رو خاموش کن").intent as UtteranceIntent.SetBatteryReminder
        assertFalse(batOff.enabled)

        val bat80 = NavaIntentParser.parse("یادآور شارژ کامل رو بذار روی ۸۰").intent as UtteranceIntent.SetBatteryReminder
        assertTrue(bat80.enabled)
        assertEquals(80, bat80.thresholdPercent)

        val email1 = NavaIntentParser.parse("ایمیل جدید دارم؟").intent as UtteranceIntent.ReadEmails
        assertEquals(null, email1.appFilter)
        val email2 = NavaIntentParser.parse("جیمیل‌هامو بخون").intent as UtteranceIntent.ReadEmails
        assertEquals("gmail", email2.appFilter)
        assertTrue(NavaIntentParser.parse("آخرین ایمیلم چیه؟").intent is UtteranceIntent.ReadEmails)

        val city1 = NavaIntentParser.parse("شهر من تهرانه").intent as UtteranceIntent.SetDefaultWeatherCity
        assertEquals("تهران", city1.city)
        val city2 = NavaIntentParser.parse("من تو شیرازم").intent as UtteranceIntent.SetDefaultWeatherCity
        assertEquals("شیراز", city2.city)
        val city3 = NavaIntentParser.parse("شهر پیش‌فرضم رو بذار مشهد").intent as UtteranceIntent.SetDefaultWeatherCity
        assertEquals("مشهد", city3.city)

        val wToday = NavaIntentParser.parse("هوای امروز چطوره؟").intent as UtteranceIntent.WeatherQuery
        assertEquals(0, wToday.dayOffset)
        val wTom = NavaIntentParser.parse("هوای فردا مشهد چطوره؟").intent as UtteranceIntent.WeatherQuery
        assertEquals(1, wTom.dayOffset)
        assertEquals("مشهد", wTom.city)
        val wAfter = NavaIntentParser.parse("هوای پس‌فردا چطوره؟").intent as UtteranceIntent.WeatherQuery
        assertEquals(2, wAfter.dayOffset)

        val mute = NavaIntentParser.parse("پاسخ صوتی رو خاموش کن").intent as UtteranceIntent.ChangeNavaSetting
        assertEquals("voice_replies", mute.setting)
        assertEquals(false, mute.boolValue)
        val quiet = NavaIntentParser.parse("ساکت شو").intent as UtteranceIntent.ChangeNavaSetting
        assertEquals("voice_replies", quiet.setting)
        assertEquals(false, quiet.boolValue)
        val unmute = NavaIntentParser.parse("پاسخ صوتی رو روشن کن").intent as UtteranceIntent.ChangeNavaSetting
        assertEquals(true, unmute.boolValue)

        val autoOff = NavaIntentParser.parse("گوش دادن خودکار رو خاموش کن").intent as UtteranceIntent.ChangeNavaSetting
        assertEquals("auto_relisten", autoOff.setting)
        assertEquals(false, autoOff.boolValue)

        val nav = NavaIntentParser.parse("مسیریاب پیش‌فرض رو بذار نشان").intent as UtteranceIntent.ChangeNavaSetting
        assertEquals("navigator", nav.setting)
        assertEquals("neshan", nav.stringValue)

        val openSettings = NavaIntentParser.parse("تنظیمات نوا رو باز کن").intent as UtteranceIntent.OpenNavaScreen
        assertEquals("settings", openSettings.screen)
        val openModels = NavaIntentParser.parse("صفحه صداها و مدل‌ها رو باز کن").intent as UtteranceIntent.OpenNavaScreen
        assertEquals("models", openModels.screen)
    }
}
