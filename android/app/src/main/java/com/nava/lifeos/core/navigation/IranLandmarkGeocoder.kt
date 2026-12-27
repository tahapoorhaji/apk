package com.nava.lifeos.core.navigation

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.content.ContextCompat
import com.nava.lifeos.core.nlu.AppMatcher
import com.nava.lifeos.core.nlu.PersianNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume

data class GeoPoint(
    val lat: Double,
    val lng: Double,
    val label: String,
    val source: String, // "offline", "android_geocoder", "nominatim", "user_gps"
)

private data class LandmarkEntry(
    val names: List<String>,
    val lat: Double,
    val lng: Double,
    val canonicalLabel: String,
)

/**
 * Offline-first Iranian Geocoder powering Neshan, Balad, Google Maps & Waze:
 *  - Layer A: 110+ curated famous Iranian landmarks, squares, airports, shrines,
 *             universities, tourist sites & all 31 provincial capitals (works in Airplane Mode!).
 *  - Layer B: Online Android Geocoder biased to user GPS within Iran bounding box (25..40, 44..63.5)
 *             with OpenStreetMap Nominatim HTTP fallback (3.5s timeout).
 *  - Layer C: Safe user GPS lookup for nearest POI searches.
 */
object IranLandmarkGeocoder {

    private const val IRAN_MIN_LAT = 25.0
    private const val IRAN_MAX_LAT = 40.0
    private const val IRAN_MIN_LNG = 44.0
    private const val IRAN_MAX_LNG = 63.5

