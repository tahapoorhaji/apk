package com.nava.lifeos.skills

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import javax.inject.Inject

data class NavigationPlan(
    val navigator: NavigatorApp,
    val targetPackage: String?,
    val uriString: String,
    val labelFa: String,
    val labelEn: String,
)

/**
 * Real-package Intent / Deep-link navigation for:
 *  - Neshan: BOTH org.rajman.neshan.traffic.tehran.navigator (Play Store) & org.rajman.neshan.traffic.navigator (Bazaar/Myket)
 *  - Balad: BOTH ir.balad (Bazaar/Myket) & com.baladmaps (Play Store)
 *  - Google Maps: google.navigation:q=... (or geo:0,0?q=... for POI)
 *  - Waze: waze://?q=...&navigate=yes
 * Checks live CapabilityDiscovery snapshot before selecting a navigator, never launching bare main launchers.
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
        val plan = buildNavigationPlan(
            destination = nav.destination,
            preferred = nav.preferredApp ?: context.preferredNavigator,
            isPoiSearch = nav.isPoiSearch,
            installedByNav = installedByNav,
        )

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(plan.uriString)).apply {
            plan.targetPackage?.let { setPackage(it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        var launched = runCatching {
            if (intent.resolveActivity(this.context.packageManager) != null) {
                this.context.startActivity(intent); true
            } else false
        }.getOrDefault(false)

        if (launched && plan.targetPackage != null &&
            (plan.navigator == NavigatorApp.NESHAN || plan.navigator == NavigatorApp.BALAD) &&
            NovaAccessibilityService.isServiceConnected()
        ) {
            NovaAccessibilityService.armAutoClickLabels(
                plan.targetPackage,
                arrayOf("مسیریابی", "شروع", "Start", "Directions"),
            )
        }

        val encoded = Uri.encode(nav.destination)
        if (!launched) {
            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            launched = runCatching { this.context.startActivity(fallback); true }.getOrDefault(false)
        }

        if (!launched) {
            val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=$encoded"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            launched = runCatching { this.context.startActivity(web); true }.getOrDefault(false)
        }

        val navLabel = if (isFa) plan.labelFa else plan.labelEn
        return SkillResult.SpokenReply(
            replyText = if (launched) {
                if (nav.isPoiSearch) {
                    if (isFa) "جستجوی «${nav.destination}» توی $navLabel باز شد." else "Searching for ${nav.destination} in $navLabel."
                } else {
                    if (isFa) "مسیریابی به «${nav.destination}» توی $navLabel باز شد." else "Navigating to ${nav.destination} in $navLabel."
                }
            } else {
                if (isFa) "هیچ برنامه مسیریابی روی گوشیت پیدا نشد." else "No navigation app found."
            },
            card = if (launched) ActionCardData("navigation", nav.destination, navLabel) else null,
        )
    }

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
         * Pure-JVM testable navigation deep-link planner.
         */
        fun buildNavigationPlan(
            destination: String,
            preferred: NavigatorApp,
            isPoiSearch: Boolean,
            installedByNav: Map<NavigatorApp, String>,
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
            val uri = if (isPoiSearch) {
                "geo:0,0?q=$encoded"
            } else when (chosen) {
                NavigatorApp.GOOGLE_MAPS -> "google.navigation:q=$encoded"
                NavigatorApp.WAZE -> "waze://?q=$encoded&navigate=yes"
                NavigatorApp.NESHAN, NavigatorApp.BALAD, NavigatorApp.AUTO -> "geo:0,0?q=$encoded"
            }
            val (labelFa, labelEn) = when (chosen) {
                NavigatorApp.NESHAN -> "نشان" to "Neshan"
                NavigatorApp.BALAD -> "بلد" to "Balad"
                NavigatorApp.WAZE -> "ویز" to "Waze"
                NavigatorApp.GOOGLE_MAPS -> "گوگل مپس" to "Google Maps"
                NavigatorApp.AUTO -> "مسیریاب" to "Navigation"
            }
            return NavigationPlan(chosen, pkg, uri, labelFa, labelEn)
        }
    }
}
