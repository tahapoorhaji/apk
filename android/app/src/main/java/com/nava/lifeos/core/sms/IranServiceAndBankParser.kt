package com.nava.lifeos.core.sms

import com.nava.lifeos.core.nlu.PersianNormalizer
import java.security.MessageDigest
import java.text.DecimalFormat

/**
 * Full Kotlin port of legacy iranBankSmsParser.ts + 30+ Iranian OTP service name extractor.
 * Pure-JVM testable with zero Android dependencies.
 */
object IranServiceAndBankParser {

    enum class BankCode {
        BLUBANK, SAMAN, MELLAT, MELLI, PASARGAD, AYANDEH, TEJARAT, SADERAT, SEPAH, KESHAVARZI, RESALAT
    }

    enum class TransactionDirection { DEBIT, CREDIT }
    enum class TransactionKind { PURCHASE, P2P, PAYA, SATNA, ATM, SALARY, OTHER }

    data class ParsedBankSms(
        val bankCode: BankCode,
        val bankLabel: String,
        val direction: TransactionDirection,
        val kind: TransactionKind,
        val categoryFa: String,
        val amountRial: Long,
        val balanceRial: Long?,
        val cardLast4: String,
        val occurredAtMs: Long,
        val needsReview: Boolean,
        val dedupHash: String,
        val rawText: String,
    ) {
        val amountToman: Long get() = amountRial / 10L
        val balanceToman: Long? get() = balanceRial?.div(10L)

        fun toNaturalSummaryFa(): String {
            val fmt = DecimalFormat("#,###")
            val verb = if (direction == TransactionDirection.CREDIT) "واریز" else "برداشت"
            val amtStr = PersianNormalizer.toPersianDigits(fmt.format(amountToman))
            val balPart = balanceToman?.let {
                "؛ مانده حساب ${PersianNormalizer.toPersianDigits(fmt.format(it))} تومان"
            }.orEmpty()
            return "$verb $amtStr تومان از $bankLabel$balPart."
        }
    }

    // BluBank MUST be checked BEFORE Saman for 62198618 / 62198619 prefixes!
    private val BANK_MATCHERS: List<Triple<BankCode, String, Regex>> = listOf(
        Triple(BankCode.BLUBANK, "بلوبانک", Regex("(بلوبانک|بلو\\s*بانک|blubank|6219[\\s-]*861[89])", RegexOption.IGNORE_CASE)),
        Triple(BankCode.SAMAN, "بانک سامان", Regex("(بانک\\s*سامان|سامان|6219[\\s-]*8610)", RegexOption.IGNORE_CASE)),
        Triple(BankCode.MELLAT, "بانک ملت", Regex("(بانک\\s*ملت|ملت|mellat|6104[\\s-]*33)", RegexOption.IGNORE_CASE)),
        Triple(BankCode.MELLI, "بانک ملی", Regex("(بانک\\s*ملی|ملی\\s*ایران|melli|6037[\\s-]*99)", RegexOption.IGNORE_CASE)),
        Triple(BankCode.PASARGAD, "بانک پاسارگاد", Regex("(پاسارگاد|pasargad|5022[\\s-]*29)", RegexOption.IGNORE_CASE)),
        Triple(BankCode.AYANDEH, "بانک آینده", Regex("(بانک\\s*آینده|بانک\\s*اینده|آینده|اینده|ayandeh|6362[\\s-]*14)", RegexOption.IGNORE_CASE)),
        Triple(BankCode.TEJARAT, "بانک تجارت", Regex("(بانک\\s*تجارت|تجارت|tejarat|5859[\\s-]*83|6273[\\s-]*53)", RegexOption.IGNORE_CASE)),
        Triple(BankCode.SADERAT, "بانک صادرات", Regex("(بانک\\s*صادرات|صادرات|saderat|6037[\\s-]*69)", RegexOption.IGNORE_CASE)),
        Triple(BankCode.SEPAH, "بانک سپه", Regex("(بانک\\s*سپه|سپه|sepah|5892[\\s-]*10)", RegexOption.IGNORE_CASE)),
        Triple(BankCode.KESHAVARZI, "بانک کشاورزی", Regex("(کشاورزی|keshavarzi|6037[\\s-]*70)", RegexOption.IGNORE_CASE)),
        Triple(BankCode.RESALAT, "بانک رسالت", Regex("(رسالت|resalat|5041[\\s-]*72)", RegexOption.IGNORE_CASE)),
    )