    // 110+ verified real coordinates across Iran (Tehran landmarks, airports, shrines, universities & 31 provincial capitals)
    private val LANDMARKS: List<LandmarkEntry> = listOf(
        // Tehran Icons & Squares
        LandmarkEntry(listOf("برج میلاد", "میلاد تاور", "milad tower"), 35.7448, 51.3753, "برج میلاد"),
        LandmarkEntry(listOf("میدان آزادی", "برج آزادی", "آزادی", "azadi tower", "azadi square"), 35.6997, 51.3380, "میدان آزادی"),
        LandmarkEntry(listOf("پل طبیعت", "پارک آب و آتش", "آب و آتش", "tabiat bridge"), 35.7540, 51.4203, "پل طبیعت"),
        LandmarkEntry(listOf("میدان تجریش", "تجریش", "بازار تجریش", "امامزاده صالح", "tajrish"), 35.8045, 51.4307, "میدان تجریش"),
        LandmarkEntry(listOf("میدان ونک", "ونک", "vanak"), 35.7575, 51.4100, "میدان ونک"),
        LandmarkEntry(listOf("میدان انقلاب", "انقلاب", "enghelab"), 35.7010, 51.3912, "میدان انقلاب"),
        LandmarkEntry(listOf("میدان ولیعصر", "ولیعصر", "valiasr square"), 35.7117, 51.4070, "میدان ولیعصر"),
        LandmarkEntry(listOf("میدان هفت تیر", "هفت تیر", "haft tir"), 35.7176, 51.4264, "میدان هفت تیر"),
        LandmarkEntry(listOf("میدان فردوسی", "فردوسی", "ferdowsi"), 35.7003, 51.4192, "میدان فردوسی"),
        LandmarkEntry(listOf("میدان امام حسین", "امام حسین", "emam hossein"), 35.7006, 51.4437, "میدان امام حسین"),
        LandmarkEntry(listOf("میدان صادقیه", "صادقیه", "فلکه دوم صادقیه", "sadeghieh"), 35.7219, 51.3372, "فلکه دوم صادقیه"),
        LandmarkEntry(listOf("میدان پونک", "پونک", "punak"), 35.7647, 51.3338, "میدان پونک"),
        LandmarkEntry(listOf("میدان رسالت", "رسالت", "resalat"), 35.7364, 51.4883, "میدان رسالت"),
        LandmarkEntry(listOf("میدان نبوت", "هفت حوض", "نارمک"), 35.7327, 51.4910, "میدان نبوت (هفت‌حوض)"),
        LandmarkEntry(listOf("میدان تهرانپارس", "تهرانپارس", "فلکه اول تهرانپارس"), 35.7295, 51.5290, "فلکه اول تهرانپارس"),
        LandmarkEntry(listOf("میدان قدس", "قدس"), 35.8078, 51.4342, "میدان قدس"),
        LandmarkEntry(listOf("میدان نیاوران", "نیاوران", "کاخ نیاوران"), 35.8178, 51.4718, "کاخ نیاوران"),
        LandmarkEntry(listOf("میدان راه آهن", "راه آهن تهران", "ایستگاه راه آهن"), 35.6584, 51.3976, "ایستگاه راه‌آهن تهران"),
        LandmarkEntry(listOf("میدان امام خمینی", "توپخانه", "میدان توپخانه", "سبزه میدان"), 35.6852, 51.4216, "میدان امام خمینی"),
        LandmarkEntry(listOf("میدان بهارستان", "بهارستان", "مجلس"), 35.6911, 51.4357, "میدان بهارستان"),
        LandmarkEntry(listOf("میدان آرژانتین", "آرژانتین", "ترمینال بیهقی"), 35.7372, 51.4150, "میدان آرژانتین"),
        LandmarkEntry(listOf("میدان فاطمی", "جهاد", "میدان جهاد"), 35.7196, 51.4046, "میدان جهاد (فاطمی)"),
        LandmarkEntry(listOf("میدان صنعت", "شهرک غرب", "میلاد نور"), 35.7580, 51.3700, "میدان صنعت"),
        LandmarkEntry(listOf("سعادت آباد", "میدان کاج", "کاج"), 35.7834, 51.3752, "میدان کاج (سعادت‌آباد)"),
        LandmarkEntry(listOf("چیتگر", "دریاچه چیتگر", "دریاچه شهدای خلیج فارس", "باملند"), 35.7478, 51.2094, "دریاچه چیتگر"),
        LandmarkEntry(listOf("پارک ملت", "بوستان ملت", "ملت"), 35.7782, 51.4096, "پارک ملت"),
        LandmarkEntry(listOf("پارک لاله", "بوستان لاله", "لاله"), 35.7104, 51.3926, "پارک لاله"),
        LandmarkEntry(listOf("پارک ساعی", "بوستان ساعی"), 35.7351, 51.4109, "پارک ساعی"),
        LandmarkEntry(listOf("پارک جمشیدیه", "جمشیدیه"), 35.8170, 51.4581, "پارک جمشیدیه"),
        LandmarkEntry(listOf("بام تهران", "توچال", "تله کابین توچال"), 35.8173, 51.4017, "بام تهران (توچال)"),
        LandmarkEntry(listOf("دربند", "میدان دربند"), 35.8194, 51.4254, "دربند"),
        LandmarkEntry(listOf("درکه", "میدان درکه"), 35.8058, 51.3858, "درکه"),
        LandmarkEntry(listOf("بازار بزرگ تهران", "بازار تهران", "بازار بزرگ"), 35.6763, 51.4209, "بازار بزرگ تهران"),
        LandmarkEntry(listOf("کاخ گلستان", "گلستان"), 35.6797, 51.4205, "کاخ گلستان"),
        LandmarkEntry(listOf("کاخ سعدآباد", "سعدآباد"), 35.8165, 51.4237, "مجموعه سعدآباد"),
        LandmarkEntry(listOf("موزه ملی", "موزه ملی ایران"), 35.6873, 51.4146, "موزه ملی ایران"),
        LandmarkEntry(listOf("ایران مال", "iran mall"), 35.7540, 51.1862, "ایران مال"),
        LandmarkEntry(listOf("پالادیوم", "مرکز خرید پالادیوم"), 35.7989, 51.4128, "پالادیوم"),
        LandmarkEntry(listOf("کوروش مال", "مجتمع کوروش"), 35.7376, 51.3143, "کوروش مال"),
        LandmarkEntry(listOf("اپال", "مجتمع اپال"), 35.7878, 51.3510, "مجتمع اپال"),
        LandmarkEntry(listOf("باغ کتاب", "باغ کتاب تهران"), 35.7524, 51.4319, "باغ کتاب تهران"),
        LandmarkEntry(listOf("نمایشگاه بین المللی", "نمایشگاه تهران"), 35.7867, 51.4046, "نمایشگاه بین‌المللی تهران"),
        LandmarkEntry(listOf("استادیوم آزادی", "ورزشگاه آزادی"), 35.7244, 51.2756, "ورزشگاه آزادی"),
        LandmarkEntry(listOf("بهشت زهرا", "حرم امام"), 35.5346, 51.3749, "بهشت زهرا"),
        LandmarkEntry(listOf("بیمارستان میلاد"), 35.7478, 51.3739, "بیمارستان میلاد"),
        LandmarkEntry(listOf("بیمارستان امام خمینی"), 35.7107, 51.3812, "بیمارستان امام خمینی"),
        LandmarkEntry(listOf("ترمینال غرب", "پایانه غرب"), 35.7023, 51.3340, "پایانه غرب"),
        LandmarkEntry(listOf("ترمینال جنوب", "پایانه جنوب"), 35.6512, 51.4253, "پایانه جنوب"),
        LandmarkEntry(listOf("ترمینال شرق", "پایانه شرق"), 35.7249, 51.5315, "پایانه شرق"),
        // Major Airports
        LandmarkEntry(listOf("فرودگاه امام خمینی", "فرودگاه امام", "ایمام ایرپورت", "ika"), 35.4161, 51.1522, "فرودگاه بین‌المللی امام خمینی"),
        LandmarkEntry(listOf("فرودگاه مهرآباد", "مهرآباد", "mehrabad"), 35.6892, 51.3134, "فرودگاه مهرآباد"),
        LandmarkEntry(listOf("فرودگاه مشهد", "فرودگاه هاشمی نژاد"), 36.2352, 59.6410, "فرودگاه مشهد"),
        LandmarkEntry(listOf("فرودگاه اصفهان"), 32.7508, 51.8613, "فرودگاه اصفهان"),
        LandmarkEntry(listOf("فرودگاه شیراز"), 29.5392, 52.5898, "فرودگاه شیراز"),
        LandmarkEntry(listOf("فرودگاه تبریز"), 38.1339, 46.2350, "فرودگاه تبریز"),
        LandmarkEntry(listOf("فرودگاه کیش"), 26.5262, 53.9802, "فرودگاه کیش"),
        LandmarkEntry(listOf("فرودگاه اهواز"), 31.3374, 48.7620, "فرودگاه اهواز"),
        // Major Universities
        LandmarkEntry(listOf("دانشگاه تهران"), 35.7027, 51.3958, "دانشگاه تهران"),
        LandmarkEntry(listOf("دانشگاه شریف", "شریف", "صنعتی شریف"), 35.7036, 51.3515, "دانشگاه صنعتی شریف"),
        LandmarkEntry(listOf("دانشگاه امیرکبیر", "امیرکبیر", "پلی تکنیک"), 35.7033, 51.4098, "دانشگاه صنعتی امیرکبیر"),
        LandmarkEntry(listOf("دانشگاه علم و صنعت", "علم و صنعت"), 35.7448, 51.5015, "دانشگاه علم و صنعت"),
        LandmarkEntry(listOf("دانشگاه شهید بهشتی", "شهید بهشتی", "ملی"), 35.7991, 51.3949, "دانشگاه شهید بهشتی"),
        LandmarkEntry(listOf("دانشگاه علامه طباطبایی", "علامه طباطبایی"), 35.7458, 51.3517, "دانشگاه علامه طباطبایی"),
        LandmarkEntry(listOf("دانشگاه تربیت مدرس", "تربیت مدرس"), 35.7219, 51.3849, "دانشگاه تربیت مدرس"),
        LandmarkEntry(listOf("دانشگاه فردوسی مشهد", "دانشگاه فردوسی"), 36.3106, 59.5326, "دانشگاه فردوسی مشهد"),
        // Shrines & Famous Landmarks Across Iran
        LandmarkEntry(listOf("حرم امام رضا", "حرم مطهر", "حرم مشهد", "امام رضا"), 36.2880, 59.6157, "حرم مطهر امام رضا (ع)"),
        LandmarkEntry(listOf("حرم حضرت معصومه", "حرم قم", "حضرت معصومه"), 34.6420, 50.8794, "حرم حضرت معصومه (س)"),
        LandmarkEntry(listOf("شاهچراغ", "حرم شاهچراغ"), 29.6095, 52.5439, "حرم شاهچراغ"),
        LandmarkEntry(listOf("جمکران", "مسجد جمکران"), 34.5831, 50.9168, "مسجد جمکران"),
        LandmarkEntry(listOf("میدان نقش جهان", "نقش جهان", "میدان امام اصفهان"), 32.6574, 51.6775, "میدان نقش جهان"),
        LandmarkEntry(listOf("سی و سه پل", "33 پل"), 32.6444, 51.6675, "سی‌وسه‌پل"),
        LandmarkEntry(listOf("پل خواجو", "خواجو"), 32.6368, 51.6836, "پل خواجو"),
        LandmarkEntry(listOf("چهل ستون", "کاخ چهلستون"), 32.6576, 51.6719, "کاخ چهلستون"),
        LandmarkEntry(listOf("حافظیه", "آرامگاه حافظ"), 29.6256, 52.5582, "حافظیه"),
        LandmarkEntry(listOf("سعدیه", "آرامگاه سعدی"), 29.6226, 52.5830, "سعدیه"),
        LandmarkEntry(listOf("تخت جمشید", "پرسپولیس", "persepolis"), 29.9352, 52.8916, "تخت جمشید"),
        LandmarkEntry(listOf("پاسارگاد", "آرامگاه کوروش"), 30.1945, 53.1674, "پاسارگاد"),
        LandmarkEntry(listOf("ارگ کریمخان", "کریمخان"), 29.6177, 52.5446, "ارگ کریم‌خان"),
        LandmarkEntry(listOf("باغ ارم", "ارم شیراز"), 29.6358, 52.5256, "باغ ارم"),
        LandmarkEntry(listOf("دروازه قرآن"), 29.6358, 52.5619, "دروازه قرآن"),
        LandmarkEntry(listOf("ایل گلی", "شاه گلی"), 38.0235, 46.3652, "ائل‌گلی تبریز"),
        LandmarkEntry(listOf("بازار تبریز"), 38.0810, 46.2923, "بازار تاریخی تبریز"),
        LandmarkEntry(listOf("ماسوله"), 37.1552, 48.9896, "ماسوله"),
        LandmarkEntry(listOf("قلعه رودخان"), 37.0642, 49.2397, "قلعه رودخان"),
        LandmarkEntry(listOf("نمک آبرود", "تله کابین نمک آبرود"), 36.6808, 51.2981, "نمک‌آبرود"),
        LandmarkEntry(listOf("جاده چالوس", "چالوس"), 36.6550, 51.4204, "چالوس"),
        LandmarkEntry(listOf("دره ستارگان"), 26.8631, 56.0170, "دره ستارگان قشم"),
        LandmarkEntry(listOf("جزیره هرمز", "هرمز"), 27.0648, 56.4539, "جزیره هرمز"),
        LandmarkEntry(listOf("کیش", "جزیره کیش"), 26.5325, 53.9868, "جزیره کیش"),
        LandmarkEntry(listOf("قشم", "جزیره قشم"), 26.9581, 56.2719, "جزیره قشم"),
        // All 31 Provincial Capitals
        LandmarkEntry(listOf("تهران", "tehran"), 35.6892, 51.3890, "تهران"),
        LandmarkEntry(listOf("مشهد", "mashhad"), 36.2972, 59.6067, "مشهد"),
        LandmarkEntry(listOf("اصفهان", "isfahan", "esfahan"), 32.6546, 51.6680, "اصفهان"),
        LandmarkEntry(listOf("شیراز", "shiraz"), 29.5918, 52.5837, "شیراز"),
        LandmarkEntry(listOf("تبریز", "tabriz"), 38.0962, 46.2738, "تبریز"),
        LandmarkEntry(listOf("کرج", "karaj"), 35.8400, 50.9391, "کرج"),
        LandmarkEntry(listOf("قم", "qom"), 34.6399, 50.8759, "قم"),
        LandmarkEntry(listOf("اهواز", "ahvaz"), 31.3183, 48.6706, "اهواز"),
        LandmarkEntry(listOf("کرمانشاه", "kermanshah"), 34.3142, 47.0650, "کرمانشاه"),
        LandmarkEntry(listOf("ارومیه", "urmia"), 37.5527, 45.0761, "ارومیه"),
        LandmarkEntry(listOf("رشت", "rasht"), 37.2808, 49.5832, "رشت"),
        LandmarkEntry(listOf("زاهدان", "zahedan"), 29.4963, 60.8629, "زاهدان"),
        LandmarkEntry(listOf("همدان", "hamedan"), 34.7982, 48.5146, "همدان"),
        LandmarkEntry(listOf("کرمان", "kerman"), 30.2839, 57.0834, "کرمان"),
        LandmarkEntry(listOf("یزد", "yazd"), 31.8974, 54.3569, "یزد"),
        LandmarkEntry(listOf("اردبیل", "ardabil"), 38.2498, 48.2933, "اردبیل"),
        LandmarkEntry(listOf("بندرعباس", "بندر عباس", "bandar abbas"), 27.1865, 56.2808, "بندرعباس"),
        LandmarkEntry(listOf("اراک", "arak"), 34.0954, 49.7013, "اراک"),
        LandmarkEntry(listOf("زنجان", "zanjan"), 36.6736, 48.4787, "زنجان"),
        LandmarkEntry(listOf("سنندج", "sanandaj"), 35.3219, 46.9862, "سنندج"),
        LandmarkEntry(listOf("قزوین", "qazvin"), 36.2688, 50.0041, "قزوین"),
        LandmarkEntry(listOf("خرم آباد", "خرماباد", "khorramabad"), 33.4878, 48.3558, "خرم‌آباد"),
        LandmarkEntry(listOf("گرگان", "gorgan"), 36.8427, 54.4439, "گرگان"),
        LandmarkEntry(listOf("ساری", "sari"), 36.5633, 53.0601, "ساری"),
        LandmarkEntry(listOf("بجنورد", "bojnurd"), 37.4747, 57.3290, "بجنورد"),
        LandmarkEntry(listOf("بوشهر", "bushehr"), 28.9234, 50.8203, "بوشهر"),
        LandmarkEntry(listOf("بیرجند", "birjand"), 32.8663, 59.2211, "بیرجند"),
        LandmarkEntry(listOf("ایلام", "ilam"), 33.6374, 46.4227, "ایلام"),
        LandmarkEntry(listOf("شهرکرد", "شهر کرد", "shahrekord"), 32.3256, 50.8644, "شهرکرد"),
        LandmarkEntry(listOf("یاسوج", "yasuj"), 30.6682, 51.5880, "یاسوج"),
        LandmarkEntry(listOf("سمنان", "semnan"), 35.5769, 53.3920, "سمنان"),
        // Bonus major hubs
        LandmarkEntry(listOf("کاشان", "kashan"), 33.9850, 51.4100, "کاشان"),
        LandmarkEntry(listOf("نیشابور", "neyshabur"), 36.2133, 58.7958, "نیشابور"),
        LandmarkEntry(listOf("آبادان", "abadan"), 30.3392, 48.3043, "آبادان"),
        LandmarkEntry(listOf("دزفول", "dezful"), 32.3811, 48.4058, "دزفول"),
        LandmarkEntry(listOf("رامسر", "ramsar"), 36.9231, 50.6489, "رامسر"),
        LandmarkEntry(listOf("لاهیجان", "lahijan"), 37.2071, 50.0034, "لاهیجان"),
        LandmarkEntry(listOf("بندر انزلی", "انزلی"), 37.4728, 49.4622, "بندر انزلی"),
        LandmarkEntry(listOf("چابهار", "chabahar"), 25.2919, 60.6430, "چابهار"),
    )

