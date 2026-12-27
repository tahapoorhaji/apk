package com.nava.lifeos.skills

import android.content.Context
import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nova.lifeos.NovaAccessibilityService
import com.nova.lifeos.NovaUiMacroEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import javax.inject.Inject

/**
 * Optional, pluggable Layer 3 Accessibility & UI Macro skill wiring NovaUiMacroEngine.java
 * (ChatGPT, Duolingo, Files, Gallery) + scroll, lock, screenshot, back, and read_screen.
 */
class MacroAccessibilitySkill @Inject constructor(
    @ApplicationContext private val context: Context,
) : NavaSkill {
    override val id = "accessibility_macro"
    override val category = SkillCategory.ACCESSIBILITY
    override val priority = 40

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.AccessibilityAction || parsed.intent is UtteranceIntent.UiMacro

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val isFa = context.isPersian
        if (parsed.intent is UtteranceIntent.UiMacro) {
            val macro = parsed.intent
            val res = NovaUiMacroEngine.launchMacro(this.context, macro.macroName, macro.query)
            return SkillResult.SpokenReply(
                replyText = if (res.ok) res.message else {
                    if (res.needsAccessibility) {
                        if (isFa) "برای اجرای خودکار در ${macro.macroName}، دسترسی‌پذیری نوا را در تنظیمات فعال کن." else "Enable optional Accessibility in Settings for macros."
                    } else res.message
                },
            )
        }

        val action = parsed.intent as? UtteranceIntent.AccessibilityAction ?: return SkillResult.NotHandled()
        if (!NovaAccessibilityService.isServiceConnected()) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) {
                    "این قابلیت نیاز به فعال‌سازی اختیاری سرویس دسترسی‌پذیری در تنظیمات دارد."
                } else {
                    "Enable the optional Accessibility helper in Settings to use this action."
                },
            )
        }
        return when (action.kind) {
            "read_screen" -> {
                val raw = NovaAccessibilityService.dumpScreenTreeJson()
                val snippet = runCatching {
                    val arr = JSONArray(raw)
                    val sb = StringBuilder()
                    for (i in 0 until arr.length().coerceAtMost(25)) {
                        val obj = arr.getJSONObject(i)
                        val t = obj.optString("t").ifBlank { obj.optString("d") }
                        if (t.isNotBlank()) {
                            if (sb.isNotEmpty()) sb.append("، ")
                            sb.append(t)
                        }
                    }
                    sb.toString().take(320)
                }.getOrDefault("")
                SkillResult.SpokenReply(
                    replyText = snippet.ifBlank {
                        if (isFa) "متنی روی صفحه فعلی پیدا نشد." else "No readable text found on screen."
                    },
                )
            }
            "scroll_down" -> {
                val ok = NovaAccessibilityService.scrollScreen(true)
                SkillResult.SpokenReply(if (ok) { if (isFa) "اسکرول پایین انجام شد." else "Scrolled down." } else { if (isFa) "اسکرول ممکن نشد." else "Could not scroll." })
            }
            "scroll_up" -> {
                val ok = NovaAccessibilityService.scrollScreen(false)
                SkillResult.SpokenReply(if (ok) { if (isFa) "اسکرول بالا انجام شد." else "Scrolled up." } else { if (isFa) "اسکرول ممکن نشد." else "Could not scroll." })
            }
            else -> {
                val ok = NovaAccessibilityService.performGlobal(action.kind)
                SkillResult.SpokenReply(
                    replyText = if (ok) {
                        if (isFa) "انجام شد." else "Done."
                    } else {
                        if (isFa) "اجرای این دستور روی صفحه فعلی ممکن نشد." else "Couldn't perform that action."
                    },
                )
            }
        }
    }
}
