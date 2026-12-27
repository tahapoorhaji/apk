package com.nava.lifeos.skills

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.PersianNormalizer
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.core.sms.IranServiceAndBankParser
import com.nava.lifeos.core.voice.PersianSpeechFormatter
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Headless, permission-gated Bank & OTP SMS Skill powered by IranServiceAndBankParser:
 *  - Extracts friendly Iranian service name (Snapp, Mellat, Digikala, ...) instead of raw 30001415!
 *  - Speaks OTP codes in clean 2-digit chunks ("چهل و پنج، هشتاد و دو، ده").
 *  - Speaks natural transaction summary for latest bank SMS ("برداشت دویست هزار تومان از بانک ملت، مانده ...").
 */
class BankOtpSkill @Inject constructor(
    @ApplicationContext private val context: Context,
) : NavaSkill {
    override val id = "bank_otp"
    override val category = SkillCategory.FINANCE_OTP
    override val priority = 93

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.ReadLatestOtp || parsed.intent is UtteranceIntent.ReadLatestBankSms

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult =
        withContext(Dispatchers.IO) {
            val isFa = context.isPersian
            if (ContextCompat.checkSelfPermission(this@BankOtpSkill.context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
                return@withContext SkillResult.SpokenReply(
                    replyText = if (isFa) "برای خوندن کد تایید و پیامک بانکی نیاز به مجوز پیامک دارم." else "Grant SMS permission to read OTP or bank messages.",
                    card = ActionCardData("permission", if (isFa) "مجوز پیامک لازم است" else "SMS permission needed", ""),
                )
            }
            when (val i = parsed.intent) {
                is UtteranceIntent.ReadLatestOtp -> readOtp(i.copyToClipboard, isFa)
                UtteranceIntent.ReadLatestBankSms -> readBank(isFa)
                else -> SkillResult.NotHandled()
            }
        }

    private fun readOtp(copy: Boolean, isFa: Boolean): SkillResult {
        val recent = readRecentInboxBodies(30)
        for ((sender, body, _) in recent) {
            val code = IranServiceAndBankParser.extractOtpCode(body)
            if (code != null) {
                if (copy) {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("OTP", code))
                }
                val serviceName = IranServiceAndBankParser.detectServiceName(sender, body)
                val displayFrom = serviceName ?: sender
                val spokenFrom = serviceName ?: if (IranServiceAndBankParser.isNumericShortcode(sender)) {
                    PersianSpeechFormatter.formatShortcode(sender)
                } else sender
                val displayCode = if (isFa) PersianNormalizer.toPersianDigits(code) else code
                val spokenCode = if (isFa) PersianSpeechFormatter.formatOtpCode(code) else code.chunked(2).joinToString(", ")

                val reply = if (isFa) {
                    "کد تایید $displayFrom${if (copy) " کپی شد" else ""}: $displayCode"
                } else {
                    "Latest OTP from $displayFrom${if (copy) " (copied)" else ""}: $code"
                }
                val spoken = if (isFa) {
                    "کد تایید $spokenFrom${if (copy) " کپی شد" else ""}: $spokenCode"
                } else reply
                return SkillResult.SpokenReply(
                    replyText = reply,
                    spokenText = spoken,
                    card = ActionCardData("otp", displayCode, displayFrom),
                )
            }
        }
        return SkillResult.SpokenReply(
            replyText = if (isFa) "توی پیامک‌های اخیر کد تاییدی پیدا نکردم." else "No recent OTP code found.",
        )
    }

    private fun readBank(isFa: Boolean): SkillResult {
        val recent = readRecentInboxBodies(40)
        for ((sender, body, ts) in recent) {
            val parsed = IranServiceAndBankParser.parseBankSms(sender, body, ts) ?: continue
            val summary = parsed.toNaturalSummaryFa()
            val spoken = PersianSpeechFormatter.formatForSpeech(summary)
            return SkillResult.SpokenReply(
                replyText = if (isFa) summary else "Latest bank SMS from ${parsed.bankLabel}: ${parsed.amountToman} Toman",
                spokenText = if (isFa) spoken else null,
                card = ActionCardData("bank", parsed.bankLabel, summary),
            )
        }
        return SkillResult.SpokenReply(
            replyText = if (isFa) "پیامک بانکی جدیدی پیدا نکردم." else "No recent bank SMS found.",
        )
    }

    private fun readRecentInboxBodies(limit: Int): List<Triple<String, String, Long>> {
        val out = ArrayList<Triple<String, String, Long>>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return out
        }
        try {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                "${Telephony.Sms.TYPE} = ?",
                arrayOf(Telephony.Sms.MESSAGE_TYPE_INBOX.toString()),
                "${Telephony.Sms.DATE} DESC",
            )?.use { c ->
                val idxAddr = c.getColumnIndex(Telephony.Sms.ADDRESS)
                val idxBody = c.getColumnIndex(Telephony.Sms.BODY)
                val idxDate = c.getColumnIndex(Telephony.Sms.DATE)
                while (c.moveToNext() && out.size < limit) {
                    val addr = if (idxAddr >= 0) c.getString(idxAddr).orEmpty() else ""
                    val body = if (idxBody >= 0) c.getString(idxBody).orEmpty() else ""
                    val ts = if (idxDate >= 0) c.getLong(idxDate) else System.currentTimeMillis()
                    if (body.isNotBlank()) out.add(Triple(addr, body, ts))
                }
            }
        } catch (_: Throwable) {}
        return out
    }

    companion object {
        fun extractOtpCode(body: String): String? = IranServiceAndBankParser.extractOtpCode(body)

        fun isIranianBankSms(sender: String, body: String): Boolean =
            IranServiceAndBankParser.parseBankSms(sender, body) != null
    }
}