    // 30+ major Iranian & global OTP services recognized from SMS body/header
    private val SERVICE_NAME_MATCHERS: List<Pair<String, Regex>> = listOf(
        "اسنپ‌پی" to Regex("اسنپ\\s*پی|snapppay", RegexOption.IGNORE_CASE),
        "اسنپ‌فود" to Regex("اسنپ\\s*فود|snappfood", RegexOption.IGNORE_CASE),
        "اسنپ" to Regex("(?<![\\p{L}\\p{N}])اسنپ(?![\\p{L}\\p{N}])|snapp", RegexOption.IGNORE_CASE),
        "تپسی" to Regex("تپسی|tap30|tapsi", RegexOption.IGNORE_CASE),
        "دیجی‌پی" to Regex("دیجی\\s*پی|digipay", RegexOption.IGNORE_CASE),
        "دیجی‌کالا" to Regex("دیجی\\s*کالا|digikala", RegexOption.IGNORE_CASE),
        "دیوار" to Regex("(?<![\\p{L}\\p{N}])دیوار(?![\\p{L}\\p{N}])|divar", RegexOption.IGNORE_CASE),
        "ترب" to Regex("(?<![\\p{L}\\p{N}])ترب(?![\\p{L}\\p{N}])|torob", RegexOption.IGNORE_CASE),
        "تلگرام" to Regex("تلگرام|telegram", RegexOption.IGNORE_CASE),
        "واتساپ" to Regex("واتساپ|whatsapp", RegexOption.IGNORE_CASE),
        "ایتا" to Regex("(?<![\\p{L}\\p{N}])ایتا(?![\\p{L}\\p{N}])|eitaa", RegexOption.IGNORE_CASE),
        "بله" to Regex("پیام\\s*رسان\\s*بله|اپلیکیشن\\s*بله|bale", RegexOption.IGNORE_CASE),
        "روبیکا" to Regex("روبیکا|rubika", RegexOption.IGNORE_CASE),
        "سروش" to Regex("سروش\\s*پلاس|(?<![\\p{L}\\p{N}])سروش(?![\\p{L}\\p{N}])|soroush", RegexOption.IGNORE_CASE),
        "شاد" to Regex("شبکه\\s*شاد|اپلیکیشن\\s*شاد|shad\\.ir", RegexOption.IGNORE_CASE),
        "دولت من" to Regex("دولت\\s*من|my\\.gov\\.ir|sso\\.my\\.gov", RegexOption.IGNORE_CASE),
        "سجام" to Regex("سجام|sejam", RegexOption.IGNORE_CASE),
        "همراه من" to Regex("همراه\\s*من|my\\.mci", RegexOption.IGNORE_CASE),
        "ایرانسل من" to Regex("ایرانسل\\s*من|irancell", RegexOption.IGNORE_CASE),
        "رایتل" to Regex("رایتل|rightel", RegexOption.IGNORE_CASE),
        "شاتل" to Regex("شاتل|shatel", RegexOption.IGNORE_CASE),
        "آپ" to Regex("اپلیکیشن\\s*اپ|اسان\\s*پرداخت|آسان\\s*پرداخت|asanpardakht", RegexOption.IGNORE_CASE),
        "۷۲۴" to Regex("(?<!\\d)724(?!\\d)|هفتصد و بیست و چهار"),
        "زرین‌پال" to Regex("زرین\\s*پال|zarinpal", RegexOption.IGNORE_CASE),
        "بلوبانک" to Regex("بلوبانک|بلو\\s*بانک|blubank", RegexOption.IGNORE_CASE),
        "بانک ملت" to Regex("بانک\\s*ملت|بهپرداخت|mellat", RegexOption.IGNORE_CASE),
        "بانک سامان" to Regex("بانک\\s*سامان|سایان|saman", RegexOption.IGNORE_CASE),
        "بانک ملی" to Regex("بانک\\s*ملی|بام|melli", RegexOption.IGNORE_CASE),
        "بانک پاسارگاد" to Regex("پاسارگاد|ویپاد|pasargad|wepod", RegexOption.IGNORE_CASE),
        "بانک آینده" to Regex("بانک\\s*آینده|بانک\\s*اینده|آبانک|ayandeh", RegexOption.IGNORE_CASE),
        "بانک تجارت" to Regex("بانک\\s*تجارت|تجارت|tejarat", RegexOption.IGNORE_CASE),
        "بانک صادرات" to Regex("بانک\\s*صادرات|صادرات|saderat", RegexOption.IGNORE_CASE),
        "بانک سپه" to Regex("بانک\\s*سپه|سپه|sepah", RegexOption.IGNORE_CASE),
        "بانک کشاورزی" to Regex("کشاورزی|keshavarzi", RegexOption.IGNORE_CASE),
        "بانک رسالت" to Regex("رسالت|resalat", RegexOption.IGNORE_CASE),
        "گوگل" to Regex("google|g-\\d{6}", RegexOption.IGNORE_CASE),
        "اینستاگرام" to Regex("instagram", RegexOption.IGNORE_CASE),
    )

