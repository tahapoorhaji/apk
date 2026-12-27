package com.nava.lifeos.core.nlu

import android.content.Context
import android.content.Intent
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Salvaged bilingual Persian/English app alias registry + phonetic transliteration
 * + Dice/Levenshtein fuzzy matcher for verb-less and spoken app launching.
 */
object AppMatcher {

    data class AppCandidate(
        val packageName: String,
        val label: String,
        val score: Double,
    )

    private data class CachedAppEntry(
        val packageName: String,
        val label: String,
        val normLabel: String,
        val lowerPkg: String,
    )

    @Volatile private var cachedApps: List<CachedAppEntry> = emptyList()
    @Volatile private var cacheAtMs: Long = 0L
    private const val CACHE_TTL_MS = 60_000L

    fun invalidateCache() {
        cachedApps = emptyList()
        cacheAtMs = 0L
    }

    private fun getInstalledLaunchableApps(context: Context): List<CachedAppEntry> {
        val now = System.currentTimeMillis()
        val snap = cachedApps
        if (snap.isNotEmpty() && now - cacheAtMs < CACHE_TTL_MS) return snap
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, 0)
        val built = ArrayList<CachedAppEntry>(apps.size)
        val seen = HashSet<String>()
        for (info in apps) {
            val ai = info.activityInfo ?: continue
            if (!seen.add(ai.packageName)) continue
            val rawLabel = info.loadLabel(pm).toString()
            built.add(
                CachedAppEntry(
                    packageName = ai.packageName,
                    label = rawLabel,
                    normLabel = PersianNormalizer.normalizeBasic(rawLabel),
                    lowerPkg = ai.packageName.lowercase(Locale.ROOT),
                ),
            )
        }
        cachedApps = built
        cacheAtMs = now
        return built
    }

    val APP_ALIASES: Map<String, List<String>> = linkedMapOf(
        "تلگرام" to listOf("telegram", "org.telegram.messenger"),
        "واتساپ" to listOf("whatsapp", "com.whatsapp"),
        "اینستاگرام" to listOf("instagram", "com.instagram.android"),
        "اینستا" to listOf("instagram", "com.instagram.android"),
        "یوتیوب" to listOf("youtube", "com.google.android.youtube"),
        "اسپاتیفای" to listOf("spotify", "com.spotify.music"),
        "دولینگو" to listOf("duolingo", "com.duolingo"),
        "کروم" to listOf("chrome", "com.android.chrome"),
        "دوربین" to listOf("camera", "دوربین"),
        "گالری" to listOf("gallery", "photos", "گالری", "تصاویر"),
        "تقویم" to listOf("calendar", "تقویم"),
        "ساعت" to listOf("clock", "alarm", "ساعت"),
        "تنظیمات" to listOf("settings", "تنظیمات"),
        "تلفن" to listOf("phone", "dialer", "تلفن", "شماره گیر"),
        "پیامک" to listOf("messages", "messaging", "sms", "پیام"),
        "جیمیل" to listOf("gmail", "com.google.android.gm"),
        "نشان" to listOf("neshan", "org.rajman.neshan.traffic.navigator"),
        "بلد" to listOf("balad", "ir.balad"),
        "ویز" to listOf("waze", "com.waze"),
        "گوگل مپس" to listOf("maps", "com.google.android.apps.maps"),
        "نقشه" to listOf("maps", "neshan", "balad", "نقشه", "نشان", "بلد"),
        "اسنپ" to listOf("snapp", "cab.snapp.passenger", "اسنپ"),
        "تپسی" to listOf("tap30", "tapsi", "taxi.tap30.passenger", "تپسی"),
        "دیجیکالا" to listOf("digikala", "دیجیکالا"),
        "دیوار" to listOf("divar", "ir.divar", "دیوار"),
        "بله" to listOf("bale", "ir.nasim", "بله"),
        "ایتا" to listOf("eitaa", "ir.eitaa.messenger", "ایتا"),
        "روبیکا" to listOf("rubika", "app.rbmain.a", "روبیکا"),
        "سروش" to listOf("soroush", "mobi.mmdt.ott", "ir.splus.messenger"),
        "شاد" to listOf("shad", "ir.medu.shad", "شاد"),
        "گپ" to listOf("gap", "com.gapafzar.messenger"),
        "ماشین حساب" to listOf("calculator", "ماشین حساب"),
        "فایل" to listOf("files", "file manager", "فایل"),
        "chatgpt" to listOf("chatgpt", "com.openai.chatgpt"),
        "جمینای" to listOf("gemini", "com.google.android.apps.bard"),
        "کلود" to listOf("claude", "com.anthropic.claude"),
    )

    fun isKnownAliasExact(preparedText: String): String? {
        val norm = PersianNormalizer.normalizeBasic(preparedText)
        return APP_ALIASES.keys.firstOrNull { PersianNormalizer.normalizeBasic(it) == norm }
    }

    fun findBestInstalledApp(context: Context, rawQuery: String, minScore: Double = 0.52): AppCandidate? {
        val normQuery = PersianNormalizer.normalizeBasic(rawQuery)
        if (normQuery.isEmpty()) return null
        val apps = getInstalledLaunchableApps(context)
        return findBestAmongLabels(
            entries = apps.map { it.packageName to it.label },
            rawQuery = rawQuery,
            minScore = minScore,
        )
    }

    /**
     * Pure-JVM testable matcher against ANY list of (packageName, label) installed apps.
     */
    fun findBestAmongLabels(
        entries: List<Pair<String, String>>,
        rawQuery: String,
        minScore: Double = 0.52,
    ): AppCandidate? {
        val normQuery = PersianNormalizer.normalizeBasic(rawQuery)
        if (normQuery.isEmpty()) return null

        val searchTerms = buildList {
            add(normQuery)
            val latin = transliteratePersianToLatin(normQuery)
            if (latin.isNotEmpty()) add(latin)
            for ((k, aliases) in APP_ALIASES) {
                val nk = PersianNormalizer.normalizeBasic(k)
                if (normQuery == nk || (nk.length >= 3 && normQuery.contains(nk))) {
                    aliases.forEach { add(PersianNormalizer.normalizeBasic(it)) }
                }
            }
        }.distinct()

        var best: AppCandidate? = null
        for ((packageName, rawLabel) in entries) {
            val normLabel = PersianNormalizer.normalizeBasic(rawLabel)
            val pkg = packageName.lowercase(Locale.ROOT)
            val pkgShort = pkg.substringAfterLast('.')
            for (term in searchTerms) {
                var score = scoreBilingualMatch(term, normLabel)
                if (term.length >= 3 && (pkg.contains(term) || scoreBilingualMatch(term, pkgShort) >= 0.85)) {
                    score = max(score, 0.90)
                }
                if (pkg == term || normLabel == term) {
                    score = 1.0
                }
                if (best == null || score > best.score) {
                    best = AppCandidate(packageName, rawLabel, score)
                }
            }
        }
        return best?.takeIf { it.score >= minScore }
    }

    fun scoreBilingualMatch(query: String, target: String): Double {
        if (query.isEmpty() || target.isEmpty()) return 0.0
        if (query == target) return 1.0
        if (target.contains(query) || query.contains(target)) {
            val ratio = min(query.length, target.length).toDouble() / max(query.length, target.length)
            return 0.78 + ratio * 0.20
        }
        val qNoLead = stripLeadingVowel(query)
        val tNoLead = stripLeadingVowel(target)
        if (qNoLead.isNotEmpty() && qNoLead == tNoLead) return 0.88

        val qFlat = query.replace(" ", "")
        val tFlat = target.replace(" ", "")
        val dice = diceSimilarity(qFlat, tFlat)
        val lev = levenshteinSimilarity(qFlat, tFlat)
        val dist = levenshteinDistance(qFlat, tFlat)
        val shortBonus = if (qFlat.length in 2..4 && dist <= 1) 0.82 else 0.0

        val tokens = query.split(' ').filter { it.length > 1 }
        val tokenHits = tokens.count { target.contains(it) }
        val tokenScore = if (tokens.isNotEmpty()) tokenHits.toDouble() / tokens.size else 0.0

        return max(max(dice, lev), max(shortBonus, tokenScore * 0.85))
    }

    fun transliteratePersianToLatin(input: String): String = buildString {
        for (c in input) {
            when (c) {
                'ا', 'آ', 'أ', 'إ' -> append('a')
                'ب' -> append('b')
                'پ' -> append('p')
                'ت', 'ط' -> append('t')
                'ث', 'س', 'ص' -> append('s')
                'ج' -> append('j')
                'چ' -> append("ch")
                'ح', 'ه' -> append('h')
                'خ' -> append("kh")
                'د' -> append('d')
                'ذ', 'ز', 'ض', 'ظ' -> append('z')
                'ر' -> append('r')
                'ژ' -> append("zh")
                'ش' -> append("sh")
                'غ', 'ق' -> append("gh")
                'ف' -> append('f')
                'ک' -> append('k')
                'گ' -> append('g')
                'ل' -> append('l')
                'م' -> append('m')
                'ن' -> append('n')
                'و' -> append('o')
                'ی' -> append('i')
                'ع' -> Unit
                else -> if (c in 'a'..'z' || c in '0'..'9' || c == ' ') append(c)
            }
        }
    }.replace(Regex("\\s+"), " ").trim()

    private fun stripLeadingVowel(s: String): String =
        if (s.isNotEmpty() && s[0] in "اآعaeo") s.substring(1).trim() else s

    private fun levenshteinDistance(a: String, b: String): Int {
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            curr.copyInto(prev)
        }
        return prev[b.length]
    }

    private fun levenshteinSimilarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        return 1.0 - (levenshteinDistance(a, b).toDouble() / max(a.length, b.length))
    }

    private fun diceSimilarity(a: String, b: String): Double {
        if (a.length < 2 || b.length < 2) return if (a == b) 1.0 else 0.0
        val bg1 = (0 until a.length - 1).map { a.substring(it, it + 2) }.toSet()
        val bg2 = (0 until b.length - 1).map { b.substring(it, it + 2) }.toSet()
        val overlap = bg1.count { it in bg2 }
        return (2.0 * overlap) / (bg1.size + bg2.size)
    }
}
