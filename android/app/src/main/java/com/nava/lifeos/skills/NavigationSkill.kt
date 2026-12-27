package com.nava.lifeos.skills

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.nava.lifeos.core.navigation.GeoPoint
import com.nava.lifeos.core.navigation.IranLandmarkGeocoder
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.data.NavigatorApp
import com.nova.lifeos.NovaAccessibilityService
import com.nova.lifeos.mcp.CapabilityDiscovery
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URLEncoder
import java.util.Locale
import javax.inject.Inject

data class NavigationPlan(
    val navigator: NavigatorApp,
    val targetPackage: String?,
    val uriString: String,
    val fallbackUriString: String?,
    val labelFa: String,
    val labelEn: String,
    val needsInternetForExactPin: Boolean = false,
)

/**
 * Verified Deep-Link Navigation Skill with Offline+Online Iranian Geocoding:
 *  - Neshan: https://nshn.ir/?lat=...&lng=... (fallback nshn:lat,lng) — NEVER geo:0,0?q=...
 *  - Balad:  https://balad.ir/location?latitude=...&longitude=... (fallback geo:lat,lng?q=lat,lng(label)) — NEVER geo:0,0?q=...
 *  - Google Maps: google.navigation:q=lat,lng (or encoded text; user GPS for nearest POI)
 *  - Waze: waze://?ll=lat,lng&navigate=yes (or q=encodedDest)
 */
