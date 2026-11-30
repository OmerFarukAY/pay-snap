package com.omerfarukay.paysnap.features.receipts.domain.calculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemSharingTest {
    private val people = listOf(SplitParticipant("a"), SplitParticipant("b"), SplitParticipant("c"))
    private val ids = people.map { it.id }

    @Test fun shared300Lira() { assertAmounts(shared(30_000L), 10_000L, 10_000L, 10_000L) }
    @Test fun shared100Lira() { assertAmounts(shared(10_000L), 3_334L, 3_333L, 3_333L) }
    @Test fun sharedOneKurus() { assertAmounts(shared(1L), 1L, 0L, 0L) }
    @Test fun sharedZeroPrice() { assertAmounts(shared(0L), 0L, 0L, 0L) }

    @Test fun oneSharedParticipantPaysWholeLine() {
        val state = ItemAssignmentCalculator.shareEqually(initial(123L), "x", listOf("b"))
        assertAmounts(state, 0L, 123L, 0L)
    }

    @Test fun addingSharedPersonRecalculatesShares() {
        val state = ItemAssignmentCalculator.addSharedParticipant(
            ItemAssignmentCalculator.addSharedParticipant(initial(100L), "x", "a"), "x", "b"
        )
        assertAmounts(state, 50L, 50L, 0L)
    }

    @Test fun removingSharedPersonRedistributesWholePrice() {
        val state = ItemAssignmentCalculator.removeParticipantAssignment(shared(100L), "x", "a")
        assertAmounts(state, 0L, 50L, 50L)
    }

    @Test fun addingSharedPersonTwiceIsIdempotent() {
        val state = shared(100L)
        assertSame(state, ItemAssignmentCalculator.addSharedParticipant(state, "x", "a"))
    }

    @Test fun unknownSharedPersonIsRejected() {
        invalid { ItemAssignmentCalculator.addSharedParticipant(initial(), "x", "missing") }
    }

    @Test fun duplicateSharedIdsAreRejected() {
        invalid { ItemAssignmentCalculator.shareEqually(initial(), "x", listOf("a", "a")) }
    }

    @Test fun emptySharedMembershipIsRejected() {
        invalid { ItemAssignmentCalculator.shareEqually(initial(), "x", emptyList()) }
    }

    @Test fun sharedMembershipOrderDoesNotChangeRounding() {
        val state = ItemAssignmentCalculator.shareEqually(initial(100L), "x", ids.reversed())
        assertAmounts(state, 34L, 33L, 33L)
        assertEquals(ItemAllocation.Shared(ids), state.allocations["x"])
    }

    @Test fun removingLastSharedPersonResetsLine() {
        val state = ItemAssignmentCalculator.addSharedParticipant(initial(), "x", "a")
        val cleared = ItemAssignmentCalculator.removeParticipantAssignment(state, "x", "a")
        assertEquals(emptyMap<String, ItemAllocation>(), cleared.allocations)
        assertEquals(1, result(cleared).unassignedQuantity)
        assertEquals(10_000L, cleared.unassignedTotalKurus)
    }

    @Test fun fourUnitsDistributedTwoOneOne() {
        assertAmounts(quantities(20_000L, 4, mapOf("a" to 2, "b" to 1, "c" to 1)), 10_000L, 5_000L, 5_000L)
    }

    @Test fun threeUnitsRetainRemainder() {
        assertAmounts(quantities(10_000L, 3, mapOf("a" to 1, "b" to 1, "c" to 1)), 3_334L, 3_333L, 3_333L)
    }

    @Test fun partialAssignmentLeavesQuantityAndAmount() {
        val state = quantities(20_000L, 4, mapOf("a" to 2))
        assertAmounts(state, 10_000L, 0L, 0L)
        assertEquals(2, result(state).unassignedQuantity)
        assertEquals(10_000L, state.unassignedTotalKurus)
        assertEquals(state.lineItems, state.unassignedItems)
    }

    @Test fun partialAssignmentUsesCanonicalFirstUnits() {
        val state = quantities(10_000L, 3, mapOf("b" to 1))
        assertAmounts(state, 0L, 3_334L, 0L)
        assertEquals(6_666L, result(state).unassignedTotalKurus)
    }

    @Test fun allUnitsAssignedLeaveNothingUnassigned() {
        val state = quantities(1L, 3, mapOf("a" to 1, "b" to 2))
        assertEquals(0, result(state).unassignedQuantity)
        assertEquals(0L, state.unassignedTotalKurus)
        assertTrue(state.unassignedItems.isEmpty())
        assertAmounts(state, 1L, 0L, 0L)
    }

    @Test fun assignedQuantityCanIncrease() {
        val state = ItemAssignmentCalculator.setAssignedQuantity(
            quantities(20_000L, 4, mapOf("a" to 1)), "x", "a", 3
        )
        assertAmounts(state, 15_000L, 0L, 0L)
        assertEquals(1, result(state).unassignedQuantity)
    }

    @Test fun assignedQuantityCanDecrease() {
        val state = ItemAssignmentCalculator.setAssignedQuantity(
            quantities(20_000L, 4, mapOf("a" to 3)), "x", "a", 1
        )
        assertAmounts(state, 5_000L, 0L, 0L)
        assertEquals(3, result(state).unassignedQuantity)
    }

    @Test fun removalResetsPersonsQuantity() {
        val state = ItemAssignmentCalculator.removeParticipantAssignment(
            quantities(10_000L, 3, mapOf("a" to 1, "b" to 1)), "x", "a"
        )
        assertAmounts(state, 0L, 3_334L, 0L)
        assertEquals(2, result(state).unassignedQuantity)
        assertEquals(ItemAllocation.Quantities(mapOf("b" to 1)), state.allocations["x"])
    }

    @Test fun quantityAboveLineTotalIsRejected() {
        invalid { quantities(100L, 4, mapOf("a" to 3, "b" to 2)) }
    }

    @Test fun negativeAssignedQuantityIsRejected() {
        invalid { quantities(100L, 4, mapOf("a" to -1)) }
    }

    @Test fun zeroAssignedQuantityIsRejected() {
        invalid { ItemAssignmentCalculator.setAssignedQuantity(initial(), "x", "a", 0) }
    }

    @Test fun zeroOrNegativeProductQuantityIsRejected() {
        for (quantity in listOf(0, -1, Int.MIN_VALUE)) {
            invalid { SplitLineItem("x", "Product", 100L, quantity) }
        }
    }

    @Test fun repeatedProductIdIsRejected() {
        val item = SplitLineItem("x", "Product", 1L, 3)
        invalid { ItemAssignmentState(people, listOf(item, item)) }
    }

    @Test fun repeatedParticipantIdIsRejected() {
        invalid { ItemAssignmentState(people + people.first(), initial().lineItems) }
    }

    @Test fun repeatedQuantitySetterDoesNotDoubleCount() {
        val state = quantities(100L, 3, mapOf("a" to 2))
        assertSame(state, ItemAssignmentCalculator.setAssignedQuantity(state, "x", "a", 2))
        assertAmounts(state, 67L, 0L, 0L)
    }

    @Test fun sharedAndQuantityMeanDifferentThings() {
        val initial = initial(300L, 3)
        val shared = ItemAssignmentCalculator.shareEqually(initial, "x", listOf("a", "b"))
        val units = ItemAssignmentCalculator.allocateQuantities(initial, "x", mapOf("a" to 2))
        assertAmounts(shared, 150L, 150L, 0L)
        assertAmounts(units, 200L, 0L, 0L)
        assertEquals(100L, units.unassignedTotalKurus)
    }

    @Test fun resettingAnyModeReturnsWholeAmount() {
        for (state in listOf(shared(100L), quantities(100L, 3, mapOf("a" to 2)))) {
            val cleared = ItemAssignmentCalculator.unassign(state, "x")
            assertAmounts(cleared, 0L, 0L, 0L)
            assertEquals(100L, cleared.unassignedTotalKurus)
            assertEquals(cleared.lineItems.single().quantity, result(cleared).unassignedQuantity)
        }
    }

    @Test fun differentEditOrdersProduceSameQuantityResults() {
        val start = initial(10_000L, 3)
        val ab = ItemAssignmentCalculator.setAssignedQuantity(
            ItemAssignmentCalculator.setAssignedQuantity(start, "x", "a", 1), "x", "b", 1
        )
        val ba = ItemAssignmentCalculator.setAssignedQuantity(
            ItemAssignmentCalculator.setAssignedQuantity(start, "x", "b", 1), "x", "a", 1
        )
        assertEquivalent(ab, ba)
        assertAmounts(ab, 3_334L, 3_333L, 0L)
    }

    @Test fun differentSharedEditOrdersProduceSameResults() {
        fun add(order: List<String>): ItemAssignmentState = order.fold(initial(100L)) { state, id ->
            ItemAssignmentCalculator.addSharedParticipant(state, "x", id)
        }
        assertEquivalent(add(ids), add(ids.reversed()))
    }

    @Test fun sharedLongMaxPreservesEveryKurus() {
        assertAmounts(shared(Long.MAX_VALUE), 3_074_457_345_618_258_603L, 3_074_457_345_618_258_602L, 3_074_457_345_618_258_602L)
    }

    @Test fun quantityLongMaxAndIntMaxNeedNoPerUnitAllocation() {
        val state = quantities(Long.MAX_VALUE, Int.MAX_VALUE, mapOf("a" to Int.MAX_VALUE - 1, "b" to 1))
        assertAmounts(state, Long.MAX_VALUE - 4_294_967_298L, 4_294_967_298L, 0L)
    }

    @Test fun quantityCountSumCannotWrap() {
        invalid { quantities(100L, Int.MAX_VALUE, mapOf("a" to Int.MAX_VALUE, "b" to Int.MAX_VALUE)) }
    }

    @Test fun overflowingCombinedProductTotalIsRejected() {
        assertThrows(ArithmeticException::class.java) {
            ItemAssignmentState(people, listOf(
                SplitLineItem("x", "X", Long.MAX_VALUE, 3), SplitLineItem("y", "Y", 1L)
            ), allocations = mapOf("x" to ItemAllocation.Shared(ids)))
        }
    }

    @Test fun invalidEditLeavesOriginalStateUnchanged() {
        val state = quantities(100L, 4, mapOf("a" to 2))
        invalid { ItemAssignmentCalculator.setAssignedQuantity(state, "x", "b", 3) }
        invalid { ItemAssignmentCalculator.setAssignedQuantity(state, "x", "b", -1) }
        invalid { ItemAssignmentCalculator.setAssignedQuantity(state, "x", "missing", 1) }
        assertEquivalent(quantities(100L, 4, mapOf("a" to 2)), state)
    }

    @Test fun originalSingleOwnerApiStillMovesAndClearsWholeQuantity() {
        val first = ItemAssignmentCalculator.assign(initial(100L, 5), "x", "a")
        val moved = ItemAssignmentCalculator.assign(first, "x", "b")
        assertAmounts(moved, 0L, 100L, 0L)
        assertEquals(mapOf("x" to "b"), moved.assignments)
        assertEquals(0, result(moved).unassignedQuantity)
        assertEquals(100L, ItemAssignmentCalculator.unassign(moved, "x").unassignedTotalKurus)
    }

    @Test fun modeChangesRequireExplicitReplacement() {
        val state = shared(100L)
        invalid { ItemAssignmentCalculator.allocateQuantities(state, "x", mapOf("a" to 1)) }
        invalid { ItemAssignmentCalculator.assign(state, "x", "a") }
        val replaced = ItemAssignmentCalculator.replaceAllocation(state, "x", ItemAllocation.Quantities(mapOf("b" to 1)))
        assertAmounts(replaced, 0L, 100L, 0L)
        invalid { ItemAssignmentCalculator.shareEqually(replaced, "x", ids) }
        assertEquivalent(state, shared(100L))
    }

    @Test fun legacyAndNewAllocationCannotBothOwnSameLine() {
        invalid {
            ItemAssignmentState(people, initial().lineItems, mapOf("x" to "a"), mapOf("x" to ItemAllocation.Shared(ids)))
        }
    }

    @Test fun multipleLinesAndModesProduceCorrectPersonTotals() {
        val start = ItemAssignmentState(people, listOf(
            SplitLineItem("x", "Pizza", 10_000L),
            SplitLineItem("y", "Cola", 20_000L, 4),
            SplitLineItem("z", "Burger", 1_000L)
        ))
        val state = ItemAssignmentCalculator.assign(
            ItemAssignmentCalculator.allocateQuantities(
                ItemAssignmentCalculator.shareEqually(start, "x", ids), "y", mapOf("a" to 2, "b" to 1)
            ), "z", "c"
        )
        assertAmounts(state, 13_334L, 8_333L, 4_333L)
        assertEquals(5_000L, state.unassignedTotalKurus)
        assertEquals(listOf("y"), state.unassignedItems.map { it.id })
        assertConserved(state)
    }

    @Test fun zeroPriceQuantityStillTracksUnassignedUnits() {
        val state = quantities(0L, 4, mapOf("a" to 2))
        assertEquals(2, result(state).unassignedQuantity)
        assertEquals(listOf("x"), state.unassignedItems.map { it.id })
        assertAmounts(state, 0L, 0L, 0L)
    }

    @Test fun emptyQuantityMapRequiresExplicitResetInstead() {
        invalid { ItemAssignmentCalculator.allocateQuantities(initial(), "x", emptyMap()) }
    }

    @Test fun invalidReferencesAreRejectedInEveryNewOperation() {
        invalid { ItemAssignmentCalculator.shareEqually(initial(), "missing", ids) }
        invalid { ItemAssignmentCalculator.allocateQuantities(initial(), "x", mapOf("missing" to 1)) }
        invalid { ItemAssignmentCalculator.removeParticipantAssignment(shared(100L), "x", "missing") }
        invalid { ItemAssignmentCalculator.removeParticipantAssignment(shared(100L), "missing", "a") }
    }

    @Test fun nestedAllocationInputsAndOutputsCannotMutateState() {
        val mutableIds = ids.toMutableList()
        val state = ItemAssignmentState(people, initial().lineItems, allocations = mapOf("x" to ItemAllocation.Shared(mutableIds)))
        mutableIds.clear()
        ((state.allocations.getValue("x") as ItemAllocation.Shared).participantIds as MutableList).clear()
        (result(state).personShares as MutableList).clear()
        assertEquivalent(shared(10_000L), state)

        val counts = mutableMapOf("a" to 1, "b" to 1, "c" to 1)
        val units = ItemAssignmentState(people, initial(100L, 3).lineItems, allocations = mapOf("x" to ItemAllocation.Quantities(counts)))
        counts.clear()
        ((units.allocations.getValue("x") as ItemAllocation.Quantities).quantitiesByParticipant as MutableMap).clear()
        assertAmounts(units, 34L, 33L, 33L)
    }

    @Test fun deterministicBoundaryMatrixPreservesMoneyForPartialAssignments() {
        for (total in listOf(0L, 1L, 2L, 99L, 100L, 10_000L, Long.MAX_VALUE)) {
            for (quantity in listOf(1, 2, 3, 7, 11)) {
                for (a in 0..quantity) {
                    for (b in 0..quantity - a) {
                        val counts = linkedMapOf<String, Int>()
                        if (a > 0) counts["a"] = a
                        if (b > 0) counts["b"] = b
                        val start = initial(total, quantity)
                        val state = if (counts.isEmpty()) start else ItemAssignmentCalculator.allocateQuantities(start, "x", counts)
                        assertEquals(quantity - a - b, result(state).unassignedQuantity)
                        assertConserved(state)
                        if (counts.isNotEmpty()) {
                            val reversed = ItemAssignmentCalculator.allocateQuantities(start, "x", counts.entries.reversed().associate { it.toPair() })
                            assertEquivalent(state, reversed)
                        }
                    }
                }
            }
        }
    }

    private fun initial(total: Long = 10_000L, quantity: Int = 1) =
        ItemAssignmentState(people, listOf(SplitLineItem("x", "Product", total, quantity)))

    private fun shared(total: Long) = ItemAssignmentCalculator.shareEqually(initial(total), "x", ids)
    private fun quantities(total: Long, quantity: Int, counts: Map<String, Int>) =
        ItemAssignmentCalculator.allocateQuantities(initial(total, quantity), "x", counts)

    private fun result(state: ItemAssignmentState) = state.lineDistributions.single()
    private fun invalid(block: () -> Unit) { assertThrows(IllegalArgumentException::class.java, block) }

    private fun assertAmounts(state: ItemAssignmentState, vararg amounts: Long) {
        assertEquals(amounts.toList(), state.personShares.map { it.amountKurus })
        assertConserved(state)
    }

    private fun assertEquivalent(first: ItemAssignmentState, second: ItemAssignmentState) {
        assertEquals(first.allocations, second.allocations)
        assertEquals(first.lineDistributions, second.lineDistributions)
        assertEquals(first.personShares, second.personShares)
        assertEquals(first.unassignedTotalKurus, second.unassignedTotalKurus)
    }

    private fun assertConserved(state: ItemAssignmentState) {
        val lineItems = state.lineItems.associateBy { it.id }
        for (distribution in state.lineDistributions) {
            val assigned = distribution.personShares.fold(0L) { sum, share -> Math.addExact(sum, share.amountKurus) }
            assertEquals(lineItems.getValue(distribution.lineItemId).totalPriceKurus,
                Math.addExact(assigned, distribution.unassignedTotalKurus))
            assertTrue(distribution.unassignedQuantity >= 0)
        }
        val assigned = state.personShares.fold(0L) { sum, share -> Math.addExact(sum, share.amountKurus) }
        val unassigned = state.lineDistributions.fold(0L) { sum, line -> Math.addExact(sum, line.unassignedTotalKurus) }
        assertEquals(assigned, state.assignedTotalKurus)
        assertEquals(unassigned, state.unassignedTotalKurus)
        assertEquals(state.totalKurus, Math.addExact(assigned, unassigned))
    }
}
