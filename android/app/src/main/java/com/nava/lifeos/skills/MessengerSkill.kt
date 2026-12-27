package com.nava.lifeos.skills

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import com.nava.lifeos.core.nlu.ContactMatcher
import com.nava.lifeos.core.nlu.IranCarrierDetector
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.ClarificationKind
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.PendingClarification
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nova.lifeos.NovaAccessibilityService
import com.nova.lifeos.mcp.CapabilityDiscovery
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URLEncoder
import javax.inject.Inject

data class MessengerDispatchPlan(
    val action: String,
    val uriString: String?,
    val targetPackage: String,
    val body: String,
    val usedDirectDeepLink: Boolean,
    val contactFound: Boolean,
    val replyFa: String,
    val replyEn: String,
)

/**
 * API-first Messenger Skill (Telegram, WhatsApp, Eitaa, Bale, Rubika, Soroush, Shad, Gap):
 *  - Step 1: Resolve contact via CONTACT_ID-grouped ContactMatcher (with disambiguation!)
 *  - Step 2: Found -> Telegram `tg://resolve?phone=989...&text=...`, WhatsApp `whatsapp://send?phone=989...&text=...`
 *            (with `https://wa.me/...` fallback), Eitaa/Bale/Rubika ACTION_SEND (+ Accessibility hint if enabled).
 *  - Step 3: Not found -> ACTION_SEND to installed messenger package with clear spoken explanation!
 */
