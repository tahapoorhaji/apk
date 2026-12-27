package com.nava.lifeos.core.nlu

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.nava.lifeos.core.skills.ClarificationOption
import com.nava.lifeos.core.voice.PersianSpeechFormatter

data class ContactNumber(
    val rawNumber: String,
    val normalizedNumber: String,
    val carrierLabel: String,
    val carrierLabelEn: String,
    val lastFour: String,
    val androidType: Int = 0,
)

data class ContactPerson(
    val contactId: Long,
    val displayName: String,
    val numbers: List<ContactNumber>,
    val score: Double,
)

data class RawPhoneRow(
    val contactId: Long,
    val displayName: String,
    val phoneNumber: String,
    val androidType: Int = 0,
    val customLabel: String? = null,
)

data class ContactDisambiguation(
    val displayPrompt: String,
    val spokenPrompt: String,
    val options: List<ClarificationOption>,
    val cardTitle: String,
    val cardSubtitle: String,
)

/**
 * Smart bilingual contact matcher:
 *  - Groups rows strictly by CONTACT_ID (5 Matins with 2 having 2 numbers = 5 ContactPersons, NOT 9!).
 *  - Deduplicates normalized numbers (+989... == 00989... == 989... == 09...) within the same CONTACT_ID.
 *  - Generates carrier-aware or last-4-digit spoken prompts for single-contact multi-number cases.
 */
object ContactMatcher {