    /**
     * Pure-JVM testable offline Iranian landmark matcher.
     */
    fun resolveOffline(rawDestination: String): GeoPoint? {
        val norm = PersianNormalizer.normalizeBasic(rawDestination)
            .replace(Regex("^(?:به سمت|سمت|طرف|مقصد)\\s+"), "")
            .trim()
        if (norm.length < 2) return null

        // Exact normalized alias match first
        for (entry in LANDMARKS) {
            for (alias in entry.names) {
                if (PersianNormalizer.normalizeBasic(alias) == norm) {
                    return GeoPoint(entry.lat, entry.lng, entry.canonicalLabel, "offline")
                }
            }
        }

        // High-confidence fuzzy / substring match (never false-positive generic words)
        var best: GeoPoint? = null
        var bestScore = 0.0
        for (entry in LANDMARKS) {
            for (alias in entry.names) {
                val nAlias = PersianNormalizer.normalizeBasic(alias)
                if (nAlias.length < 3) continue
                val score = AppMatcher.scoreBilingualMatch(norm, nAlias)
                if (score > bestScore) {
                    bestScore = score
                    best = GeoPoint(entry.lat, entry.lng, entry.canonicalLabel, "offline")
                }
            }
        }
        return best?.takeIf { bestScore >= 0.80 }
    }