    private val OTP_KEYWORD_RX = Regex(
        "(?<![\\p{L}\\p{N}])(?:کد|رمز|پویا|تایید|تأیید|ورود|یکبار\\s*مصرف|otp|code|pin|passcode|verification)(?![\\p{L}\\p{N}])",
        RegexOption.IGNORE_CASE,
    )
    private val OTP_DIGITS_RX = Regex("(?<!\\d)(\\d{4,8})(?!\\d)")
    private val SAFETY_REJECT_RX = Regex("(رمز\\s*پویا|رمز\\s*دوم|کد\\s*تایید|کد\\s*تأیید|cvv2|otp|pass\\s*code|یکبار\\s*مصرف)", RegexOption.IGNORE_CASE)

    /**
     * Recognizes a friendly Iranian service/bank name from SMS sender or body; returns null if unknown.
     */
    fun detectServiceName(sender: String, body: String): String? {
        val normCombined = PersianNormalizer.normalizeBasic("$sender $body")
        return SERVICE_NAME_MATCHERS.firstOrNull { it.second.containsMatchIn(normCombined) }?.first
    }

    /**
     * Returns true if sender looks like an Iranian numeric SMS shortcode (e.g., 30001415, 9830001415, +9850004000).
     */
    fun isNumericShortcode(sender: String): Boolean {
        val digits = PersianNormalizer.normalizeBasic(sender).filter { it in '0'..'9' }
        return digits.length in 4..14 && Regex("^(?:98)?(?:1000|2000|3000|5000|9000)\\d*$").matches(digits)
    }

    fun extractOtpCode(body: String): String? {
        val norm = PersianNormalizer.normalizeBasic(body)
        if (!OTP_KEYWORD_RX.containsMatchIn(norm)) return null
        return OTP_DIGITS_RX.findAll(norm)
            .map { it.groupValues[1] }
            .firstOrNull { !(it.length == 4 && it.startsWith("140")) }
    }

