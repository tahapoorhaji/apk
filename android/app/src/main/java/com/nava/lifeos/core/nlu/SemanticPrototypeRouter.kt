package com.nava.lifeos.core.nlu

import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt

data class SemanticAlternative(
    val intentId: String,
    val labelFa: String,
    val confidence: Float,
)

data class SemanticIntentMatch(
    val intentId: String,
    val labelFa: String,
    val confidence: Float,
    val margin: Float,
    val ambiguous: Boolean,
    val alternatives: List<SemanticAlternative>,
)

/**
 * Sparse weighted TF-IDF-style word (1.8f) + character 2..5-gram (0.55f) cosine router.
 * Port & major upgrade of legacy semanticRouter.ts: 26 intents, 130+ formal & colloquial Persian prototypes.
 */
@Singleton
class SemanticPrototypeRouter @Inject constructor(
    private val personalStore: PersonalLexiconStore,
) {
    fun classify(rawInput: String): SemanticIntentMatch? {
        val expanded = personalStore.applyAliases(rawInput)
        return classifyPure(
            rawInput = expanded,
            learnedExamples = personalStore.getExamples(),
            habitPrior = { id -> personalStore.getHabitPriorBoost(id) },
        )
    }

    companion object {
        private data class IntentPrototype(
            val id: String,
            val labelFa: String,
            val phrases: List<String>,
        )

        private val PROTOTYPES: List<IntentPrototype> = listOf(
            IntentPrototype(
                "navigate", "مسیریابی و نقشه",
                listOf(
                    "بریم برج میلاد", "منو ببر میدان آزادی", "چطوری برم آزادی", "چجوری برم ونک",
                    "مسیر تا تجریش", "با نشان برو", "با بلد برو", "ترافیک به فرودگاه",
                    "نزدیک ترین پمپ بنزین", "برسونم به پل طبیعت", "راه بده به بازار",
                ),
            ),
            IntentPrototype(
                "call", "تماس تلفنی",
                listOf(
                    "زنگ بزن به علی", "تماس بگیر با مامان", "تلفن کن به رضا", "شماره بگیر",
                    "به ایرانسل متین زنگ بزن", "به متین بزن", "یه زنگ بزن به", "بزنگ به بابا",
                ),
            ),
            IntentPrototype(
                "sms_send", "ارسال پیامک",
                listOf(
                    "پیامک بفرست به", "اس ام اس بده به", "پیام بده به", "اس بده به", "متن بفرست برای",
                ),
            ),
            IntentPrototype(
                "sms_read", "خواندن پیامک",
                listOf(
                    "پیام هامو بخون", "پیامک جدید چی اومده", "پیامک های نخوانده رو بخون",
                    "پیام های علی رو بخون", "اس ام اس هایم را بخوان",
                ),
            ),
            IntentPrototype(
                "otp_bank", "کد تایید و پیامک بانکی",
                listOf(
                    "آخرین کد تایید چنده", "کد پویا رو کپی کن", "کد ورود اسنپ",
                    "آخرین پیامک بانکی", "پیامک بانکی هامو بررسی کن",
                ),
            ),
            IntentPrototype(
                "app_message", "پیام در پیام‌رسان",
                listOf(
                    "در تلگرام پیام بده", "توی واتساپ بفرست", "در ایتا پیام بفرست",
                    "در بله پیام بده", "توی روبیکا بنویس", "به تلگرام بفرست",
                ),
            ),
            IntentPrototype(
                "alarm", "تنظیم آلارم",
                listOf(
                    "آلارم بذار برای", "ساعت بیدارباش بذار", "زنگ هشدار تنظیم کن",
                    "بیدارم کن ساعت هفت", "آلارم ربع به نه",
                ),
            ),
            IntentPrototype(
                "timer", "تنظیم تایمر",
                listOf(
                    "تایمر بذار", "زمان سنج تنظیم کن", "کرنومتر بذار برای", "ده دقیقه دیگه زنگ بزن",
                ),
            ),
            IntentPrototype(
                "focus", "تمرکز و پومودورو",
                listOf(
                    "تایمر تمرکز شروع کن", "بیست و پنج دقیقه تمرکز", "پومودورو بذار", "شروع مطالعه عمیق",
                ),
            ),
            IntentPrototype(
                "calendar", "تقویم و برنامه‌ریزی",
                listOf(
                    "جلسه بذار ساعت ده", "ساعت چهار امروز جلسه بذار", "برنامه امروز تو تقویم چیه",
                    "فردا چه قرارهایی دارم", "زمان بندی جدید بساز",
                ),
            ),
            IntentPrototype(
                "task", "مدیریت کارها",
                listOf(
                    "تسک اضافه کن", "کار جدید ثبت کن", "توی لیست کارها بنویس",
                    "خرید نون رو به کارهام اضافه کن", "تیک کار را بزن", "انجام شد کار",
                ),
            ),
            IntentPrototype(
                "reminder", "یادآور و یادداشت",
                listOf(
                    "یادم بنداز که", "یادآوری بذار", "یادداشت کن", "یه یادداشت بساز", "یادم بیار",
                ),
            ),
            IntentPrototype(
                "music", "موسیقی و پخش",
                listOf(
                    "آهنگ چاوشی بذار", "موزیک پخش کن", "آهنگ بعدی", "آهنگ قبلی", "پاز کن موزیک",
                ),
            ),
            IntentPrototype(
                "open_app", "باز کردن برنامه",
                listOf(
                    "باز کن برنامه", "تلگرام را باز کن", "اینستاگرام را اجرا کن", "برو توی برنامه", "اسپاتیفای",
                ),
            ),
            IntentPrototype(
                "flashlight", "چراغ قوه",
                listOf("چراغ قوه را روشن کن", "فلش را خاموش کن", "چراغ قوه رو بزن", "فلاش گوشی"),
            ),
            IntentPrototype(
                "volume", "تنظیم صدا و زنگ",
                listOf("صدا را کم کن", "صدا را زیاد کن", "گوشی را سایلنت کن", "صدا را عادی کن", "حالت ویبره"),
            ),
            IntentPrototype(
                "brightness", "نور صفحه",
                listOf("نور صفحه را کم کن", "روشنایی را زیاد کن", "نور گوشی رو ببر بالا", "روشنایی صفحه"),
            ),
            IntentPrototype(
                "connectivity", "وای‌فای، بلوتوث و دیتا",
                listOf(
                    "وای فای را روشن کن", "وای فای را خاموش کن", "بلوتوث را باز کن",
                    "اینترنت همراه", "هات اسپات", "حالت هواپیما",
                ),
            ),
            IntentPrototype(
                "battery", "وضعیت باتری",
                listOf("شارژ گوشی چقدره", "باتری چند درصد است", "چقدر شارژ دارم"),
            ),
            IntentPrototype(
                "time", "ساعت و تاریخ",
                listOf("ساعت چنده", "امروز چندمه", "تاریخ امروز چیه", "الان چند شنبه‌است"),
            ),
            IntentPrototype(
                "knowledge", "جستجو و دانشنامه",
                listOf(
                    "دروازه چیه", "آلبرت انیشتین کیه", "ابوعلی سینا کی بود", "حافظ کی بود",
                    "فتوسنتز چیست", "سیاهچاله چیه", "توضیح بده درباره", "معنی چیست",
                    "تاریخچه", "زندگینامه", "پایتخت فرانسه کجاست", "هوش مصنوعی چطور کار میکنه",
                ),
            ),
            IntentPrototype(
                "weather", "آب و هوا",
                listOf("هوا چطوره", "دمای هوا چند درجه است", "آب و هوای امروز", "هوای تهران"),
            ),
            IntentPrototype(
                "crypto", "ارز دیجیتال و بازار",
                listOf("قیمت بیت کوین", "اتریوم چنده", "قیمت تتر", "قیمت دلار و طلا", "وضعیت بورس"),
            ),
            IntentPrototype(
                "finance", "مالی و دخل‌وخرج",
                listOf(
                    "خرج ناهار کردم", "هزینه ثبت کن", "جمع خرج این ماه چقدر شده",
                    "درآمد و حقوق واریز شد", "دنگ گروه رو حساب کن", "نفری چقدر میشه",
                ),
            ),
            IntentPrototype(
                "calculator", "ماشین‌حساب و تبدیل واحد",
                listOf(
                    "تخفیف بگیر حساب کن", "پانزده درصد تخفیف", "سینوس سی درجه",
                    "جذر صد و چهل و چهار", "ده کیلومتر چند مایله", "تبدیل واحد",
                ),
            ),
            IntentPrototype(
                "routine_memory", "روتین و حافظه شخصی",
                listOf(
                    "شب بخیر", "حالت رانندگی", "حالت مطالعه",
                    "ذخیره کن که رمز مودم", "چی درباره مودم بهت گفتم", "یادت باشه که",
                ),
            ),
            IntentPrototype(
                "notifications", "اعلان‌ها و کلیپ‌بورد",
                listOf(
                    "اعلان‌هامو بخون", "اعلان‌ها رو پاک کن", "توی کلیپ بورد چیه", "متن کپی شده رو بخون",
                ),
            ),
            IntentPrototype(
                "sos", "وضعیت اضطراری",
                listOf("کمک اضطراری", "حالت اس او اس", "تماس اضطراری بگیر"),
            ),
        )

        private fun buildVector(raw: String): Map<String, Float> {
            val map = HashMap<String, Float>()
            val words = PersianNormalizer.tokenize(raw)
            for (w in words) {
                val key = "w:$w"
                map[key] = (map[key] ?: 0f) + 1.8f
            }
            val grams = PersianNormalizer.charNgrams(raw, 2, 5)
            for (g in grams) {
                val key = "c:$g"
                map[key] = (map[key] ?: 0f) + 0.55f
            }
            return map
        }

        private fun cosine(a: Map<String, Float>, b: Map<String, Float>): Float {
            var dot = 0f
            var normA = 0f
            var normB = 0f
            for ((k, v) in a) {
                normA += v * v
                val bv = b[k]
                if (bv != null) dot += v * bv
            }
            for (v in b.values) {
                normB += v * v
            }
            if (normA == 0f || normB == 0f) return 0f
            return dot / (sqrt(normA.toDouble()) * sqrt(normB.toDouble())).toFloat()
        }

        private val COMPILED: List<Triple<String, String, List<Map<String, Float>>>> by lazy {
            PROTOTYPES.map { p -> Triple(p.id, p.labelFa, p.phrases.map { buildVector(it) }) }
        }

        private val LABELS: Map<String, String> by lazy {
            PROTOTYPES.associate { it.id to it.labelFa }
        }

        fun classifyPure(
            rawInput: String,
            learnedExamples: List<LearnedExample> = emptyList(),
            habitPrior: (String) -> Float = { 0f },
        ): SemanticIntentMatch? {
            val norm = PersianNormalizer.repairAndSplitClitics(rawInput)
            if (norm.isEmpty()) return null
            val inputVec = buildVector(norm)

            val scores = HashMap<String, Float>(COMPILED.size)
            for ((id, _, vecs) in COMPILED) {
                var best = 0f
                for (pv in vecs) {
                    val sim = cosine(inputVec, pv)
                    if (sim > best) best = sim
                }
                val prior = habitPrior(id)
                scores[id] = (best + prior).coerceAtMost(1f)
            }

            for (ex in learnedExamples) {
                val sim = cosine(inputVec, buildVector(ex.normalized))
                if (sim > 0.35f) {
                    val boosted = (sim * 1.15f).coerceAtMost(1f)
                    val prev = scores[ex.intent] ?: 0f
                    if (boosted > prev) scores[ex.intent] = boosted
                }
            }

            val ranked = scores.entries
                .map { SemanticAlternative(it.key, LABELS[it.key] ?: it.key, it.value) }
                .sortedByDescending { it.confidence }

            if (ranked.isEmpty()) return null
            val top = ranked[0]
            val second = ranked.getOrNull(1) ?: SemanticAlternative(top.intentId, top.labelFa, 0f)
            val margin = top.confidence - second.confidence
            val ambiguous = top.confidence < 0.42f || margin < 0.08f

            return SemanticIntentMatch(
                intentId = top.intentId,
                labelFa = top.labelFa,
                confidence = top.confidence,
                margin = margin,
                ambiguous = ambiguous,
                alternatives = ranked.take(2),
            )
        }
    }
}