    suspend fun resolve(context: Context, destination: String): GeoPoint? {
        resolveOffline(destination)?.let { return it }
        if (!hasInternet(context)) return null
        val userLoc = getLastKnownUserLocation(context)
        return withContext(Dispatchers.IO) {
            queryAndroidGeocoder(context, destination, userLoc)
                ?: queryNominatim(destination)
        }
    }

    fun getLastKnownUserLocation(context: Context): GeoPoint? {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return null
        return runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            var best: Location? = null
            if (fine) {
                best = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            }
            val net = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (best == null || (net != null && net.time > best.time)) {
                best = net
            }
            best?.let { GeoPoint(it.latitude, it.longitude, "موقعیت فعلی", "user_gps") }
        }.getOrNull()
    }

    fun hasInternet(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    private fun isInsideIran(lat: Double, lng: Double): Boolean =
        lat in IRAN_MIN_LAT..IRAN_MAX_LAT && lng in IRAN_MIN_LNG..IRAN_MAX_LNG

    private suspend fun queryAndroidGeocoder(
        context: Context,
        query: String,
        bias: GeoPoint?,
    ): GeoPoint? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale("fa", "IR"))
        val fullQuery = if (query.contains("ایران") || query.contains("iran", ignoreCase = true)) query else "$query, ایران"

        val addresses: List<Address> = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocationName(
                        fullQuery,
                        5,
                        IRAN_MIN_LAT,
                        IRAN_MIN_LNG,
                        IRAN_MAX_LAT,
                        IRAN_MAX_LNG,
                    ) { list ->
                        if (cont.isActive) cont.resume(list)
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocationName(
                    fullQuery,
                    5,
                    IRAN_MIN_LAT,
                    IRAN_MIN_LNG,
                    IRAN_MAX_LAT,
                    IRAN_MAX_LNG,
                ).orEmpty()
            }
        } catch (_: Throwable) {
            emptyList()
        }

        val valid = addresses.filter { isInsideIran(it.latitude, it.longitude) }
        if (valid.isEmpty()) return null
        val chosen = if (bias != null) {
            valid.minByOrNull { a ->
                val dLat = a.latitude - bias.lat
                val dLng = a.longitude - bias.lng
                dLat * dLat + dLng * dLng
            } ?: valid.first()
        } else valid.first()

        val label = chosen.featureName?.takeIf { it.isNotBlank() } ?: query
        return GeoPoint(chosen.latitude, chosen.longitude, label, "android_geocoder")
    }

    private fun queryNominatim(query: String): GeoPoint? {
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = URL("https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=1&countrycodes=ir&accept-language=fa")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3500
                readTimeout = 3500
                setRequestProperty("User-Agent", "NavaAndroidApp/2.2 (offline-first assistant)")
            }
            if (conn.responseCode != 200) return null
            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val arr = JSONArray(body)
            if (arr.length() == 0) return null
            val obj = arr.getJSONObject(0)
            val lat = obj.optString("lat").toDoubleOrNull() ?: return null
            val lng = obj.optString("lon").toDoubleOrNull() ?: return null
            if (!isInsideIran(lat, lng)) return null
            val label = obj.optString("display_name").substringBefore(',').ifBlank { query }
            GeoPoint(lat, lng, label, "nominatim")
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
