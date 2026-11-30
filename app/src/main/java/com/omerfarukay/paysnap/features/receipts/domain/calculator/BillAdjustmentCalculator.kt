package com.omerfarukay.paysnap.features.receipts.domain.calculator

import java.math.BigInteger

/**
 * Stateless adjustments over original B allocations. Each call applies at most one discount
 * and one tip; results cannot be fed back as inputs. Recalculation never accumulates charges.
 * Negative product/discount lines remain rejected by SplitLineItem, avoiding double counting.
 *
 * Percentages use basis points and HALF_UP at the global adjustment level. Exact integer
 * intermediates avoid overflow before division; all stored/returned money remains Long kurus.
 * Proportional allocation uses largest remainders, ties resolved by participant order then
 * the unassigned bucket. This reconciles rounded shares to the global adjustment exactly.
 *
 * In EQUAL mode the unassigned portion is first reserved proportionally; ONLY the personal
 * pool is split equally. Equal discounts are capped at each person's eligible gross share,
 * redistributing any excess among remaining eligible people. Equal tips include zero-share
 * participants. A positive fixed tip on a zero eligible base is rejected, even in EQUAL mode.
 *
 * IllegalArgumentException denotes invalid policy/base; ArithmeticException denotes a result
 * outside Long range. Neither failure modifies the original assignment state.
 */
object BillAdjustmentCalculator {
    fun calculate(
        state: ItemAssignmentState,
        discount: DiscountPolicy = DiscountPolicy(),
        tip: TipPolicy = TipPolicy()
    ): FinancialSplitSummary = calculateOriginalShares(
        state.personShares, state.unassignedTotalKurus, discount, tip
    )

    /** Uses the existing equal-split API and its validation without fabricating product lines. */
    fun calculateEqualSplit(
        totalKurus: Long,
        participants: List<SplitParticipant>,
        discount: DiscountPolicy = DiscountPolicy(),
        tip: TipPolicy = TipPolicy()
    ): FinancialSplitSummary = calculateOriginalShares(
        BillSplitCalculator.splitEqually(totalKurus, participants), 0L, discount, tip
    )

    private fun calculateOriginalShares(
        shares: List<PersonShare>,
        unassigned: Long,
        discount: DiscountPolicy,
        tip: TipPolicy
    ): FinancialSplitSummary {
        require(discount.adjustment == null || discount.adjustment.id != tip.adjustment?.id) {
            "An adjustment ID cannot be applied twice in the same calculation."
        }
        val percentage = discount.adjustment as? BillAdjustment.Percentage
        require(percentage == null || percentage.basisPoints <= 10_000) { "Discount must not exceed 100%." }

        val gross = shares.map { it.amountKurus } + unassigned
        val participants = shares.map { it.participant }
        val grossTotal = checkedSum(gross)
        val discountWeights = eligibleWeights(gross, discount.base)
        val discountBase = checkedSum(discountWeights)
        val discountTotal = adjustmentAmount(discount.adjustment, discountBase)
        require(discountTotal <= discountBase) { "Discount exceeds its eligible base." }
        val discounts = distribute(discountTotal, discountWeights, discount.distribution, participants, capped = true)
        val afterDiscount = gross.indices.map { gross[it] - discounts[it] }

        val tipSource = if (tip.calculationBase == TipCalculationBase.AFTER_DISCOUNT) afterDiscount else gross
        val tipWeights = eligibleWeights(tipSource, tip.base)
        val tipBase = checkedSum(tipWeights)
        val tipTotal = adjustmentAmount(tip.adjustment, tipBase)
        require(tipTotal == 0L || tipBase > 0L) { "A positive tip requires a positive eligible base." }
        val totals = FinancialAmounts(grossTotal, discountTotal, tipTotal)
        val tips = distribute(tipTotal, tipWeights, tip.distribution, participants, capped = false)

        fun amounts(index: Int) = FinancialAmounts(gross[index], discounts[index], tips[index])
        return FinancialSplitSummary(
            shares.mapIndexed { index, share -> AdjustedPersonShare(share.participant, amounts(index)) },
            amounts(gross.lastIndex), totals, discount, tip
        )
    }

