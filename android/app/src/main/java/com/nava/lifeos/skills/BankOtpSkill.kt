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
import com.nava.lifeos.core.voice.PersianSpeechFormatter
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Headless, strictly user-permission-gated Bank & OTP SMS Skill.
 * Copies OTP codes directly to ClipboardManager and reads digits naturally via PersianSpeechFormatter.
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
        for ((sender, body) in recent) {
            val code = extractOtpCode(body)
            if (code != null) {
                if (copy) {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("OTP", code))
                }
                val displayCode = if (isFa) PersianNormalizer.toPersianDigits(code) else code
                val spokenCode = if (isFa) PersianSpeechFormatter.formatOtpCode(code) else code.toCharArray().joinToString(", ")
                val reply = if (isFa) {
                    "آخرین کد تایید از $sender: $displayCode${if (copy) " (کپی شد)" else ""}."
                } else {
                    "Latest OTP from $sender: $code${if (copy) " (copied)" else ""}."
                }
                val spoken = if (isFa) {
                    "آخرین کد تایید از $sender اینه: $spokenCode.${if (copy) " توی کلیپ‌بورد هم کپی کردم." else ""}"
                } else reply
                return SkillResult.SpokenReply(
                    replyText = reply,
                    spokenText = spoken,
                    card = ActionCardData("otp", displayCode, sender),
                )
            }
        }
        return SkillResult.SpokenReply(
            replyText = if (isFa) "توی پیامک‌های اخیر کد تاییدی پیدا نکردم." else "No recent OTP code found.",
        )
    }

    private fun readBank(isFa: Boolean): SkillResult {
        val recent = readRecentInboxBodies(40)
        val hit = recent.firstOrNull { (sender, body) -> isIranianBankSms(sender, body) }
            ?: return SkillResult.SpokenReply(
                replyText = if (isFa) "پیامک بانکی جدیدی پیدا نکردم." else "No recent bank SMS found.",
            )
        val snippet = hit.second.replace(Regex("\\s+"), " ").take(180)
        return SkillResult.SpokenReply(
            replyText = if (isFa) "آخرین پیامک بانکی از ${hit.first}: $snippet" else "Latest bank SMS from ${hit.first}: $snippet",
            card = ActionCardData("bank", hit.first, snippet),
        )
    }

    private fun readRecentInboxBodies(limit: Int): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return out
        }
        try {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY),
                "${Telephony.Sms.TYPE} = ?",
                arrayOf(Telephony.Sms.MESSAGE_TYPE_INBOX.toString()),
                "${Telephony.Sms.DATE} DESC",
            )?.use { c ->
                val idxAddr = c.getColumnIndex(Telephony.Sms.ADDRESS)
                val idxBody = c.getColumnIndex(Telephony.Sms.BODY)
                while (c.moveToNext() && out.size < limit) {
                    val addr = if (idxAddr >= 0) c.getString(idxAddr).orEmpty() else ""
                    val body = if (idxBody >= 0) c.getString(idxBody).orEmpty() else ""
                    if (body.isNotBlank()) out.add(addr to body)
                }
            }
        } catch (_: Throwable) {}
        return out
    }

    companion object {
        private val OTP_KEYWORD_RX = Regex("(?<![\\p{L}\\p{N}])(?:کد|رمز|پویا|تایید|ورود|otp|code|pin|passcode|verification)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
        private val OTP_DIGITS_RX = Regex("(?<!\\d)(\\d{4,8})(?!\\d)")
        private val BANK_KEYWORDS_RX = Regex(
            "بانک|واریز|برداشت|موجودی|کارت|حساب|خرید|ملت|ملی|سامان|صادرات|تجارت|سپه|پاسارگاد|بلوبانک|بلو|آینده|پارسیان|کشاورزی|مسکن|رسالت|مهر ایران|ریال|تومان",
        )

        /**
         * Pure-JVM testable OTP extractor supporting Persian & Latin digits.
         */
        fun extractOtpCode(body: String): String? {
            val norm = PersianNormalizer.normalizeBasic(body)
            if (!OTP_KEYWORD_RX.containsMatchIn(norm)) return null
            // Prefer 4..8 digit codes near an OTP keyword (ignore long card/IBAN numbers or 140x years)
            return OTP_DIGITS_RX.findAll(norm)
                .map { it.groupValues[1] }
                .firstOrNull { !(it.length == 4 && it.startsWith("140")) }
        }

        fun isIranianBankSms(sender: String, body: String): Boolean {
            val normSender = PersianNormalizer.normalizeBasic(sender)
            val normBody = PersianNormalizer.normalizeBasic(body)
            if (normBody.contains("رمز پویا") || normBody.contains("کد تایید")) return false
            return BANK_KEYWORDS_RX.containsMatchIn(normSender) ||
                (BANK_KEYWORDS_RX.containsMatchIn(normBody) && Regex("(?:واریز|برداشت|مانده|موجودی|خرید)").containsMatchIn(normBody))
        }
    }
}
