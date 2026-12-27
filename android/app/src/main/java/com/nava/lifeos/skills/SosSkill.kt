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
import com.nava.lifeos.core.skills.DialogStateManager
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.PendingClarification
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.data.CallMode
import com.nava.lifeos.data.EmergencyContact
import com.nova.lifeos.sms.SmsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject

/**
 * Multi-contact Emergency SOS Skill with custom message & optional GPS link.
 * ALWAYS shows a glass confirmation/cancel card BEFORE sending SMS or placing a call!
 */
class SosSkill @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dialogStateManager: DialogStateManager,
) : NavaSkill {
    override val id = "sos"
    override val category = SkillCategory.SAFETY
    override val priority = 99

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.TriggerSos ||
            (parsed.intent is UtteranceIntent.FollowUpChoice && context.pending?.originalSkillId == id)

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val isFa = context.isPersian
        val contacts = resolveContacts(context)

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
                    contacts = contacts,
                    customMessage = context.sosCustomMessage,
                    includeGps = context.sosIncludeGps,
                    callMode = context.callMode,
                    isFa = isFa,
                )
            }
            dialogStateManager.extendPending()
            return SkillResult.NeedClarification(
                prompt = if (isFa) "برای ارسال پیام و تماس اضطراری بگو تایید، یا بگو لغو." else "Say confirm to send SOS, or cancel.",
                clarification = context.pending,
            )
        }

        if (contacts.isEmpty()) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) {
                    "هنوز مخاطب اضطراری ثبت نشده. از بخش تنظیمات شماره اضطراری رو وارد کن."
                } else {
                    "No emergency contact configured yet. Add one in Settings first."
                },
                card = ActionCardData("sos", if (isFa) "تنظیم مخاطب اضطراری" else "Emergency contact missing", if (isFa) "از تنظیمات اضافه کنید" else "Set in Settings"),
            )
        }

        val label = contacts.joinToString("، ") { it.name }
        val prompt = if (isFa) {
            "مطمئنی پیام اضطراری بفرستم و به ${contacts.first().name} زنگ بزنم؟ بگو تایید یا لغو."
        } else {
            "Send an emergency SMS to $label and call ${contacts.first().name}? Say confirm or cancel."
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
                        payload = contacts.first().phone,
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

    private fun resolveContacts(ctx: DialogContext): List<EmergencyContact> {
        if (ctx.emergencyContacts.isNotEmpty()) return ctx.emergencyContacts.filter { it.phone.isNotBlank() }
        if (ctx.emergencyContactNumber.isNotBlank()) {
            return listOf(EmergencyContact(ctx.emergencyContactName.ifBlank { ctx.emergencyContactNumber }, ctx.emergencyContactNumber))
        }
        return emptyList()
    }

    private fun triggerEmergency(
        contacts: List<EmergencyContact>,
        customMessage: String,
        includeGps: Boolean,
        callMode: CallMode,
        isFa: Boolean,
    ): SkillResult {
        val locPart = if (includeGps) getOptionalLocationUrl() else null
        val baseMsg = customMessage.trim().ifBlank {
            if (isFa) "پیام اضطراری از طریق دستیار نوا: نیاز به کمک دارم." else "Emergency alert from Nava: I need help."
        }
        val smsBody = if (locPart != null) "$baseMsg\n${if (isFa) "موقعیت" else "Location"}: $locPart" else baseMsg

        var anyDirect = false
        contacts.forEach { c ->
            val res = runCatching { SmsRepository.sendSmsWithSim(context, -1, c.phone, smsBody) }.getOrNull()
            if (res?.sentDirect == true) anyDirect = true
        }

        val primary = contacts.first()
        val clean = primary.phone.replace(Regex("[^+0-9*#]"), "")
        val canDirect = callMode == CallMode.DIRECT &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val callIntent = Intent(if (canDirect) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(clean)}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(callIntent) }

        val reply = if (isFa) {
            if (anyDirect) "پیام اضطراری برای ${contacts.size} مخاطب ارسال شد و تماس با ${primary.name} آماده است."
            else "در حال آماده‌سازی پیام و تماس اضطراری با ${primary.name}."
        } else {
            "Emergency alert initiated for ${contacts.size} contact(s)."
        }
        return SkillResult.SpokenReply(
            replyText = reply,
            card = ActionCardData("sos", primary.name, if (locPart != null) "GPS + ${contacts.size} مخاطب" else clean),
        )
    }

    private fun getOptionalLocationUrl(): String? {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return null
        return runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            var best: Location? = null
            if (fine) best = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            if (best == null) best = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            best?.let { String.format(Locale.US, "https://maps.google.com/?q=%.5f,%.5f", it.latitude, it.longitude) }
        }.getOrNull()
    }
}
