package com.omerfarukay.paysnap.features.receipts.domain.calculator

/** Only B's product/share totals are eligible. Neither option reads a detected receipt total. */
enum class AdjustmentBase {
    ALL_PRODUCT_LINES,
    ASSIGNED_PRODUCT_LINES
}

enum class AdjustmentDistribution { PROPORTIONAL, EQUAL }
enum class TipCalculationBase { AFTER_DISCOUNT, BEFORE_DISCOUNT }

data class DiscountPolicy(
    val adjustment: BillAdjustment? = null,
    val distribution: AdjustmentDistribution = AdjustmentDistribution.PROPORTIONAL,
    val base: AdjustmentBase = AdjustmentBase.ALL_PRODUCT_LINES
)

data class TipPolicy(
    val adjustment: BillAdjustment? = null,
    val distribution: AdjustmentDistribution = AdjustmentDistribution.PROPORTIONAL,
    val base: AdjustmentBase = AdjustmentBase.ALL_PRODUCT_LINES,
    val calculationBase: TipCalculationBase = TipCalculationBase.AFTER_DISCOUNT
)