    fun findPeople(context: Context, query: String, limit: Int = 6): List<ContactPerson> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }
        val rows = ArrayList<RawPhoneRow>()
        val cr = context.contentResolver
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.LABEL,
        )
        cr.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            null,
            null,
            null,
        )?.use { cursor ->
            val idxId = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val idxName = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
            val idxNum = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val idxType = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
            val idxLabel = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)
            while (cursor.moveToNext()) {
                val cid = if (idxId >= 0) cursor.getLong(idxId) else -1L
                val name = if (idxName >= 0) cursor.getString(idxName) else null
                val num = if (idxNum >= 0) cursor.getString(idxNum) else null
                val type = if (idxType >= 0) cursor.getInt(idxType) else 0
                val label = if (idxLabel >= 0) cursor.getString(idxLabel) else null
                if (cid < 0L || name.isNullOrBlank() || num.isNullOrBlank()) continue
                rows.add(RawPhoneRow(cid, name.trim(), num.trim(), type, label))
            }
        }
        return groupAndMatchPeople(rows, query, limit)
    }

    /**
     * Pure-JVM testable CONTACT_ID grouping, phone deduplication, and bilingual scoring.
     */
    fun groupAndMatchPeople(rows: List<RawPhoneRow>, query: String, limit: Int = 6): List<ContactPerson> {
        val normQuery = PersianNormalizer.normalizeBasic(query)
        if (normQuery.isEmpty()) return emptyList()

        data class Bucket(
            val contactId: Long,
            var displayName: String,
            val score: Double,
            val numbersByNorm: LinkedHashMap<String, ContactNumber> = LinkedHashMap(),
        )

        val buckets = LinkedHashMap<Long, Bucket>()
        for (row in rows) {
            val normName = PersianNormalizer.normalizeBasic(row.displayName)
            val score = AppMatcher.scoreBilingualMatch(normQuery, normName)
            if (score < 0.56) continue

            val normNum = IranCarrierDetector.normalizePhone(row.phoneNumber)
            if (normNum.isEmpty()) continue
            val dedupKey = if (normNum.length >= 10) normNum.takeLast(10) else normNum

            val bucket = buckets.getOrPut(row.contactId) {
                Bucket(row.contactId, row.displayName.trim(), score)
            }
            if (!bucket.numbersByNorm.containsKey(dedupKey)) {
                val carrierFa = IranCarrierDetector.detectCarrier(row.phoneNumber, row.androidType, row.customLabel)
                val carrierEn = IranCarrierDetector.detectCarrierEn(row.phoneNumber, row.androidType, row.customLabel)
                val last4 = if (normNum.length >= 4) normNum.takeLast(4) else normNum
                bucket.numbersByNorm[dedupKey] = ContactNumber(
                    rawNumber = row.phoneNumber.trim(),
                    normalizedNumber = normNum,
                    carrierLabel = carrierFa,
                    carrierLabelEn = carrierEn,
                    lastFour = last4,
                    androidType = row.androidType,
                )
            }
        }

        return buckets.values
            .map { ContactPerson(it.contactId, it.displayName, it.numbersByNorm.values.toList(), it.score) }
            .sortedByDescending { it.score }
            .take(limit)
    }

    /**
     * Filters matching contacts by requested carrier (e.g. "به ایرانسل متین زنگ بزن").
     * Keeps ONLY contacts that own at least one line matching carrierFilter, and narrows their numbers!
     */
    fun filterByCarrier(people: List<ContactPerson>, carrierFilter: String?): List<ContactPerson> {
        if (carrierFilter.isNullOrBlank()) return people
        return people.mapNotNull { person ->
            val matchingNums = person.numbers.filter {
                IranCarrierDetector.matchesCarrierKeyword(carrierFilter, it.carrierLabel)
            }
            if (matchingNums.isEmpty()) null else person.copy(numbers = matchingNums)
        }
    }

    /**
     * Generates natural carrier-aware or last-4-digit disambiguation prompts.
     */
    fun buildDisambiguation(
        closePeople: List<ContactPerson>,
        actionPhraseFa: String,
        actionPhraseEn: String,
        isFa: Boolean,
    ): ContactDisambiguation {
        // Case A: Single person with 2+ unique numbers
        if (closePeople.size == 1 && closePeople.first().numbers.size >= 2) {
            val person = closePeople.first()
            val nums = person.numbers
            val distinctCarriers = nums.map { it.carrierLabel }.distinct().size == nums.size
            val opts = nums.map { num ->
                val cLabel = if (isFa) num.carrierLabel else num.carrierLabelEn
                val sub = if (isFa) {
                    "$cLabel · ${PersianNormalizer.toPersianDigits(num.normalizedNumber)}"
                } else {
                    "$cLabel · ${num.normalizedNumber}"
                }
                ClarificationOption(
                    label = "${person.displayName} ($cLabel)",
                    subtitle = sub,
                    payload = num.normalizedNumber,
                    carrierHint = num.carrierLabel,
                    lastFourHint = num.lastFour,
                )
            }
            if (distinctCarriers) {
                val displayPrompt = if (isFa) {
                    val carrierList = nums.take(3).joinToString(" یا ") { IranCarrierDetector.possessiveFa(it.carrierLabel) }
                    "به کدوم خط ${person.displayName} $actionPhraseFa؟ $carrierList؟"
                } else {
                    val carrierList = nums.take(3).joinToString(" or ") { it.carrierLabelEn }
                    "Which number for ${person.displayName} should I $actionPhraseEn? $carrierList?"
                }
                return ContactDisambiguation(
                    displayPrompt = displayPrompt,
                    spokenPrompt = displayPrompt,
                    options = opts,
                    cardTitle = if (isFa) "انتخاب خط ${person.displayName}" else "Choose line for ${person.displayName}",
                    cardSubtitle = opts.joinToString(" • ") { it.subtitle },
                )
            } else {
                // Duplicate carrier (e.g. two Hamrah-e-Aval lines) -> ask by last 4 digits!
                val countFa = PersianSpeechFormatter.numberToWords(nums.size.toLong())
                val firstDupCarrier = nums.groupBy { it.carrierLabel }.entries.firstOrNull { it.value.size >= 2 }?.key
                    ?: nums.first().carrierLabel
                val displayEndings = nums.take(3).joinToString(" یا ") { PersianNormalizer.toPersianDigits(it.lastFour) }
                val spokenEndings = nums.take(3).joinToString("، یا ") { PersianSpeechFormatter.formatLastFourDigits(it.lastFour) }
                val displayPrompt = if (isFa) {
                    "${person.displayName} $countFa تا خط $firstDupCarrier داره؛ به اونی که آخرش $displayEndings هست $actionPhraseFa؟"
                } else {
                    val enList = nums.take(3).joinToString(" or ") { it.lastFour }
                    "${person.displayName} has multiple lines ending in $enList. Which one should I $actionPhraseEn?"
                }
                val spokenPrompt = if (isFa) {
                    "${person.displayName} $countFa تا خط $firstDupCarrier داره؛ به اونی که آخرش $spokenEndings هست $actionPhraseFa؟"
                } else displayPrompt
                return ContactDisambiguation(
                    displayPrompt = displayPrompt,
                    spokenPrompt = spokenPrompt,
                    options = opts,
                    cardTitle = if (isFa) "انتخاب شماره ${person.displayName}" else "Choose number for ${person.displayName}",
                    cardSubtitle = opts.joinToString(" • ") { it.subtitle },
                )
            }
        }

        // Case B: 2+ distinct ContactPersons (grouped cleanly so 5 Matins stay 5 options, NOT 9!)
        val opts = closePeople.flatMap { person ->
            if (person.numbers.size == 1) {
                val n = person.numbers.first()
                listOf(
                    ClarificationOption(
                        label = person.displayName,
                        subtitle = if (isFa) {
                            "${n.carrierLabel} · ${PersianNormalizer.toPersianDigits(n.normalizedNumber)}"
                        } else "${n.carrierLabelEn} · ${n.normalizedNumber}",
                        payload = n.normalizedNumber,
                        carrierHint = n.carrierLabel,
                        lastFourHint = n.lastFour,
                    ),
                )
            } else {
                val subChips = person.numbers.map { n ->
                    ClarificationOption(
                        label = if (isFa) "${n.carrierLabel} · ${PersianNormalizer.toPersianDigits(n.lastFour)}" else "${n.carrierLabelEn} · ${n.lastFour}",
                        subtitle = n.normalizedNumber,
                        payload = n.normalizedNumber,
                        carrierHint = n.carrierLabel,
                        lastFourHint = n.lastFour,
                    )
                }
                listOf(
                    ClarificationOption(
                        label = person.displayName,
                        subtitle = person.numbers.joinToString(" | ") { n ->
                            if (isFa) "${n.carrierLabel} ${PersianNormalizer.toPersianDigits(n.lastFour)}"
                            else "${n.carrierLabelEn} ${n.lastFour}"
                        },
                        payload = person.numbers.first().normalizedNumber,
                        carrierHint = person.numbers.first().carrierLabel,
                        lastFourHint = person.numbers.first().lastFour,
                        subOptions = subChips,
                    ),
                )
            }
        }
        val names = closePeople.take(4).joinToString(if (isFa) "، یا " else ", or ") { it.displayName }
        val countWord = if (isFa) PersianSpeechFormatter.numberToWords(closePeople.size.toLong()) else closePeople.size.toString()
        val displayPrompt = if (isFa) {
            "$countWord مخاطب پیدا شد: $names. کدومشون؟"
        } else {
            "$countWord contacts matched: $names. Which one?"
        }
        return ContactDisambiguation(
            displayPrompt = displayPrompt,
            spokenPrompt = displayPrompt,
            options = opts,
            cardTitle = if (isFa) "انتخاب مخاطب" else "Choose contact",
            cardSubtitle = closePeople.joinToString(" • ") { it.displayName },
        )
    }

    /**
     * Resolves a follow-up voice reply by ordinal ("اولی"), carrier ("ایرانسل"),
     * last 4 digits ("2822"), or contact name!
     */
    fun matchFollowUpChoice(
        options: List<ClarificationOption>,
        index: Int?,
        rawReply: String,
    ): ClarificationOption? {
        if (index != null) {
            options.getOrNull(index)?.let { return it }
        }
        val norm = PersianNormalizer.normalizeBasic(rawReply)
        val digits = norm.filter { it in '0'..'9' }
        val allSelectable = options.flatMap { opt -> if (opt.subOptions.isNotEmpty()) opt.subOptions + opt else listOf(opt) }

        if (digits.length >= 4) {
            allSelectable.firstOrNull {
                it.lastFourHint == digits.takeLast(4) || it.payload.endsWith(digits.takeLast(4))
            }?.let { return it }
        }
        allSelectable.firstOrNull { opt ->
            opt.carrierHint.isNotEmpty() && IranCarrierDetector.matchesCarrierKeyword(norm, opt.carrierHint)
        }?.let { return it }

        return options.firstOrNull {
            PersianNormalizer.normalizeBasic(it.label).contains(norm) ||
                AppMatcher.scoreBilingualMatch(norm, PersianNormalizer.normalizeBasic(it.label)) >= 0.72
        }
    }
}
