package com.nava.lifeos.skills

import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nova.lifeos.NovaAccessibilityService
import org.json.JSONArray
import javax.inject.Inject

/**
 * Optional, pluggable Layer 3 Accessibility skill.
 * Fixes the prior read_screen field mismatch (Java emits "t"/"d", NOT "text"/"desc"!).
 * Invoked ONLY when user explicitly enables Accessibility and no official Intent exists.
 */
class MacroAccessibilitySkill @Inject constructor() : NavaSkill {
    override val id = "accessibility_macro"
    override val category = SkillCategory.ACCESSIBILITY
    override val priority = 40

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.AccessibilityAction

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val action = parsed.intent as? UtteranceIntent.AccessibilityAction ?: return SkillResult.NotHandled()
        val isFa = context.isPersian
        if (!NovaAccessibilityService.isServiceConnected()) {
            return SkillResult.SpokenReply(
                replyText = if (isFa) {
                    "این قابلیت نیاز به فعال‌سازی اختیاری سرویس دسترسی‌پذیری در تنظیمات دارد."
                } else {
                    "Enable the optional Accessibility helper in Settings to use this action."
                },
            )
        }
        if (action.kind == "read_screen") {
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
            return SkillResult.SpokenReply(
                replyText = snippet.ifBlank {
                    if (isFa) "متنی روی صفحه فعلی پیدا نشد." else "No readable text found on screen."
                },
            )
        }
        val ok = NovaAccessibilityService.performGlobal(action.kind)
        return SkillResult.SpokenReply(
            replyText = if (ok) {
                if (isFa) "انجام شد." else "Done."
            } else {
                if (isFa) "اجرای این دستور روی صفحه فعلی ممکن نشد." else "Couldn't perform that action."
            },
        )
    }
}