class MessengerSkill @Inject constructor(
    @ApplicationContext private val context: Context,
) : NavaSkill {
    override val id = "messenger"
    override val category = SkillCategory.COMMUNICATION
    override val priority = 89

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.SendMessengerMessage ||
            (parsed.intent is UtteranceIntent.FollowUpChoice && context.pending?.originalSkillId == id)

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val isFa = context.isPersian

        if (parsed.intent is UtteranceIntent.FollowUpChoice && context.pending != null) {
            val chosen = ContactMatcher.matchFollowUpChoice(
                options = context.pending.options,
                index = parsed.intent.index,
                rawReply = parsed.intent.text,
            )
            if (chosen != null) {
                val parts = context.pending.actionPayload.split("\u001F", limit = 2)
                val appKey = parts.getOrElse(0) { "telegram" }
                val body = parts.getOrElse(1) { "" }
                return dispatchWithResolvedPhone(appKey, chosen.label, chosen.payload, body, isFa)
            }
            return SkillResult.NeedClarification(
                prompt = if (isFa) "کدوم گزینه رو میگی؟ مثلاً بگو اولی یا اسم خط." else "Please say first, second, or a carrier name.",
                clarification = context.pending,
            )
        }

        val msg = parsed.intent as? UtteranceIntent.SendMessengerMessage ?: return SkillResult.NotHandled()
        val installedPkg = resolveMessengerPackage(msg.appKey)
            ?: return SkillResult.SpokenReply(
                replyText = if (isFa) "برنامه ${appNameFa(msg.appKey)} روی گوشیت نصب نیست." else "${appNameEn(msg.appKey)} isn't installed.",
            )

        // Step 1: Resolve contact (only if READ_CONTACTS is granted and recipient is present)
        val hasContacts = ContextCompat.checkSelfPermission(this.context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        if (msg.recipient.isNotBlank() && hasContacts) {
            val people = ContactMatcher.findPeople(this.context, msg.recipient, limit = 6)
            if (people.isNotEmpty()) {
                val best = people.first()
                val close = people.filter { best.score - it.score <= 0.14 }
                if (close.size >= 2 || best.numbers.size >= 2) {
                    val dis = ContactMatcher.buildDisambiguation(
                        closePeople = close,
                        actionPhraseFa = "توی ${appNameFa(msg.appKey)} پیام بفرستم",
                        actionPhraseEn = "message on ${appNameEn(msg.appKey)}",
                        isFa = isFa,
                    )
                    return SkillResult.NeedClarification(
                        prompt = dis.displayPrompt,
                        spokenText = dis.spokenPrompt,
                        clarification = PendingClarification(
                            kind = ClarificationKind.CONTACT_DISAMBIGUATION,
                            prompt = dis.displayPrompt,
                            originalSkillId = id,
                            options = dis.options,
                            actionPayload = "${msg.appKey}\u001F${msg.body}",
                        ),
                        card = ActionCardData("disambiguate", dis.cardTitle, dis.cardSubtitle),
                    )
                }
                return dispatchWithResolvedPhone(
                    appKey = msg.appKey,
                    contactLabel = best.displayName,
                    rawPhone = best.numbers.first().normalizedNumber,
                    body = msg.body,
                    isFa = isFa,
                    installedOverride = installedPkg,
                )
            }
        }

        // Step 3: Contact NOT FOUND (or no permission) -> ACTION_SEND picker with clear spoken explanation!
        val plan = buildMessengerPlan(
            appKey = msg.appKey,
            installedPackage = installedPkg,
            contactName = msg.recipient,
            rawPhone = null,
            body = msg.body,
        )
        val ok = executePlan(plan)
        return SkillResult.SpokenReply(
            replyText = if (ok) {
                if (isFa) plan.replyFa else plan.replyEn
            } else {
                if (isFa) "باز کردن ${appNameFa(msg.appKey)} ممکن نشد." else "Couldn't open ${appNameEn(msg.appKey)}."
            },
            card = if (ok) ActionCardData("messenger", appNameFa(msg.appKey), msg.body.ifBlank { msg.recipient }) else null,
        )
    }

    private fun dispatchWithResolvedPhone(
        appKey: String,
        contactLabel: String,
        rawPhone: String,
        body: String,
        isFa: Boolean,
        installedOverride: String? = null,
    ): SkillResult {
        val pkg = installedOverride ?: resolveMessengerPackage(appKey)
            ?: return SkillResult.SpokenReply(
                replyText = if (isFa) "برنامه ${appNameFa(appKey)} روی گوشیت نصب نیست." else "${appNameEn(appKey)} isn't installed.",
            )
        val plan = buildMessengerPlan(
            appKey = appKey,
            installedPackage = pkg,
            contactName = contactLabel,
            rawPhone = rawPhone,
            body = body,
        )
        var ok = executePlan(plan)
        // WhatsApp web fallback if whatsapp:// URI fails to resolve
        if (!ok && appKey == "whatsapp" && !rawPhone.isBlank()) {
            val intl = IranCarrierDetector.toInternationalDigits(rawPhone)
            val enc = URLEncoder.encode(body, "UTF-8").replace("+", "%20")
            val waWeb = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$intl?text=$enc")).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ok = runCatching { this.context.startActivity(waWeb); true }.getOrDefault(false)
        }
        // Final fallback to ACTION_SEND picker inside the same messenger if deep-link didn't resolve
        if (!ok) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, body)
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ok = runCatching { this.context.startActivity(sendIntent); true }.getOrDefault(false)
        }
        return SkillResult.SpokenReply(
            replyText = if (ok) {
                if (isFa) plan.replyFa else plan.replyEn
            } else {
                if (isFa) "باز کردن ${appNameFa(appKey)} ممکن نشد." else "Couldn't open ${appNameEn(appKey)}."
            },
            card = if (ok) ActionCardData("messenger", "$contactLabel · ${appNameFa(appKey)}", body) else null,
        )
    }

    private fun executePlan(plan: MessengerDispatchPlan): Boolean {
        return runCatching {
            val intent = if (plan.action == Intent.ACTION_VIEW && plan.uriString != null) {
                Intent(Intent.ACTION_VIEW, Uri.parse(plan.uriString)).apply {
                    setPackage(plan.targetPackage)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, plan.body)
                    setPackage(plan.targetPackage)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            if (intent.resolveActivity(this.context.packageManager) != null) {
                this.context.startActivity(intent)
                if (plan.usedDirectDeepLink && NovaAccessibilityService.isServiceConnected() &&
                    plan.targetPackage in setOf("ir.eitaa.messenger", "ir.nasim", "app.rbmain.a")
                ) {
                    NovaAccessibilityService.armAutoClickLabels(plan.targetPackage, arrayOf("Send", "ارسال"))
                }
                true
            } else false
        }.getOrDefault(false)
    }

    private fun resolveMessengerPackage(appKey: String): String? {
        val candidates = MESSENGER_PACKAGES[appKey] ?: return null
        return CapabilityDiscovery.findFirstInstalled(context, *candidates)
    }

    companion object {
        val MESSENGER_PACKAGES: Map<String, Array<String>> = mapOf(
            "telegram" to arrayOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram", "org.telegram.plus"),
            "whatsapp" to arrayOf("com.whatsapp", "com.whatsapp.w4b"),
            "eitaa" to arrayOf("ir.eitaa.messenger"),
            "bale" to arrayOf("ir.nasim"),
            "rubika" to arrayOf("app.rbmain.a", "ir.resaneh1.iptv"),
            "soroush" to arrayOf("mobi.mmdt.ott", "ir.splus.messenger"),
            "shad" to arrayOf("ir.medu.shad"),
            "gap" to arrayOf("com.gapafzar.messenger"),
        )

        /**
         * Pure-JVM testable planner enforcing API/Deep-Link first -> ACTION_SEND picker fallback!
         */
        fun buildMessengerPlan(
            appKey: String,
            installedPackage: String,
            contactName: String,
            rawPhone: String?,
            body: String,
        ): MessengerDispatchPlan {
            val faName = appNameFa(appKey)
            val enName = appNameEn(appKey)
            val intl = rawPhone?.let { IranCarrierDetector.toInternationalDigits(it) }.orEmpty()
            val encoded = URLEncoder.encode(body, "UTF-8").replace("+", "%20")

            if (intl.isNotEmpty()) {
                when (appKey) {
                    "telegram" -> {
                        val uri = if (body.isNotBlank()) {
                            "tg://resolve?phone=$intl&text=$encoded"
                        } else {
                            "tg://resolve?phone=$intl"
                        }
                        return MessengerDispatchPlan(
                            action = Intent.ACTION_VIEW,
                            uriString = uri,
                            targetPackage = installedPackage,
                            body = body,
                            usedDirectDeepLink = true,
                            contactFound = true,
                            replyFa = "چت $contactName تو $faName با متنت باز شد، کافیه دکمه ارسال رو بزنی.",
                            replyEn = "Opened $contactName on $enName with your message ready.",
                        )
                    }
                    "whatsapp" -> {
                        return MessengerDispatchPlan(
                            action = Intent.ACTION_VIEW,
                            uriString = "whatsapp://send?phone=$intl&text=$encoded",
                            targetPackage = installedPackage,
                            body = body,
                            usedDirectDeepLink = true,
                            contactFound = true,
                            replyFa = "چت $contactName تو $faName با متنت باز شد، کافیه دکمه ارسال رو بزنی.",
                            replyEn = "Opened $contactName on $enName with your message ready.",
                        )
                    }
                    else -> {
                        return MessengerDispatchPlan(
                            action = Intent.ACTION_SEND,
                            uriString = null,
                            targetPackage = installedPackage,
                            body = body,
                            usedDirectDeepLink = false,
                            contactFound = true,
                            replyFa = "$faName رو با متنت باز کردم تا برای $contactName ارسال کنی.",
                            replyEn = "Opened $enName with your message ready for $contactName.",
                        )
                    }
                }
            }

            // Contact NOT found -> explicit ACTION_SEND + clear spoken explanation!
            val missingLabel = contactName.ifBlank { "مخاطب" }
            val missingEn = contactName.ifBlank { "the contact" }
            return MessengerDispatchPlan(
                action = Intent.ACTION_SEND,
                uriString = null,
                targetPackage = installedPackage,
                body = body,
                usedDirectDeepLink = false,
                contactFound = false,
                replyFa = "$missingLabel توی لیست مخاطبات نبود؛ $faName رو با متنت باز کردم، خودت مخاطب رو انتخاب کن تا فرستاده بشه.",
                replyEn = "$missingEn wasn't in your contacts; opened $enName with your message so you can pick the recipient.",
            )
        }

        fun appNameFa(key: String): String = when (key) {
            "telegram" -> "تلگرام"
            "whatsapp" -> "واتساپ"
            "eitaa" -> "ایتا"
            "bale" -> "بله"
            "rubika" -> "روبیکا"
            "soroush" -> "سروش"
            "shad" -> "شاد"
            "gap" -> "گپ"
            else -> key
        }

        fun appNameEn(key: String): String = when (key) {
            "telegram" -> "Telegram"
            "whatsapp" -> "WhatsApp"
            "eitaa" -> "Eitaa"
            "bale" -> "Bale"
            "rubika" -> "Rubika"
            "soroush" -> "Soroush"
            "shad" -> "Shad"
            "gap" -> "Gap"
            else -> key
        }
    }
}