class NavigationSkill @Inject constructor(
    @ApplicationContext private val context: Context,
) : NavaSkill {
    override val id = "navigation"
    override val category = SkillCategory.NAVIGATION
    override val priority = 85

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.Navigate

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val nav = parsed.intent as? UtteranceIntent.Navigate ?: return SkillResult.NotHandled()
        val isFa = context.isPersian

        val snap = CapabilityDiscovery.discover(this.context, false)
        val installedByNav = buildMap<NavigatorApp, String> {
            snap.navigators.forEach { cap ->
                when (cap.id) {
                    "neshan" -> putIfAbsent(NavigatorApp.NESHAN, cap.packageName)
                    "balad" -> putIfAbsent(NavigatorApp.BALAD, cap.packageName)
                    "maps" -> putIfAbsent(NavigatorApp.GOOGLE_MAPS, cap.packageName)
                    "waze" -> putIfAbsent(NavigatorApp.WAZE, cap.packageName)
                }
            }
        }

        val resolvedPoint: GeoPoint? = if (nav.isPoiSearch) {
            IranLandmarkGeocoder.getLastKnownUserLocation(this.context)
        } else {
            IranLandmarkGeocoder.resolve(this.context, nav.destination)
        }
        val userGps: GeoPoint? = if (nav.isPoiSearch) resolvedPoint else null

        val plan = buildNavigationPlan(
            destination = nav.destination,
            preferred = nav.preferredApp ?: context.preferredNavigator,
            isPoiSearch = nav.isPoiSearch,
            installedByNav = installedByNav,
            resolvedPoint = resolvedPoint,
            userLocation = userGps,
        )

        if (plan.needsInternetForExactPin) {
            val navLabel = if (isFa) plan.labelFa else plan.labelEn
            return SkillResult.SpokenReply(
                replyText = if (isFa) {
                    "برای پیدا کردن مختصات دقیق «${nav.destination}» توی $navLabel اینترنت لازمه."
                } else {
                    "Internet is needed to resolve exact coordinates for \"${nav.destination}\" in $navLabel."
                },
                card = ActionCardData("navigation", nav.destination, if (isFa) "نیازمند اینترنت" else "Internet required"),
            )
        }

        var launched = tryLaunchUri(plan.uriString, plan.targetPackage)
        if (!launched && plan.fallbackUriString != null) {
            launched = tryLaunchUri(plan.fallbackUriString, plan.targetPackage)
        }

        if (launched && plan.targetPackage != null &&
            (plan.navigator == NavigatorApp.NESHAN || plan.navigator == NavigatorApp.BALAD) &&
            NovaAccessibilityService.isServiceConnected()
        ) {
            NovaAccessibilityService.armAutoClickLabels(
                plan.targetPackage,
                arrayOf("مسیریابی", "شروع", "Start", "Directions"),
            )
        }

        if (!launched) {
            // Safe web/Google fallback ONLY if chosen app couldn't open the deep link
            val safeFallback = if (resolvedPoint != null && !nav.isPoiSearch) {
                val lat = String.format(Locale.US, "%.6f", resolvedPoint.lat)
                val lng = String.format(Locale.US, "%.6f", resolvedPoint.lng)
                "https://maps.google.com/?q=$lat,$lng"
            } else {
                val encoded = Uri.encode(nav.destination)
                "https://maps.google.com/?q=$encoded"
            }
            launched = tryLaunchUri(safeFallback, null)
        }

        val navLabel = if (isFa) plan.labelFa else plan.labelEn
        val displayDest = resolvedPoint?.takeUnless { nav.isPoiSearch }?.label ?: nav.destination
        val coordHint = if (resolvedPoint != null && !nav.isPoiSearch) {
            String.format(Locale.US, " · %.4f, %.4f", resolvedPoint.lat, resolvedPoint.lng)
        } else ""

        return SkillResult.SpokenReply(
            replyText = if (launched) {
                if (nav.isPoiSearch) {
                    if (isFa) "جستجوی «${nav.destination}» توی $navLabel باز شد." else "Searching for ${nav.destination} in $navLabel."
                } else {
                    if (isFa) "مسیریابی به «$displayDest» توی $navLabel باز شد." else "Navigating to $displayDest in $navLabel."
                }
            } else {
                if (isFa) "هیچ برنامه مسیریابی روی گوشیت پیدا نشد." else "No navigation app found."
            },
            card = if (launched) ActionCardData("navigation", displayDest, "$navLabel$coordHint") else null,
        )
    }

    private fun tryLaunchUri(uriStr: String, pkg: String?): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriStr)).apply {
            if (!pkg.isNullOrBlank()) setPackage(pkg)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
            true
        } else false
    }.getOrDefault(false)

    companion object {
        val NESHAN_PACKAGES = listOf(
            "org.rajman.neshan.traffic.tehran.navigator",
            "org.rajman.neshan.traffic.navigator",
        )
        val BALAD_PACKAGES = listOf(
            "ir.balad",
            "com.baladmaps",
        )

        /**
         * Pure-JVM testable deep-link planner guaranteeing Neshan & Balad NEVER receive geo:0,0?q=...
         */
        fun buildNavigationPlan(
            destination: String,
            preferred: NavigatorApp,
            isPoiSearch: Boolean,
            installedByNav: Map<NavigatorApp, String>,
            resolvedPoint: GeoPoint? = null,
            userLocation: GeoPoint? = null,
        ): NavigationPlan {
            val encoded = URLEncoder.encode(destination, "UTF-8").replace("+", "%20")
            val chosen = if (preferred != NavigatorApp.AUTO && installedByNav.containsKey(preferred)) {
                preferred
            } else {
                listOf(NavigatorApp.NESHAN, NavigatorApp.BALAD, NavigatorApp.GOOGLE_MAPS, NavigatorApp.WAZE)
                    .firstOrNull { installedByNav.containsKey(it) }
                    ?: NavigatorApp.GOOGLE_MAPS
            }
            val pkg = installedByNav[chosen]
            val (labelFa, labelEn) = when (chosen) {
                NavigatorApp.NESHAN -> "نشان" to "Neshan"
                NavigatorApp.BALAD -> "بلد" to "Balad"
                NavigatorApp.WAZE -> "ویز" to "Waze"
                NavigatorApp.GOOGLE_MAPS -> "گوگل مپس" to "Google Maps"
                NavigatorApp.AUTO -> "مسیریاب" to "Navigation"
            }

            if (isPoiSearch) {
                val baseLat = userLocation?.let { String.format(Locale.US, "%.6f", it.lat) } ?: "35.6892"
                val baseLng = userLocation?.let { String.format(Locale.US, "%.6f", it.lng) } ?: "51.3890"
                val poiUri = "geo:$baseLat,$baseLng?q=$encoded"
                return NavigationPlan(
                    navigator = chosen,
                    targetPackage = pkg,
                    uriString = poiUri,
                    fallbackUriString = "https://maps.google.com/?q=$encoded",
                    labelFa = labelFa,
                    labelEn = labelEn,
                )
            }

            if (resolvedPoint != null) {
                val lat = String.format(Locale.US, "%.6f", resolvedPoint.lat)
                val lng = String.format(Locale.US, "%.6f", resolvedPoint.lng)
                val labelEnc = URLEncoder.encode(resolvedPoint.label, "UTF-8").replace("+", "%20")
                return when (chosen) {
                    NavigatorApp.NESHAN -> NavigationPlan(
                        navigator = chosen,
                        targetPackage = pkg,
                        uriString = "https://nshn.ir/?lat=$lat&lng=$lng",
                        fallbackUriString = "nshn:$lat,$lng",
                        labelFa = labelFa,
                        labelEn = labelEn,
                    )
                    NavigatorApp.BALAD -> NavigationPlan(
                        navigator = chosen,
                        targetPackage = pkg,
                        uriString = "https://balad.ir/location?latitude=$lat&longitude=$lng",
                        fallbackUriString = "geo:$lat,$lng?q=$lat,$lng($labelEnc)",
                        labelFa = labelFa,
                        labelEn = labelEn,
                    )
                    NavigatorApp.WAZE -> NavigationPlan(
                        navigator = chosen,
                        targetPackage = pkg,
                        uriString = "waze://?ll=$lat,$lng&navigate=yes",
                        fallbackUriString = "https://waze.com/ul?ll=$lat,$lng&navigate=yes",
                        labelFa = labelFa,
                        labelEn = labelEn,
                    )
                    NavigatorApp.GOOGLE_MAPS, NavigatorApp.AUTO -> NavigationPlan(
                        navigator = chosen,
                        targetPackage = pkg,
                        uriString = "google.navigation:q=$lat,$lng",
                        fallbackUriString = "geo:$lat,$lng?q=$lat,$lng($labelEnc)",
                        labelFa = labelFa,
                        labelEn = labelEn,
                    )
                }
            }

            // No coordinates resolved (offline + obscure address)
            return when (chosen) {
                NavigatorApp.NESHAN, NavigatorApp.BALAD -> NavigationPlan(
                    navigator = chosen,
                    targetPackage = pkg,
                    uriString = "",
                    fallbackUriString = null,
                    labelFa = labelFa,
                    labelEn = labelEn,
                    needsInternetForExactPin = true,
                )
                NavigatorApp.WAZE -> NavigationPlan(
                    navigator = chosen,
                    targetPackage = pkg,
                    uriString = "waze://?q=$encoded&navigate=yes",
                    fallbackUriString = "https://waze.com/ul?q=$encoded&navigate=yes",
                    labelFa = labelFa,
                    labelEn = labelEn,
                )
                NavigatorApp.GOOGLE_MAPS, NavigatorApp.AUTO -> NavigationPlan(
                    navigator = chosen,
                    targetPackage = pkg,
                    uriString = "google.navigation:q=$encoded",
                    fallbackUriString = "https://maps.google.com/?q=$encoded",
                    labelFa = labelFa,
                    labelEn = labelEn,
                )
            }
        }
    }
}
