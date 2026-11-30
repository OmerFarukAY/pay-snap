package com.omerfarukay.paysnap.features.receipts.domain.calculator

/** Checked whole-kurus amounts, also used for the separate unassigned bucket. */
@ConsistentCopyVisibility
data class FinancialAmounts internal constructor(
    val grossKurus: Long,
    val discountKurus: Long,
    val tipKurus: Long
) {
    init {
        require(grossKurus >= 0L && discountKurus >= 0L && tipKurus >= 0L) { "Amounts must not be negative." }
        require(discountKurus <= grossKurus) { "Discount exceeds the eligible share." }
    }

    val afterDiscountKurus: Long = grossKurus - discountKurus
    val netKurus: Long = Math.addExact(afterDiscountKurus, tipKurus)
}

@ConsistentCopyVisibility
data class AdjustedPersonShare internal constructor(
    val participant: SplitParticipant,
    val amounts: FinancialAmounts
)

/** A calculation result, deliberately not an input to the adjustment calculator. */
class FinancialSplitSummary internal constructor(
    personShares: List<AdjustedPersonShare>,
    val unassigned: FinancialAmounts,
    val totals: FinancialAmounts,
    val discountPolicy: DiscountPolicy,
    val tipPolicy: TipPolicy
) {
    private val shareSnapshot = personShares.toList()
    val personShares: List<AdjustedPersonShare>
        get() = shareSnapshot.toList()
}
