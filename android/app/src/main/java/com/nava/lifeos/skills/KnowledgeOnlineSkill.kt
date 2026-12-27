package com.nava.lifeos.skills

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.nava.lifeos.core.navigation.IranLandmarkGeocoder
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
import com.nava.lifeos.core.voice.PersianSpeechFormatter
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.DecimalFormat
import java.util.Locale
import javax.inject.Inject

/**
 * Headless online-when-connected skill with polite offline fallback:
 *  - Persian Wikipedia summary + READ_MORE dialog follow-up
 *  - Live Open-Meteo Weather (GPS when permitted, Tehran fallback)
 *  - Live CoinGecko Crypto + quick TGJU / TSETMC action links
 *  - Site Search (Divar, Digikala, Torob, Aparat, GitHub, Wikipedia)
 */
class KnowledgeOnlineSkill @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dialogStateManager: DialogStateManager,
) : NavaSkill {
    override val id = "knowledge_online"
    override val category = SkillCategory.KNOWLEDGE
    override val priority = 81

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.KnowledgeQuery ||
            parsed.intent is UtteranceIntent.ReadMore ||
            parsed.intent is UtteranceIntent.WeatherQuery ||
            parsed.intent is UtteranceIntent.CryptoPrice ||
            parsed.intent is UtteranceIntent.SiteSearch ||
            parsed.intent is UtteranceIntent.OpenWebsite ||
            (parsed.intent is UtteranceIntent.FollowUpChoice && context.pending?.originalSkillId == id)

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val isFa = context.isPersian
        if (parsed.intent is UtteranceIntent.FollowUpChoice && context.pending?.kind == ClarificationKind.READ_MORE) {
            val rest = context.pending.actionPayload.trim()
            if (rest.isNotBlank()) {
                return SkillResult.SpokenReply(
                    replyText = rest,
                    spokenText = PersianSpeechFormatter.formatForSpeech(rest),
                    card = ActionCardData("knowledge", if (isFa) "ادامه توضیح" else "More details", rest.take(140)),
                )
            }
        }
        if (parsed.intent is UtteranceIntent.ReadMore) {
            val rest = dialogStateManager.activePending()
                ?.takeIf { it.kind == ClarificationKind.READ_MORE }
                ?.actionPayload?.trim().orEmpty()
            return if (rest.isNotBlank()) {
                SkillResult.SpokenReply(
                    replyText = rest,
                    spokenText = PersianSpeechFormatter.formatForSpeech(rest),
                    card = ActionCardData("knowledge", if (isFa) "ادامه توضیح" else "More details", rest.take(140)),
                )
            } else {
                SkillResult.SpokenReply(
                    replyText = if (isFa) "الان موضوع بازی برای توضیح بیشتر ندارم." else "There's no active topic to expand.",
                )
            }
        }

        return when (val i = parsed.intent) {
            is UtteranceIntent.SiteSearch -> launchSiteSearch(i.siteKey, i.query, isFa)
            is UtteranceIntent.OpenWebsite -> openUrl(i.url, i.label, isFa)
            is UtteranceIntent.KnowledgeQuery -> fetchWikipedia(i.topic, isFa)
            is UtteranceIntent.WeatherQuery -> fetchWeather(i.city, isFa)
            is UtteranceIntent.CryptoPrice -> fetchCryptoOrMarket(i.symbol, isFa)
            else -> SkillResult.NotHandled()
        }
    }

    private suspend fun fetchWikipedia(topic: String, isFa: Boolean): SkillResult = withContext(Dispatchers.IO) {
        if (!IranLandmarkGeocoder.hasInternet(context)) {
            return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "الان به اینترنت وصل نیستی؛ برای جستجوی ویکی‌پدیا اینترنت لازمه." else "You're offline; Wikipedia search needs internet.",
            )
        }
        val encoded = Uri.encode(topic.trim().replace(' ', '_'))
        val lang = if (isFa) "fa" else "en"
        val body = httpGet("https://$lang.wikipedia.org/api/rest_v1/page/summary/$encoded")
            ?: return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "اطلاعاتی درباره «$topic» در ویکی‌پدیا پیدا نکردم." else "No Wikipedia article found for \"$topic\".",
            )
        val json = runCatching { JSONObject(body) }.getOrNull()
        val extract = json?.optString("extract")?.trim().orEmpty()
        val title = json?.optString("title")?.ifBlank { topic } ?: topic
        val pageUrl = json?.optJSONObject("content_urls")?.optJSONObject("mobile")?.optString("page")
            ?: "https://$lang.wikipedia.org/wiki/$encoded"

        if (extract.isBlank()) {
            return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "خلاصه‌ای برای «$topic» پیدا نشد." else "No summary found for \"$topic\".",
            )
        }

        val sentences = extract.split(Regex("(?<=[.؟!])\\s+")).filter { it.isNotBlank() }
        val shortSummary = sentences.take(2).joinToString(" ")
        val remaining = if (sentences.size > 2) sentences.drop(2).joinToString(" ") else ""

        if (remaining.isNotBlank()) {
            return@withContext SkillResult.NeedClarification(
                prompt = if (isFa) "$shortSummary اگه می‌خوای بیشتر بگو تا کاملشو بخونم." else "$shortSummary Say read more for the rest.",
                spokenText = PersianSpeechFormatter.formatForSpeech(shortSummary),
                clarification = PendingClarification(
                    kind = ClarificationKind.READ_MORE,
                    prompt = if (isFa) "بیشتر بخونم؟" else "Read more?",
                    originalSkillId = id,
                    options = listOf(
                        ClarificationOption(label = if (isFa) "بیشتر بگو" else "Read more", payload = "READ_MORE"),
                    ),
                    actionPayload = remaining,
                ),
                card = ActionCardData("knowledge", title, shortSummary, url = pageUrl),
            )
        }
        SkillResult.SpokenReply(
            replyText = shortSummary,
            spokenText = PersianSpeechFormatter.formatForSpeech(shortSummary),
            card = ActionCardData("knowledge", title, shortSummary, url = pageUrl),
        )
    }

    private suspend fun fetchWeather(city: String?, isFa: Boolean): SkillResult = withContext(Dispatchers.IO) {
        if (!IranLandmarkGeocoder.hasInternet(context)) {
            return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "الان به اینترنت وصل نیستی؛ برای آب‌وهوا اینترنت لازمه." else "You're offline; weather requires internet.",
            )
        }
        val coords = when {
            !city.isNullOrBlank() -> IranLandmarkGeocoder.resolveOffline(city)?.let { it.lat to it.lng }
                ?: IranLandmarkGeocoder.resolve(context, city)?.let { it.lat to it.lng }
            else -> IranLandmarkGeocoder.getLastKnownUserLocation(context)?.let { it.lat to it.lng }
        } ?: (35.6892 to 51.3890)
        val label = city?.ifBlank { null } ?: if (isFa) "موقعیت فعلی" else "current location"

        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,wind_speed_10m",
            coords.first,
            coords.second,
        )
        val raw = httpGet(url) ?: return@withContext SkillResult.SpokenReply(
            replyText = if (isFa) "الان اطلاعات آب‌وهوا در دسترس نیست." else "Weather data is currently unavailable.",
        )
        val cur = runCatching { JSONObject(raw).getJSONObject("current") }.getOrNull()
            ?: return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "پاسخ آب‌وهوا خوانده نشد." else "Couldn't parse weather data.",
            )
        val temp = cur.optDouble("temperature_2m", Double.NaN)
        val wind = cur.optDouble("wind_speed_10m", 0.0)
        val tempDisp = PersianNormalizer.toPersianDigits(String.format(Locale.US, "%.1f", temp).trimEnd('0').trimEnd('.'))
        val windDisp = PersianNormalizer.toPersianDigits(String.format(Locale.US, "%.0f", wind))
        val text = if (isFa) {
            "دمای هوای $label الان $tempDisp°C هست و سرعت باد $windDisp کیلومتر بر ساعت."
        } else {
            "Temperature in $label is ${String.format(Locale.US, "%.1f", temp)}°C with wind ${String.format(Locale.US, "%.0f", wind)} km/h."
        }
        SkillResult.SpokenReply(
            replyText = text,
            spokenText = if (isFa) PersianSpeechFormatter.formatForSpeech(text) else null,
            card = ActionCardData("weather", label, "$tempDisp°C • باد $windDisp km/h"),
        )
    }

    private suspend fun fetchCryptoOrMarket(symbol: String, isFa: Boolean): SkillResult = withContext(Dispatchers.IO) {
        if (symbol == "tgju") {
            return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "برای مشاهده لحظه‌ای قیمت طلا، سکه و دلار روی لینک زیر بزن." else "Tap below to open live gold & currency rates on TGJU.",
                card = ActionCardData("market", if (isFa) "طلا، سکه و دلار (TGJU)" else "Gold & Dollar (TGJU)", "tgju.org", url = "https://www.tgju.org"),
            )
        }
        if (symbol == "bourse") {
            return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "برای مشاهده شاخص کل بورس تهران روی لینک زیر بزن." else "Tap below to open Tehran Stock Exchange (TSETMC).",
                card = ActionCardData("market", if (isFa) "بورس تهران (TSETMC)" else "Tehran Bourse", "tsetmc.com", url = "https://www.tsetmc.com"),
            )
        }
        if (!IranLandmarkGeocoder.hasInternet(context)) {
            return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "الان به اینترنت وصل نیستی؛ برای قیمت لحظه‌ای ارز اینترنت لازمه." else "You're offline; live prices require internet.",
            )
        }
        val raw = httpGet("https://api.coingecko.com/api/v3/simple/price?ids=$symbol&vs_currencies=usd")
            ?: return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "دریافت قیمت لحظه‌ای انجام نشد." else "Failed to fetch live price.",
            )
        val usd = runCatching { JSONObject(raw).getJSONObject(symbol).getDouble("usd") }.getOrNull()
            ?: return@withContext SkillResult.SpokenReply(
                replyText = if (isFa) "قیمت پیدا نشد." else "Price unavailable.",
            )
        val nameFa = when (symbol) {
            "bitcoin" -> "بیت‌کوین"
            "ethereum" -> "اتریوم"
            "tether" -> "تتر"
            else -> symbol
        }
        val fmtUsd = DecimalFormat("#,###.##").format(usd)
        val reply = if (isFa) "قیمت لحظه‌ای $nameFa حدود $fmtUsd دلار هست." else "$nameFa is currently $$fmtUsd."
        SkillResult.SpokenReply(
            replyText = reply,
            spokenText = if (isFa) PersianSpeechFormatter.formatForSpeech(reply) else null,
            card = ActionCardData("market", nameFa, "$$fmtUsd", url = "https://www.tgju.org"),
        )
    }

    private fun launchSiteSearch(siteKey: String, query: String, isFa: Boolean): SkillResult {
        val enc = Uri.encode(query)
        val (label, url) = when (siteKey) {
            "divar" -> "دیوار" to "https://divar.ir/s/iran?q=$enc"
            "digikala" -> "دیجی‌کالا" to "https://www.digikala.com/search/?q=$enc"
            "torob" -> "ترب" to "https://torob.com/search/?query=$enc"
            "aparat" -> "آپارات" to "https://www.aparat.com/search/$enc"
            "github" -> "گیت‌هاب" to "https://github.com/search?q=$enc"
            "wikipedia" -> "ویکی‌پدیا" to "https://fa.wikipedia.org/w/index.php?search=$enc"
            else -> siteKey to "https://www.google.com/search?q=$enc"
        }
        return openUrl(url, if (isFa) "جستجوی «$query» در $label" else "Search \"$query\" on $label", isFa)
    }

    private fun openUrl(url: String, label: String, isFa: Boolean): SkillResult {
        val ok = runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
        return SkillResult.SpokenReply(
            replyText = if (ok) {
                if (isFa) "$label باز شد." else "Opened $label."
            } else {
                if (isFa) "مرورگر برای باز کردن $label پیدا نشد." else "No browser found."
            },
            card = ActionCardData("web", label, url, url = url),
        )
    }

    private fun httpGet(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4000
                readTimeout = 4000
                setRequestProperty("User-Agent", "NavaAndroidApp/2.2")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return null
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
