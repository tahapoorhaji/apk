package com.nava.lifeos.skills

import com.nava.lifeos.core.nlu.ParsedUtterance
import com.nava.lifeos.core.nlu.PersianNormalizer
import com.nava.lifeos.core.nlu.UtteranceIntent
import com.nava.lifeos.core.skills.ActionCardData
import com.nava.lifeos.core.skills.DialogContext
import com.nava.lifeos.core.skills.NavaSkill
import com.nava.lifeos.core.skills.SkillCategory
import com.nava.lifeos.core.skills.SkillResult
import com.nava.lifeos.core.voice.PersianSpeechFormatter
import com.nava.lifeos.data.FinanceDao
import com.nava.lifeos.data.FinanceEntryEntity
import com.nava.lifeos.data.JalaliCalendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DecimalFormat
import javax.inject.Inject

/**
 * Headless Room-backed Persian Finance & Bill Split (دنگ) skill:
 *  - "۲۵۰ هزار تومن خرج ناهار کردم"
 *  - "جمع خرج این ماه چقدر شده؟"
 *  - "دنگ ۴ نفر روی ۱ میلیون و ۲۰۰ هزار تومن چقدره؟"
 */
class FinanceVoiceSkill @Inject constructor(
    private val financeDao: FinanceDao,
) : NavaSkill {
    override val id = "finance_voice"
    override val category = SkillCategory.FINANCE_OTP
    override val priority = 91

    override fun canHandle(parsed: ParsedUtterance, context: DialogContext): Boolean =
        parsed.intent is UtteranceIntent.FinanceLog ||
            parsed.intent is UtteranceIntent.FinanceSummary ||
            parsed.intent is UtteranceIntent.FinanceSplit

    override suspend fun execute(parsed: ParsedUtterance, context: DialogContext): SkillResult {
        val isFa = context.isPersian
        val fmt = DecimalFormat("#,###")
        val nowJ = JalaliCalendar.nowTehran()
        val monthKey = "${nowJ.year}-${"%02d".format(nowJ.month)}"

        return when (val i = parsed.intent) {
            is UtteranceIntent.FinanceLog -> withContext(Dispatchers.IO) {
                financeDao.insert(
                    FinanceEntryEntity(
                        amountToman = i.amountToman,
                        isIncome = i.isIncome,
                        categoryFa = i.categoryFa,
                        note = i.note,
                        jalaliMonthKey = monthKey,
                    ),
                )
                val amtFa = PersianNormalizer.toPersianDigits(fmt.format(i.amountToman))
                val kindFa = if (i.isIncome) "درآمد" else "هزینه"
                val reply = if (isFa) {
                    "$kindFa $amtFa تومان در دسته «${i.categoryFa}» (${i.note}) ثبت شد."
                } else {
                    "Logged ${fmt.format(i.amountToman)} Toman (${i.note})."
                }
                SkillResult.SpokenReply(
                    replyText = reply,
                    spokenText = if (isFa) PersianSpeechFormatter.formatForSpeech(reply) else null,
                    card = ActionCardData("bank", "$kindFa · ${i.categoryFa}", "$amtFa تومان"),
                )
            }
            UtteranceIntent.FinanceSummary -> withContext(Dispatchers.IO) {
                val entries = financeDao.getForMonth(monthKey)
                val expense = entries.filter { !it.isIncome }.sumOf { it.amountToman }
                val income = entries.filter { it.isIncome }.sumOf { it.amountToman }
                val expFa = PersianNormalizer.toPersianDigits(fmt.format(expense))
                val incFa = PersianNormalizer.toPersianDigits(fmt.format(income))
                val reply = if (isFa) {
                    if (entries.isEmpty()) {
                        "این ماه هنوز هزینه‌ای ثبت نکردی."
                    } else {
                        "جمع خرج ${nowJ.monthNameFa}: $expFa تومان${if (income > 0) "؛ درآمد: $incFa تومان" else ""} (${PersianNormalizer.toPersianDigits(entries.size.toString())} مورد)."
                    }
                } else {
                    "This month spent: ${fmt.format(expense)} Toman (income: ${fmt.format(income)})."
                }
                SkillResult.SpokenReply(
                    replyText = reply,
                    spokenText = if (isFa) PersianSpeechFormatter.formatForSpeech(reply) else null,
                    card = ActionCardData("bank", if (isFa) "گزارش ${nowJ.monthNameFa}" else "Monthly Summary", "خرج: $expFa تومان"),
                )
            }
            is UtteranceIntent.FinanceSplit -> {
                val perPerson = i.totalToman / i.peopleCount
                val totalFa = PersianNormalizer.toPersianDigits(fmt.format(i.totalToman))
                val eachFa = PersianNormalizer.toPersianDigits(fmt.format(perPerson))
                val peopleFa = PersianNormalizer.toPersianDigits(i.peopleCount.toString())
                val reply = if (isFa) {
                    "دنگ $peopleFa نفر روی $totalFa تومان میشه نفری $eachFa تومان."
                } else {
                    "${fmt.format(i.totalToman)} split ${i.peopleCount} ways is ${fmt.format(perPerson)} Toman each."
                }
                SkillResult.SpokenReply(
                    replyText = reply,
                    spokenText = if (isFa) PersianSpeechFormatter.formatForSpeech(reply) else null,
                    card = ActionCardData("math", if (isFa) "تقسیم دنگ ($peopleFa نفر)" else "Bill Split", "نفری $eachFa تومان"),
                )
            }
            else -> SkillResult.NotHandled()
        }
    }
}