    fun parseBankSms(sender: String, rawBody: String, timestampMs: Long = System.currentTimeMillis()): ParsedBankSms? {
        val text = normalizeDigitsOnly(rawBody).trim()
        if (text.isEmpty()) return null
        // Mandatory safety filter: NEVER parse OTP/dynamic password/CVV2 SMS as transactions!
        if (SAFETY_REJECT_RX.containsMatchIn(text)) return null

        val combined = "$sender $text"
        val bankMatch = BANK_MATCHERS.firstOrNull { it.third.containsMatchIn(combined) }
        if (bankMatch == null && !Regex("(واریز|برداشت|مانده|موجودی|تراکنش)").containsMatchIn(text)) {
            return null
        }

        val bankCode = bankMatch?.first ?: BankCode.MELLI
        val bankLabel = bankMatch?.second ?: "حساب بانکی"

        val explicitToman = Regex("([\\d,٬،]+)\\s*(?:تومان|تومن)").find(text)
        val explicitRial = Regex("([\\d,٬،]+)\\s*(?:ریال|ريال)").find(text)
        val genericAmount = Regex("(?:مبلغ|واریز|برداشت|انتقال|خرید)\\s*[:\\-]?\\s*([\\d,٬،]{3,})").find(text)
        val balanceMatch = Regex("(?:مانده|موجودی|موجودی کل)\\s*[:\\-]?\\s*([\\d,٬،]{3,})\\s*(تومان|تومن|ریال|ريال)?").find(text)

        var amountRial = 0L
        var needsReview = false
        when {
            explicitRial != null -> amountRial = parseAmountLong(explicitRial.groupValues[1])
            explicitToman != null -> amountRial = parseAmountLong(explicitToman.groupValues[1]) * 10L
            genericAmount != null -> {
                amountRial = parseAmountLong(genericAmount.groupValues[1])
                needsReview = true
            }
            else -> {
                val loose = Regex("(?<!\\d)([\\d,٬،]{5,})(?!\\d)").find(text) ?: return null
                amountRial = parseAmountLong(loose.groupValues[1])
                needsReview = true
            }
        }
        if (amountRial <= 0L) return null

        val balanceRial: Long? = balanceMatch?.let { m ->
            val rawBal = parseAmountLong(m.groupValues[1])
            val unit = m.groupValues[2]
            when {
                unit.contains("توم") -> rawBal * 10L
                unit.contains("ری") || unit.contains("ري") -> rawBal
                explicitToman != null && explicitRial == null -> rawBal * 10L
                else -> rawBal
            }
        }

        val beforeBalance = text.substringBefore("مانده")
        val isCredit = Regex("(واریز|افزایش|دریافت|حقوق|برگشت وجه|\\+)").containsMatchIn(text) &&
            !Regex("(برداشت|کسر|خرید|-)").containsMatchIn(beforeBalance)
        val direction = if (isCredit) TransactionDirection.CREDIT else TransactionDirection.DEBIT

        val kind = when {
            Regex("خرید|فروشگاه|پوز|pos", RegexOption.IGNORE_CASE).containsMatchIn(text) -> TransactionKind.PURCHASE
            Regex("کارت به کارت|انتقال").containsMatchIn(text) -> TransactionKind.P2P
            text.contains("پایا") -> TransactionKind.PAYA
            text.contains("ساتنا") -> TransactionKind.SATNA
            Regex("خودپرداز|atm", RegexOption.IGNORE_CASE).containsMatchIn(text) -> TransactionKind.ATM
            text.contains("حقوق") -> TransactionKind.SALARY
            else -> TransactionKind.OTHER
        }

        val category = when {
            direction == TransactionDirection.CREDIT -> "درآمد"
            Regex("کافه|قهوه|بستنی").containsMatchIn(text) -> "کافه"
            Regex("سوپر|هایپر|نانوایی|افق کوروش|رفاه|شهروند").containsMatchIn(text) -> "خرید روزمره"
            Regex("رستوران|غذا|اسنپ\\s*فود|فست\\s*فود|پیتزا").containsMatchIn(text) -> "خوراک"
            Regex("اسنپ|تپسی|بنزین|مترو|بلیت|تاکسی").containsMatchIn(text) -> "حمل‌ونقل"
            Regex("قسط|وام|اسنپ\\s*پی|دیجی\\s*پی|تارا").containsMatchIn(text) -> "قسط"
            Regex("اجاره|رهن|شارژ ساختمان|مسکن").containsMatchIn(text) -> "مسکن"
            Regex("دارو|داروخانه|دکتر|درمان|کلینیک|بیمارستان").containsMatchIn(text) -> "سلامت"
            Regex("قبض|شارژ|اینترنت|برق|گاز|آب|مخابرات").containsMatchIn(text) -> "قبوض"
            kind == TransactionKind.PURCHASE -> "خرید"
            else -> "سایر"
        }

        val cardLast4 = Regex("(?:کارت|شماره کارت|حساب)?\\s*(?:\\*{2,4}|x{2,4})?(\\d{4})(?!\\d)")
            .find(text)?.groupValues?.get(1) ?: "0000"

        val dedupHash = computeSha256Dedup(bankCode.name, amountRial, direction.name, cardLast4, timestampMs)

        return ParsedBankSms(
            bankCode = bankCode,
            bankLabel = bankLabel,
            direction = direction,
            kind = kind,
            categoryFa = category,
            amountRial = amountRial,
            balanceRial = balanceRial,
            cardLast4 = cardLast4,
            occurredAtMs = timestampMs,
            needsReview = needsReview,
            dedupHash = dedupHash,
            rawText = rawBody,
        )
    }

    private fun parseAmountLong(raw: String): Long =
        raw.replace(Regex("[,٬،\\s]"), "").toLongOrNull()?.coerceAtLeast(0L) ?: 0L

    private fun computeSha256Dedup(
        bank: String,
        amountRial: Long,
        direction: String,
        cardLast4: String,
        occurredAtMs: Long,
    ): String {
        val bucketMin = occurredAtMs / 60_000L
        val canonical = "$bank|$amountRial|$direction|$cardLast4|$bucketMin"
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            md.digest(canonical.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
                .take(24)
        }.getOrElse { canonical.hashCode().toUInt().toString(16) }
    }

    private fun normalizeDigitsOnly(raw: String): String = buildString(raw.length) {
        for (c in raw) {
            append(
                when (c) {
                    in '۰'..'۹' -> '0' + (c - '۰')
                    in '٠'..'٩' -> '0' + (c - '٠')
                    else -> c
                },
            )
        }
    }
}
