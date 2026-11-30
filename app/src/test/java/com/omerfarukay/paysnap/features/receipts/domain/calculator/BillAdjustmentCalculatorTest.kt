package com.omerfarukay.paysnap.features.receipts.domain.calculator

import java.math.BigDecimal
import java.math.RoundingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BillAdjustmentCalculatorTest {
    @Test fun fixedDiscountReducesGross() {
        val result = calculate(90_000L, discount = fixedDiscount(10_000L))
        assertEquals(80_000L, result.totals.netKurus)
    }

    @Test fun percentageDiscountUsesBasisPoints() {
        assertEquals(81_000L, calculate(90_000L, discount = percentDiscount(1_000)).totals.netKurus)
    }

    @Test fun zeroDiscountPreservesGross() {
        assertEquals(900L, calculate(900L, discount = fixedDiscount(0L)).totals.netKurus)
    }

    @Test fun fullPercentageDiscountProducesZeroNet() {
        assertEquals(0L, calculate(900L, discount = percentDiscount(10_000)).totals.netKurus)
    }

    @Test fun percentageDiscountAbove100IsRejectedEvenOnZeroBase() {
        invalid { calculate(0L, discount = percentDiscount(10_001)) }
    }

    @Test fun fixedDiscountAboveEligibleGrossIsRejected() {
        invalid { calculate(99L, discount = fixedDiscount(100L)) }
    }

    @Test fun negativeDiscountIsRejected() {
        invalid { fixedDiscount(-1L) }
    }

    @Test fun fixedTipIsAddedOnce() {
        assertEquals(99_000L, calculate(90_000L, tip = fixedTip(9_000L)).totals.netKurus)
    }

    @Test fun percentageTipUsesBasisPoints() {
        assertEquals(99_000L, calculate(90_000L, tip = percentTip(1_000)).totals.netKurus)
    }

    @Test fun zeroTipPreservesNet() {
        assertEquals(100L, calculate(100L, tip = fixedTip(0L)).totals.netKurus)
    }

    @Test fun negativeTipIsRejected() {
        invalid { fixedTip(-1L) }
    }

    @Test fun discountAndFixedTipWorkTogether() {
        assertEquals(85_000L, calculate(90_000L, discount = fixedDiscount(10_000L), tip = fixedTip(5_000L)).totals.netKurus)
    }

    @Test fun defaultPercentageTipUsesAfterDiscountBase() {
        val result = calculate(90_000L, discount = percentDiscount(1_000), tip = percentTip(1_000))
        assertEquals(8_100L, result.totals.tipKurus)
        assertEquals(89_100L, result.totals.netKurus)
    }

    @Test fun beforeDiscountTipBaseRequiresExplicitSelection() {
        val tip = percentTip(1_000).copy(calculationBase = TipCalculationBase.BEFORE_DISCOUNT)
        assertEquals(9_000L, calculate(90_000L, discount = fixedDiscount(9_000L), tip = tip).totals.tipKurus)
    }

    @Test fun equalDiscountUsesEqualPersonalPool() {
        val result = calculate(60_000L, 30_000L, discount = fixedDiscount(9_000L, AdjustmentDistribution.EQUAL))
        assertEquals(listOf(4_500L, 4_500L), discounts(result))
    }

    @Test fun proportionalDiscountFollowsOriginalShares() {
        val result = calculate(60_000L, 30_000L, discount = fixedDiscount(9_000L))
        assertEquals(listOf(6_000L, 3_000L), discounts(result))
        assertEquals(listOf(54_000L, 27_000L), nets(result))
    }

    @Test fun equalTipUsesAllParticipants() {
        assertEquals(listOf(4_500L, 4_500L), tips(calculate(60_000L, 30_000L, tip = fixedTip(9_000L, AdjustmentDistribution.EQUAL))))
    }

    @Test fun proportionalTipFollowsEligibleShares() {
        assertEquals(listOf(6_000L, 3_000L), tips(calculate(60_000L, 30_000L, tip = fixedTip(9_000L))))
    }

    @Test fun indivisibleKurusGoToFirstParticipantOnTie() {
        val result = calculate(1L, 1L, 1L, discount = fixedDiscount(1L),
            tip = fixedTip(1L).copy(calculationBase = TipCalculationBase.BEFORE_DISCOUNT))
        assertEquals(listOf(1L, 0L, 0L), discounts(result))
        assertEquals(listOf(1L, 0L, 0L), tips(result))
    }

    @Test fun largestRemainderWinsBeforeParticipantOrder() {
        assertEquals(listOf(0L, 1L), discounts(calculate(1L, 2L, discount = fixedDiscount(1L))))
    }

    @Test fun singlePersonReceivesWholeAdjustment() {
        assertEquals(listOf(95L), nets(calculate(100L, discount = fixedDiscount(10L), tip = fixedTip(5L))))
    }

    @Test fun zeroParticipantsKeepAllMoneyInUnassignedBucket() {
        val result = calculate(unassigned = 1_000L, discount = fixedDiscount(100L), tip = percentTip(1_000))
        assertTrue(result.personShares.isEmpty())
        assertEquals(FinancialAmounts(1_000L, 100L, 90L), result.unassigned)
        assertInvariants(result)
    }

    @Test fun partiallyUnassignedProductsRetainDiscountAndTip() {
        val result = calculate(70_000L, unassigned = 30_000L,
            discount = fixedDiscount(10_000L), tip = percentTip(1_000))
        assertEquals(FinancialAmounts(30_000L, 3_000L, 2_700L), result.unassigned)
        assertEquals(listOf(69_300L), nets(result))
        assertEquals(99_000L, result.totals.netKurus)
        assertInvariants(result)
    }

    @Test fun partialQuantityStateIntegratesWithoutChangingAllocation() {
        val original = ItemAssignmentState(listOf(SplitParticipant("a")), listOf(SplitLineItem("x", "X", 20_000L, 4)))
        val state = ItemAssignmentCalculator.setAssignedQuantity(original, "x", "a", 2)
        val result = BillAdjustmentCalculator.calculate(state, fixedDiscount(2_000L))
        assertEquals(FinancialAmounts(10_000L, 1_000L, 0L), result.unassigned)
        assertEquals(2, state.lineDistributions.single().unassignedQuantity)
        assertEquals(20_000L, state.totalKurus)
        assertInvariants(result)
    }

    @Test fun mixedSharedAndWholeAssignmentsIntegrate() {
        val people = listOf(SplitParticipant("a"), SplitParticipant("b"))
        val initial = ItemAssignmentState(people, listOf(SplitLineItem("x", "X", 100L), SplitLineItem("y", "Y", 100L)))
        val state = ItemAssignmentCalculator.assign(ItemAssignmentCalculator.shareEqually(initial, "x", listOf("a", "b")), "y", "b")
        val result = BillAdjustmentCalculator.calculate(state, percentDiscount(1_000))
        assertEquals(listOf(5L, 15L), discounts(result))
        assertEquals(listOf(45L, 135L), nets(result))
    }

    @Test fun assignedOnlyDiscountLeavesUnassignedUntouched() {
        val discount = fixedDiscount(70L).copy(base = AdjustmentBase.ASSIGNED_PRODUCT_LINES)
        val result = calculate(700L, unassigned = 300L, discount = discount)
        assertEquals(0L, result.unassigned.discountKurus)
        assertEquals(listOf(70L), discounts(result))
    }

    @Test fun assignedOnlyTipLeavesUnassignedUntouched() {
        val tip = percentTip(1_000).copy(base = AdjustmentBase.ASSIGNED_PRODUCT_LINES)
        val result = calculate(700L, unassigned = 300L, tip = tip)
        assertEquals(70L, result.totals.tipKurus)
        assertEquals(0L, result.unassigned.tipKurus)
    }

    @Test fun assignedOnlyDiscountCannotSpendUnassignedBase() {
        invalid { calculate(100L, unassigned = 900L, discount = fixedDiscount(101L).copy(base = AdjustmentBase.ASSIGNED_PRODUCT_LINES)) }
    }

    @Test fun equalDiscountReservesUnassignedProportionalPortion() {
        val result = calculate(600L, 300L, unassigned = 100L,
            discount = fixedDiscount(100L, AdjustmentDistribution.EQUAL))
        assertEquals(listOf(45L, 45L), discounts(result))
        assertEquals(10L, result.unassigned.discountKurus)
        assertInvariants(result)
    }

    @Test fun equalTipNeverLoadsUnassignedPortionOntoPeople() {
        val result = calculate(600L, 300L, unassigned = 100L, tip = fixedTip(100L, AdjustmentDistribution.EQUAL))
        assertEquals(listOf(45L, 45L), tips(result))
        assertEquals(10L, result.unassigned.tipKurus)
    }

    @Test fun equalDiscountRespectsEachPersonsCapacity() {
        val result = calculate(1L, 99L, discount = fixedDiscount(50L, AdjustmentDistribution.EQUAL))
        assertEquals(listOf(1L, 49L), discounts(result))
        assertEquals(listOf(0L, 50L), nets(result))
    }

    @Test fun equalDiscountSkipsZeroCapacityPeople() {
        assertEquals(listOf(0L, 1L, 0L), discounts(calculate(0L, 100L, 100L,
            discount = fixedDiscount(1L, AdjustmentDistribution.EQUAL))))
    }

    @Test fun equalTipIncludesZeroShareParticipantsByPolicy() {
        assertEquals(listOf(1L, 1L, 1L), tips(calculate(0L, 100L, 100L,
            tip = fixedTip(3L, AdjustmentDistribution.EQUAL))))
    }

    @Test fun longMaxWithoutAdjustmentsIsValid() {
        assertEquals(Long.MAX_VALUE, calculate(Long.MAX_VALUE).totals.netKurus)
    }

    @Test fun longMaxPercentageUsesExactIntermediateAndHalfUp() {
        val result = calculate(Long.MAX_VALUE, discount = percentDiscount(5_000))
        assertEquals(4_611_686_018_427_387_904L, result.totals.discountKurus)
        assertEquals(4_611_686_018_427_387_903L, result.totals.netKurus)
    }

    @Test fun longMaxProportionalMultiplicationDoesNotOverflow() {
        val result = calculate(Long.MAX_VALUE - 1L, 1L, discount = fixedDiscount(Long.MAX_VALUE - 1L))
        assertEquals(Long.MAX_VALUE - 1L, result.totals.discountKurus)
        assertInvariants(result)
    }

    @Test fun equalDiscountAtLongMaxRespectsSmallAndLargeCapacities() {
        val result = calculate(1L, Long.MAX_VALUE - 1L,
            discount = fixedDiscount(Long.MAX_VALUE, AdjustmentDistribution.EQUAL))
        assertEquals(listOf(1L, Long.MAX_VALUE - 1L), discounts(result))
        assertEquals(0L, result.totals.netKurus)
        assertInvariants(result)
    }

    @Test fun payableTotalOverflowIsRejected() {
        assertThrows(ArithmeticException::class.java) { calculate(Long.MAX_VALUE, tip = fixedTip(1L)) }
    }

    @Test fun discountCreatesHeadroomBeforeAddingTip() {
        assertEquals(Long.MAX_VALUE, calculate(Long.MAX_VALUE, discount = fixedDiscount(1L), tip = fixedTip(1L)).totals.netKurus)
    }

    @Test fun veryLargeTipPercentageIsNotSilentlyClamped() {
        assertEquals(214_748L, calculate(1L, tip = percentTip(Int.MAX_VALUE)).totals.tipKurus)
    }

    @Test fun percentageResultOutsideLongIsRejected() {
        assertThrows(ArithmeticException::class.java) { calculate(Long.MAX_VALUE, tip = percentTip(Int.MAX_VALUE)) }
    }

    @Test fun repeatedCalculationDoesNotApplyDiscountAgain() {
        val original = state(600L, 300L)
        val discount = fixedDiscount(90L)
        val first = BillAdjustmentCalculator.calculate(original, discount)
        repeat(10) { assertEquivalent(first, BillAdjustmentCalculator.calculate(original, discount)) }
        assertEquals(900L, original.totalKurus)
        assertEquals(listOf(540L, 270L), nets(first))
    }

    @Test fun repeatedCalculationDoesNotAddTipAgain() {
        val original = state(100L)
        val tip = fixedTip(10L)
        repeat(10) { assertEquals(110L, BillAdjustmentCalculator.calculate(original, tip = tip).totals.netKurus) }
    }

    @Test fun failedCalculationPreservesStateAndPreviousSummary() {
        val original = state(100L)
        val valid = BillAdjustmentCalculator.calculate(original, fixedDiscount(10L))
        invalid { BillAdjustmentCalculator.calculate(original, fixedDiscount(101L)) }
        assertEquals(100L, original.totalKurus)
        assertEquals(90L, valid.totals.netKurus)
        assertEquivalent(valid, BillAdjustmentCalculator.calculate(original, fixedDiscount(10L)))
    }

    @Test fun emptyProductsGiveZeroSummary() {
        val result = BillAdjustmentCalculator.calculate(ItemAssignmentState(emptyList(), emptyList()))
        assertEquals(FinancialAmounts(0L, 0L, 0L), result.totals)
        assertInvariants(result)
    }

    @Test fun duplicatePeopleAreRejectedAtSource() {
        val person = SplitParticipant("duplicate")
        invalid { BillAdjustmentCalculator.calculateEqualSplit(100L, listOf(person, person)) }
    }

    @Test fun largeParticipantCountPreservesAllTotals() {
        val people = List(1_001) { SplitParticipant("person-$it") }
        val result = BillAdjustmentCalculator.calculateEqualSplit(10_001L, people, fixedDiscount(101L), fixedTip(99L, AdjustmentDistribution.EQUAL))
        assertEquals(1_001, result.personShares.size)
        assertEquals(9_999L, result.totals.netKurus)
        assertInvariants(result)
    }

    @Test fun percentageRoundingAtHalfKurusBoundary() {
        assertEquals(0L, calculate(1L, discount = percentDiscount(4_999)).totals.discountKurus)
        assertEquals(1L, calculate(1L, discount = percentDiscount(5_000)).totals.discountKurus)
        assertEquals(0L, calculate(1L, tip = percentTip(4_999)).totals.tipKurus)
        assertEquals(1L, calculate(1L, tip = percentTip(5_000)).totals.tipKurus)
    }

    @Test fun percentageRoundingMatchesIndependentDecimalOracle() {
        for (gross in listOf(0L, 1L, 19L, 100L, 9_999L, Long.MAX_VALUE)) {
            for (bp in listOf(0, 1, 99, 1_000, 3_333, 5_000, 9_999, 10_000)) {
                val expected = BigDecimal.valueOf(gross).multiply(BigDecimal.valueOf(bp.toLong()))
                    .divide(BigDecimal.valueOf(10_000L), 0, RoundingMode.HALF_UP).longValueExact()
                assertEquals(expected, calculate(gross, discount = percentDiscount(bp)).totals.discountKurus)
            }
        }
    }

    @Test fun oldAssignmentApiRemainsUsableAfterCalculation() {
        val original = state(100L, 200L)
        BillAdjustmentCalculator.calculate(original, fixedDiscount(30L))
        val moved = ItemAssignmentCalculator.assign(original, "item-0", "person-1")
        assertEquals(listOf(0L, 300L), moved.personShares.map { it.amountKurus })
        assertEquals(listOf(100L, 200L), original.personShares.map { it.amountKurus })
    }

    @Test fun negativeGrossIsRejected() {
        invalid { BillAdjustmentCalculator.calculateEqualSplit(-1L, listOf(SplitParticipant("a"))) }
    }

    @Test fun negativePercentageIsRejectedForEitherAdjustment() {
        invalid { percentDiscount(-1) }
        invalid { percentTip(-1) }
    }

    @Test fun blankAdjustmentIdIsRejected() {
        invalid { BillAdjustment.Fixed(" ", 1L) }
        invalid { BillAdjustment.Percentage("", 1) }
    }

    @Test fun sameAdjustmentIdCannotBeAppliedAsDiscountAndTip() {
        invalid { calculate(100L, discount = DiscountPolicy(BillAdjustment.Fixed("same", 1L)), tip = TipPolicy(BillAdjustment.Percentage("same", 100))) }
    }

    @Test fun positiveFixedTipOnZeroBaseIsRejected() {
        invalid { calculate(0L, tip = fixedTip(1L)) }
        invalid { calculate(0L, tip = fixedTip(1L, AdjustmentDistribution.EQUAL)) }
    }

    @Test fun fullDiscountThenPercentageTipProducesZeroTip() {
        assertEquals(0L, calculate(100L, discount = percentDiscount(10_000), tip = percentTip(1_000)).totals.netKurus)
    }

    @Test fun zeroParticipantsEqualSplitRemainsInvalid() {
        invalid { BillAdjustmentCalculator.calculateEqualSplit(0L, emptyList()) }
    }

    @Test fun equalPolicyWithOnlyUnassignedMoneyDoesNotNeedPeople() {
        val result = calculate(unassigned = 100L, discount = fixedDiscount(10L, AdjustmentDistribution.EQUAL), tip = fixedTip(9L, AdjustmentDistribution.EQUAL))
        assertEquals(FinancialAmounts(100L, 10L, 9L), result.unassigned)
        assertInvariants(result)
    }

    @Test fun negativeDiscountProductCannotBeCountedAlongsideAdjustment() {
        invalid { SplitLineItem("discount-row", "Discount", -10L) }
    }

    @Test fun returnedPersonListCannotMutateSummary() {
        val result = calculate(100L, 100L, 100L)
        (result.personShares as MutableList).clear()
        assertEquals(3, result.personShares.size)
        assertInvariants(result)
    }

    @Test fun invariantMatrixIncludesUnassignedAndCappedEqualDiscounts() {
        for (gross in listOf(listOf(0L, 0L), listOf(1L, 2L), listOf(100L, 7L), listOf(60_000L, 30_000L))) {
            for (open in listOf(0L, 1L, 30_000L)) {
                val source = state(*gross.toLongArray(), unassigned = open)
                for (mode in AdjustmentDistribution.entries) {
                    for (amount in listOf(0L, source.totalKurus / 2L, source.totalKurus)) {
                        val result = BillAdjustmentCalculator.calculate(source, fixedDiscount(amount, mode), percentTip(2_500).copy(distribution = mode))
                        assertInvariants(result)
                        assertEquivalent(result, BillAdjustmentCalculator.calculate(source, fixedDiscount(amount, mode), percentTip(2_500).copy(distribution = mode)))
                    }
                }
            }
        }
    }

    private fun state(vararg gross: Long, unassigned: Long = 0L): ItemAssignmentState {
        val people = gross.indices.map { SplitParticipant("person-$it") }
        val items = gross.mapIndexed { index, amount -> SplitLineItem("item-$index", "Product", amount) } +
            SplitLineItem("unassigned", "Unassigned", unassigned)
        return ItemAssignmentState(people, items, gross.indices.associate { "item-$it" to "person-$it" })
    }

    private fun calculate(
        vararg gross: Long,
        unassigned: Long = 0L,
        discount: DiscountPolicy = DiscountPolicy(),
        tip: TipPolicy = TipPolicy()
    ) = BillAdjustmentCalculator.calculate(state(*gross, unassigned = unassigned), discount, tip)

    private fun fixedDiscount(value: Long, mode: AdjustmentDistribution = AdjustmentDistribution.PROPORTIONAL) =
        DiscountPolicy(BillAdjustment.Fixed("discount", value), mode)
    private fun percentDiscount(bp: Int) = DiscountPolicy(BillAdjustment.Percentage("discount", bp))
    private fun fixedTip(value: Long, mode: AdjustmentDistribution = AdjustmentDistribution.PROPORTIONAL) =
        TipPolicy(BillAdjustment.Fixed("tip", value), mode)
    private fun percentTip(bp: Int) = TipPolicy(BillAdjustment.Percentage("tip", bp))
    private fun discounts(result: FinancialSplitSummary) = result.personShares.map { it.amounts.discountKurus }
    private fun tips(result: FinancialSplitSummary) = result.personShares.map { it.amounts.tipKurus }
    private fun nets(result: FinancialSplitSummary) = result.personShares.map { it.amounts.netKurus }
    private fun invalid(block: () -> Unit) { assertThrows(IllegalArgumentException::class.java, block) }

    private fun assertEquivalent(first: FinancialSplitSummary, second: FinancialSplitSummary) {
        assertEquals(first.totals, second.totals)
        assertEquals(first.personShares, second.personShares)
        assertEquals(first.unassigned, second.unassigned)
        assertEquals(first.discountPolicy, second.discountPolicy)
        assertEquals(first.tipPolicy, second.tipPolicy)
    }

    private fun assertInvariants(summary: FinancialSplitSummary) {
        val buckets = summary.personShares.map { it.amounts } + summary.unassigned
        fun sum(selector: (FinancialAmounts) -> Long) = buckets.fold(0L) { total, bucket -> Math.addExact(total, selector(bucket)) }
        assertEquals(summary.totals.grossKurus, sum { it.grossKurus })
        assertEquals(summary.totals.discountKurus, sum { it.discountKurus })
        assertEquals(summary.totals.tipKurus, sum { it.tipKurus })
        assertEquals(summary.totals.netKurus, sum { it.netKurus })
        for (bucket in buckets) {
            assertTrue(bucket.discountKurus <= bucket.grossKurus)
            assertTrue(bucket.netKurus >= 0L)
            assertEquals(bucket.netKurus, Math.addExact(bucket.grossKurus - bucket.discountKurus, bucket.tipKurus))
        }
    }
}
