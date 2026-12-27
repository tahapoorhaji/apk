package com.nava.lifeos.core.nlu

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

data class LearnedExample(
    val normalized: String,
    val intent: String,
    val timestampMs: Long,
    val hourOfDay: Int,
)

/**
 * Lightweight on-device personal learning store (port of legacy personalLearning.ts):
 *  - Up to 250 confirmed user utterances.
 *  - Custom alias -> canonical lexicon.
 *  - Hourly habit prior boost (capped at +0.08f).
 */
@Singleton
class PersonalLexiconStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val prefs by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    @Synchronized
    fun recordConfirmedUtterance(rawText: String, intentId: String) {
        val norm = PersianNormalizer.repairAndSplitClitics(rawText)
        if (norm.length < 2 || intentId.isBlank()) return
        val examples = getExamples().toMutableList()
        examples.removeAll { it.normalized == norm }
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        examples.add(0, LearnedExample(norm, intentId, System.currentTimeMillis(), hour))
        val trimmed = examples.take(MAX_EXAMPLES)
        val arr = JSONArray()
        for (ex in trimmed) {
            arr.put(
                JSONObject()
                    .put("n", ex.normalized)
                    .put("i", ex.intent)
                    .put("t", ex.timestampMs)
                    .put("h", ex.hourOfDay),
            )
        }
        prefs.edit().putString(KEY_EXAMPLES, arr.toString()).apply()
    }

    @Synchronized
    fun getExamples(): List<LearnedExample> {
        val raw = prefs.getString(KEY_EXAMPLES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = ArrayList<LearnedExample>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val n = o.optString("n")
                val id = o.optString("i")
                if (n.isNotBlank() && id.isNotBlank()) {
                    out.add(LearnedExample(n, id, o.optLong("t"), o.optInt("h", -1)))
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun saveAlias(alias: String, canonical: String) {
        val k = PersianNormalizer.normalizeBasic(alias)
        val v = canonical.trim()
        if (k.isBlank() || v.isBlank()) return
        val obj = loadAliasJson()
        obj.put(k, v)
        prefs.edit().putString(KEY_ALIASES, obj.toString()).apply()
    }

    @Synchronized
    fun getAliases(): Map<String, String> {
        val obj = loadAliasJson()
        val out = LinkedHashMap<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optString(k)
            if (v.isNotBlank()) out[k] = v
        }
        return out
    }

    fun applyAliases(rawText: String): String {
        val aliases = getAliases()
        if (aliases.isEmpty()) return rawText
        var s = rawText
        for ((alias, canonical) in aliases) {
            val rx = Regex("(?<![\\p{L}\\p{N}])${Regex.escape(alias)}(?![\\p{L}\\p{N}])")
            s = rx.replace(s, canonical)
        }
        return s
    }

    fun getHabitPriorBoost(intentId: String, currentHour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): Float {
        val examples = getExamples()
        if (examples.isEmpty()) return 0f
        var matches = 0
        var hourMatches = 0
        for (ex in examples) {
            if (ex.intent == intentId) {
                matches++
                if (ex.hourOfDay >= 0 && kotlin.math.abs(ex.hourOfDay - currentHour) <= 2) {
                    hourMatches++
                }
            }
        }
        val base = (matches.toFloat() / examples.size.coerceAtLeast(10)) * 0.04f
        val timeBonus = (hourMatches.coerceAtMost(4) * 0.01f)
        return (base + timeBonus).coerceAtMost(0.08f)
    }

    private fun loadAliasJson(): JSONObject {
        val raw = prefs.getString(KEY_ALIASES, null) ?: return JSONObject()
        return runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
    }

    companion object {
        private const val PREFS_NAME = "nava_personal_lexicon"
        private const val KEY_EXAMPLES = "learned_examples"
        private const val KEY_ALIASES = "custom_aliases"
        private const val MAX_EXAMPLES = 250
    }
}
