package com.nava.lifeos.skills

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import androidx.core.content.ContextCompat
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.PersianNormalizer
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.ClarificationKind
import com.nava.lifeos.core.skills.ClarificationOption
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.PendingClarification
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.data.CallMode
import com.nova.lifeos.sms.SmsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject

/**
 * Headless Emergency SOS Skill:
 * ALWAYS shows a glass confirmation/cancel card BEFORE sending SMS (+ optional GPS if permitted)
 * and launching dialer/direct call to the configured emergency contact!
 */
class SosSkill @Inject constructor(
    @ApplicationContext private val context: Context,
) : NavaSkill {
    override val id = "sos"
    override val category = SkillCategory.SAFETY
    override val priority = 99

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.TriggerSos ||
            (parsed.intent is UtteranceIntent.FollowUpChoice && context.pending?.originalSkillId == id)

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val isFa = context.isPersian

        if (parsed.intent is UtteranceIntent.FollowUpChoice && context.pending != null) {
            val reply = PersianNormalizer.normalizeBasic(parsed.intent.text)
            val confirmed = parsed.intent.index == 0 ||
                Regex("تایید|تائید|بله|اره|آره|باشه|انجام بده|بفرست|بزن|yes|confirm|ok").containsMatchIn(reply)
            val cancelled = parsed.intent.index == 1 ||
                Regex("لغو|نه|نخیر|کنسل|بیخیال|cancel|no").containsMatchIn(reply)
            if (cancelled) {
                return SkillResult.SpokenReply(
                    replyText = if (isFa) "حالت اضطراری لغو شد." else "Emergency SOS cancelled.",
                )
            }
            if (confirmed) {
                return triggerEmergency(
                    name = context.emergencyContactName.ifBlank { if (isFa) "مخاطب اضطراری" else "Emergency contact" },
                    number = context.emergencyContactNumber,
                    includeGps = context.sosIncludeGps,
                    callMode = context.callMode,
                    isFa = isFa,
                )
            }
            return SkillResult.NeedClarification(
                prompt = if (isFa) "برای ارسال پیام و تماس اضطراری بگو تایید، یا بگو لغو." else "Say confirm to send SOS, or cancel.",
                clarification = context.pending,
            )
        }

        val num = context.emergencyContactNumber.trim()
        if (num.isBlank()) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) {
                    "هنوز مخاطب اضطراری ثبت نشده. از بخش تنظیمات شماره اضطراری رو وارد کن."
                } else {
                    "No emergency contact configured yet. Add one in Settings first."
                },
                card = ActionCardData("sos", if (isFa) "تنظیم مخاطب اضطراری" else "Emergency contact missing", if (isFa) "از تنظیمات اضافه کنید" else "Set in Settings"),
            )
        }

        val label = context.emergencyContactName.ifBlank { num }
        val prompt = if (isFa) {
            "مطمئنی پیام اضطراری بفرستم و به $label زنگ بزنم؟ بگو تایید یا لغو."
        } else {
            "Send an emergency SMS and call $label? Say confirm or cancel."
        }
        return SkillResult.NeedClarification(
            prompt = prompt,
            clarification = PendingClarification(
                kind = ClarificationKind.CONFIRM_ACTION,
                prompt = prompt,
                originalSkillId = id,
                options = listOf(
                    ClarificationOption(
                        label = if (isFa) "تایید و ارسال اضطراری" else "Confirm & send SOS",
                        subtitle = label,
                        payload = num,
                    ),
                    ClarificationOption(
                        label = if (isFa) "لغو" else "Cancel",
                        subtitle = if (isFa) "بدون ارسال" else "Abort",
                        payload = "cancel",
                    ),
                ),
            ),
            card = ActionCardData("sos", if (isFa) "تایید حالت اضطراری" else "Confirm SOS", label),
        )
    }

    private fun triggerEmergency(
        name: String,
        number: String,
        includeGps: Boolean,
        callMode: CallMode,
        isFa: Boolean,
    ): SkillResult {
        val locPart = if (includeGps) getOptionalLocationUrl() else null
        val smsBody = if (isFa) {
            "پیام اضطراری از طریق دستیار نوا: نیاز به کمک دارم.${if (locPart != null) "\nموقعیت: $locPart" else ""}"
        } else {
            "Emergency alert from Nava: I need help.${if (locPart != null) "\nLocation: $locPart" else ""}"
        }

        val smsRes = runCatching { SmsRepository.sendSmsWithSim(context, -1, number, smsBody) }.getOrNull()

        val clean = number.replace(Regex("[^+0-9*#]"), "")
        val canDirect = callMode == CallMode.DIRECT &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val callIntent = Intent(if (canDirect) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(clean)}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(callIntent) }

        val reply = if (isFa) {
            if (smsRes?.sentDirect == true) "پیام اضطراری برای $name ارسال شد و تماس آماده است."
            else "در حال آماده‌سازی پیام و تماس اضطراری با $name."
        } else {
            "Emergency alert initiated for $name."
        }
        return SkillResult.SpokenReply(
            replyText = reply,
            card = ActionCardData("sos", name, if (locPart != null) "GPS included" else clean),
        )
    }

    private fun getOptionalLocationUrl(): String? {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return null
        return runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            var best: Location? = null
            if (fine) {
                best = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            }
            if (best == null) {
                best = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            }
            best?.let { String.format(Locale.US, "https://maps.google.com/?q=%.5f,%.5f", it.latitude, it.longitude) }
        }.getOrNull()
    }
}
