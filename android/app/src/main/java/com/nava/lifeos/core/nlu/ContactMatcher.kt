package com.nava.lifeos.core.nlu

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class ContactMatch(
    val displayName: String,
    val phoneNumber: String,
    val score: Double,
)

/**
 * Bilingual fuzzy contact matcher returning ranked distinct candidates
 * so CallSkill / SmsSkill / MessengerSkill trigger disambiguation ("کدوم علی؟").
 */
object ContactMatcher {

    fun findCandidates(context: Context, query: String, limit: Int = 5): List<ContactMatch> {
        val normQuery = PersianNormalizer.normalizeBasic(query)
        if (normQuery.isEmpty()) return emptyList()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }

        val hits = LinkedHashMap<String, ContactMatch>()
        val cr = context.contentResolver
        cr.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            val idxName = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val idxNum = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                val name = if (idxName >= 0) cursor.getString(idxName) else null
                val number = if (idxNum >= 0) cursor.getString(idxNum) else null
                if (name.isNullOrBlank() || number.isNullOrBlank()) continue
                val normName = PersianNormalizer.normalizeBasic(name)
                val score = AppMatcher.scoreBilingualMatch(normQuery, normName)
                if (score >= 0.56) {
                    val key = "${normName}|${PersianNormalizer.stripDigits(number).takeLast(9)}"
                    val existing = hits[key]
                    if (existing == null || score > existing.score) {
                        hits[key] = ContactMatch(name.trim(), number.trim(), score)
                    }
                }
            }
        }

        return hits.values
            .sortedByDescending { it.score }
            .take(limit)
    }
}
