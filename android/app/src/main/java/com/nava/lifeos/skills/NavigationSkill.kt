package com.nava.lifeos.skills

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.data.NavigatorApp
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Native Intent / Deep-link navigation for Neshan, Balad, Google Maps, and Waze + nearest POI search.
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
        val encoded = Uri.encode(nav.destination)

        val chosen = resolveNavigator(nav.preferredApp ?: context.preferredNavigator)
        val uri = if (nav.isPoiSearch) {
            Uri.parse("geo:0,0?q=$encoded")
        } else when (chosen) {
            NavigatorApp.GOOGLE_MAPS -> Uri.parse("google.navigation:q=$encoded")
            NavigatorApp.WAZE -> Uri.parse("https://waze.com/ul?q=$encoded&navigate=yes")
            NavigatorApp.NESHAN, NavigatorApp.BALAD -> Uri.parse("geo:0,0?q=$encoded")
            NavigatorApp.AUTO -> Uri.parse("geo:0,0?q=$encoded")
        }

        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            chosen.pkg?.let { if (isInstalled(it)) setPackage(it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        var launched = runCatching {
            if (intent.resolveActivity(this.context.packageManager) != null) {
                this.context.startActivity(intent); true
            } else false
        }.getOrDefault(false)

        if (!launched) {
            // Layer 2 fallback: generic geo intent without package restriction
            val fallback = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            launched = runCatching {
                this.context.startActivity(fallback); true
            }.getOrDefault(false)
        }

        if (!launched) {
            val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=$encoded"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            launched = runCatching { this.context.startActivity(web); true }.getOrDefault(false)
        }

        val navLabel = when (chosen) {
            NavigatorApp.NESHAN -> if (isFa) "نشان" else "Neshan"
            NavigatorApp.BALAD -> if (isFa) "بلد" else "Balad"
            NavigatorApp.WAZE -> if (isFa) "ویز" else "Waze"
            NavigatorApp.GOOGLE_MAPS -> if (isFa) "گوگل مپس" else "Google Maps"
            NavigatorApp.AUTO -> if (isFa) "مسیریاب" else "Navigation"
        }

        return SkillResult.SpokenReply(
            replyText = if (launched) {
                if (isFa) "مسیریابی به «${nav.destination}» در $navLabel باز شد." else "Navigating to ${nav.destination} in $navLabel."
            } else {
                if (isFa) "هیچ برنامه مسیریابی روی گوشی پیدا نشد." else "No navigation app found."
            },
            card = if (launched) ActionCardData("navigation", nav.destination, navLabel) else null,
        )
    }

    private fun resolveNavigator(preferred: NavigatorApp): NavigatorApp {
        if (preferred != NavigatorApp.AUTO && preferred.pkg != null && isInstalled(preferred.pkg)) {
            return preferred
        }
        val order = listOf(NavigatorApp.NESHAN, NavigatorApp.BALAD, NavigatorApp.GOOGLE_MAPS, NavigatorApp.WAZE)
        return order.firstOrNull { it.pkg != null && isInstalled(it.pkg) } ?: NavigatorApp.GOOGLE_MAPS
    }

    private fun isInstalled(pkg: String): Boolean = runCatching {
        context.packageManager.getPackageInfo(pkg, PackageManager.GET_META_DATA)
        true
    }.getOrDefault(false)
}
