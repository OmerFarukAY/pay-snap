package com.example.paysnap.ui.split.adjustments

import com.example.paysnap.domain.calculator.*
import com.example.paysnap.ui.split.TurkishMoney

/** Fixed TL inputs only. The domain owns policy order, rounding and distribution. */
data class BillAdjustmentUiState(val discountInput: String = "", val tipInput: String = "") {
    fun discountError(): String? = inputError(discountInput)
    fun tipError(): String? = inputError(tipInput)

    internal fun calculate(original: ItemAssignmentState): FinancialSplitSummary {
        require(original.unassignedItems.isEmpty()) { "Önce tüm ürün ve adetleri dağıt." }
        val discount = amount(discountInput)
        val tip = amount(tipInput)
        val summary = try {
            BillAdjustmentCalculator.calculate(original,
                DiscountPolicy(BillAdjustment.Fixed("ui-discount", discount)),
                TipPolicy(BillAdjustment.Fixed("ui-tip", tip)))
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException(when (error.message) {
                "Discount exceeds its eligible base." -> "İndirim ürünler ara toplamını aşamaz."
                "A positive tip requires a positive eligible base." -> "İndirim sonrası toplam sıfırken pozitif bahşiş eklenemez."
                else -> "İndirim ve bahşiş tutarlarını kontrol et."
            })
        }
        check(summary.personShares.map { it.participant } == original.personShares.map { it.participant })
        check(summary.personShares.map { it.amounts.grossKurus } == original.personShares.map { it.amountKurus })
        check(summary.unassigned.grossKurus == 0L && summary.unassigned.discountKurus == 0L && summary.unassigned.tipKurus == 0L)
        fun sum(value: (FinancialAmounts) -> Long) = summary.personShares.fold(0L) { total, row -> Math.addExact(total, value(row.amounts)) }
        check(sum { it.grossKurus } == summary.totals.grossKurus)
        check(sum { it.discountKurus } == summary.totals.discountKurus)
        check(sum { it.tipKurus } == summary.totals.tipKurus)
        check(sum { it.netKurus } == summary.totals.netKurus)
        check(summary.totals.netKurus == Math.addExact(summary.totals.grossKurus - summary.totals.discountKurus, summary.totals.tipKurus))
        return summary
    }

    internal fun validation(original: ItemAssignmentState): String? {
        discountError()?.let { return "İndirim: $it" }
        tipError()?.let { return "Bahşiş: $it" }
        return try { calculate(original); null }
        catch (error: IllegalArgumentException) { error.message ?: "Tutarları kontrol et." }
        catch (_: ArithmeticException) { "Nihai tutar güvenli para sınırını aşıyor." }
        catch (_: IllegalStateException) { "Finansal toplamlar doğrulanamadı." }
    }

    private fun amount(text: String): Long = if (text.isEmpty()) 0L else TurkishMoney.parse(text)
    private fun inputError(text: String): String? = if (text.isEmpty()) null else TurkishMoney.error(text)
}