    private fun eligibleWeights(gross: List<Long>, base: AdjustmentBase): List<Long> =
        if (base == AdjustmentBase.ALL_PRODUCT_LINES) gross else gross.dropLast(1) + 0L

    private fun adjustmentAmount(adjustment: BillAdjustment?, base: Long): Long = when (adjustment) {
        null -> 0L
        is BillAdjustment.Fixed -> adjustment.amountKurus
        is BillAdjustment.Percentage -> {
            val product = BigInteger.valueOf(base).multiply(BigInteger.valueOf(adjustment.basisPoints.toLong()))
            val parts = product.divideAndRemainder(BigInteger.valueOf(10_000L))
            val rounded = if (parts[1] >= BigInteger.valueOf(5_000L)) parts[0] + BigInteger.ONE else parts[0]
            rounded.toLongExactCompat()
        }
    }

    private fun distribute(
        amount: Long,
        weights: List<Long>,
        distribution: AdjustmentDistribution,
        participants: List<SplitParticipant>,
        capped: Boolean
    ): List<Long> {
        if (distribution == AdjustmentDistribution.PROPORTIONAL) return proportional(amount, weights)
        val personalWeights = weights.dropLast(1)
        val reserved = proportional(amount, listOf(checkedSum(personalWeights), weights.last()))
        val personalAmount = reserved[0]
        val personal = if (capped) cappedEqual(personalAmount, personalWeights) else {
            if (personalAmount == 0L) List(personalWeights.size) { 0L } else {
                BillSplitCalculator.splitEqually(personalAmount, participants).map { it.amountKurus }
            }
        }
        return personal + reserved[1]
    }

    /** Exact quotas with no multiplication overflow; no loop over money or individual kurus. */
    private fun proportional(amount: Long, weights: List<Long>): List<Long> {
        if (amount == 0L) return List(weights.size) { 0L }
        val base = checkedSum(weights)
        require(base > 0L) { "A positive adjustment requires a positive distribution base." }
        val denominator = BigInteger.valueOf(base)
        val quotas = weights.map { weight ->
            BigInteger.valueOf(amount).multiply(BigInteger.valueOf(weight)).divideAndRemainder(denominator)
        }
        val result = quotas.map { it[0].toLongExactCompat() }.toMutableList()
        val remaining = amount - checkedSum(result)
        val ranked = weights.indices.sortedWith(
            compareByDescending<Int> { quotas[it][1] }.thenBy { it }
        )
        for (index in ranked.take(Math.toIntExact(remaining))) {
            result[index] = Math.addExact(result[index], 1L)
        }
        return result
    }

    private fun cappedEqual(amount: Long, capacities: List<Long>): List<Long> {
        val result = MutableList(capacities.size) { 0L }
        var remaining = amount
        while (remaining > 0L) {
            val active = capacities.indices.filter { result[it] < capacities[it] }
            require(active.isNotEmpty()) { "Discount exceeds participants' eligible shares." }
            val base = remaining / active.size.toLong()
            val extra = remaining % active.size.toLong()
            for ((order, index) in active.withIndex()) {
                val proposed = base + if (order.toLong() < extra) 1L else 0L
                val allocated = minOf(proposed, capacities[index] - result[index])
                result[index] = Math.addExact(result[index], allocated)
                remaining -= allocated
            }
        }
        return result
    }

    private fun checkedSum(values: List<Long>): Long = values.fold(0L, Math::addExact)

    private fun BigInteger.toLongExactCompat(): Long {
        if (bitLength() > 63) throw ArithmeticException("BigInteger out of long range")
        return toLong()
    }
}
