package com.nava.lifeos.skills

import android.content.Context
import android.content.Intent
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.PersianNormalizer
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.ClarificationKind
import com.nava.lifeos.core.skills.ClarificationOption
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.DialogStateManager
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.PendingClarification
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.core.voice.PersianSpeechFormatter
import com.nova.lifeos.NovaNotificationListener
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import javax.inject.Inject

/**
 * Zero-OAuth, privacy-first Email / Gmail notification reader.
 * Reads strictly from NovaNotificationListener's local on-device cache — zero Google login, zero cloud API.
 */
class EmailNotificationSkill @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dialogStateManager: DialogStateManager,
) : NavaSkill {

    override val id = "email_notification"
    override val category = SkillCategory.COMMUNICATION
    override val priority = 88

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.ReadEmails ||
            (parsed.intent is UtteranceIntent.FollowUpChoice && context.pending?.originalSkillId == id)

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val isFa = context.isPersian

        if (parsed.intent is UtteranceIntent.FollowUpChoice) {
            val pending = context.pending ?: return SkillResult.NotHandled()
            val choice = PersianNormalizer.prepareForNlu(parsed.intent.text)
            val confirmed = Regex("آره|بله|اره|باز کن|بازش کن|حتما|باشه|اوکی|yes|open|ok|0").containsMatchIn(choice) ||
                parsed.intent.index == 0
            if (confirmed) {
                val pkg = pending.actionPayload.ifBlank { "com.google.android.gm" }
                return openEmailApp(pkg, isFa)
            }
            return SkillResult.SpokenReply(
                replyText = if (isFa) "باشه، بازش نمی‌کنم." else "Okay, won't open it.",
            )
        }

        if (!NovaNotificationListener.isConnected()) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) {
                    "برای خوندن اعلان ایمیل و جیمیل بدون ورود به حساب، دسترسی اعلان‌ها لازمه. روی کارت زیر بزن تا تنظیماتش باز بشه."
                } else {
                    "Notification Access is needed to read incoming email alerts privately. Tap the card below to enable it."
                },
                card = ActionCardData(
                    type = "settings_notif",
                    title = if (isFa) "فعال‌سازی دسترسی اعلان‌ها" else "Enable Notification Access",
                    subtitle = if (isFa) "برای خواندن محلی ایمیل‌ها روی گوشی" else "For on-device email reading",
                    payload = "action:notification_settings",
                ),
            )
        }

        val appFilter = (parsed.intent as UtteranceIntent.ReadEmails).appFilter
        val rawJson = NovaNotificationListener.getRecentEmailsJson()
        val emails = parseEmails(rawJson, appFilter)

        if (emails.isEmpty()) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) "ایمیل جدیدی در اعلان‌ها پیدا نکردم." else "No recent email notifications found.",
                card = ActionCardData("email", if (isFa) "ایمیل‌ها" else "Emails", if (isFa) "صندوق اعلان‌ها خالی است" else "No email alerts"),
            )
        }

        val unreadCount = emails.count { !it.isRead }.takeIf { it > 0 } ?: emails.size
        val latest = emails.first()
        val appLabel = when (latest.packageName) {
            "com.google.android.gm" -> if (isFa) "جیمیل" else "Gmail"
            "com.microsoft.office.outlook" -> if (isFa) "اوت‌لوک" else "Outlook"
            "com.yahoo.mobile.client.android.mail" -> if (isFa) "یاهو میل" else "Yahoo Mail"
            else -> if (isFa) "ایمیل" else "Email"
        }

        NovaNotificationListener.markEmailsRead()

        val subjectPart = if (latest.subject.isNotBlank()) " با موضوع ${latest.subject}" else ""
        val reply = if (isFa) {
            "${PersianNormalizer.toPersianDigits(unreadCount.toString())} ایمیل جدید داری. آخرینش از طرف ${latest.sender}$subjectPart هست. $appLabel رو باز کنم؟"
        } else {
            "You have $unreadCount recent emails. Latest from ${latest.sender}: ${latest.subject}. Open $appLabel?"
        }

        return SkillResult.NeedClarification(
            prompt = reply,
            spokenText = if (isFa) PersianSpeechFormatter.formatForSpeech(reply) else reply,
            clarification = PendingClarification(
                kind = ClarificationKind.CONFIRM_ACTION,
                prompt = if (isFa) "$appLabel رو باز کنم؟" else "Open $appLabel?",
                originalSkillId = id,
                options = listOf(
                    ClarificationOption(label = if (isFa) "آره، باز کن" else "Yes, open", payload = "OPEN"),
                    ClarificationOption(label = if (isFa) "نه، ممنون" else "No", payload = "CANCEL"),
                ),
                actionPayload = latest.packageName,
            ),
            card = ActionCardData(
                type = "email",
                title = latest.sender,
                subtitle = latest.subject.ifBlank { latest.snippet }.take(120),
                payload = latest.packageName,
            ),
        )
    }

    private fun openEmailApp(pkg: String, isFa: Boolean): SkillResult {
        val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: context.packageManager.getLaunchIntentForPackage("com.google.android.gm")
        val ok = if (launch != null) {
            runCatching {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                true
            }.getOrDefault(false)
        } else false
        return SkillResult.SpokenReply(
            replyText = if (ok) {
                if (isFa) "برنامه ایمیل باز شد." else "Opened email app."
            } else {
                if (isFa) "برنامه ایمیل روی گوشی پیدا نشد." else "Email app not found on device."
            },
        )
    }

    private data class CachedEmail(
        val sender: String,
        val subject: String,
        val snippet: String,
        val packageName: String,
        val isRead: Boolean,
    )

    private fun parseEmails(rawJson: String, appFilter: String?): List<CachedEmail> {
        return runCatching {
            val arr = JSONArray(rawJson)
            val list = ArrayList<CachedEmail>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val pkg = o.optString("packageName")
                if (appFilter == "gmail" && pkg != "com.google.android.gm") continue
                list.add(
                    CachedEmail(
                        sender = o.optString("sender").ifBlank { "فرستنده ناشناس" },
                        subject = o.optString("subject"),
                        snippet = o.optString("snippet"),
                        packageName = pkg.ifBlank { "com.google.android.gm" },
                        isRead = o.optBoolean("isRead", false),
                    ),
                )
            }
            list
        }.getOrDefault(emptyList())
    }
}
