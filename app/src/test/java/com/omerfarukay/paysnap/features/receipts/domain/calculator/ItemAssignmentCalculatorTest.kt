package com.omerfarukay.paysnap.features.receipts.domain.calculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class ItemAssignmentCalculatorTest {
    private val people = listOf(
        SplitParticipant("ahmet"), SplitParticipant("mehmet"), SplitParticipant("ayse")
    )
    private val items = listOf(
        SplitLineItem("burger", "Hamburger", 25_000L),
        SplitLineItem("pizza", "Pizza", 30_000L),
        SplitLineItem("cola", "Kola", 5_000L)
    )

    @Test
    fun assign_oneItemToOnePerson_allocatesWholeLine() {
        val initial = ItemAssignmentState(people.take(1), items.take(1))
        val state = assign(initial, "burger", "ahmet")

        assertEquals(mapOf("burger" to "ahmet"), state.assignments)
        assertEquals(listOf(25_000L), amounts(state))
        assertEquals(0L, state.unassignedTotalKurus)
        assertConserved(state)
    }

    @Test
    fun assign_threeItemsToThreePeople_calculatesIndividualTotals() {
        val state = fullyAssigned()

        assertEquals(listOf(25_000L, 30_000L, 5_000L), amounts(state))
        assertEquals(60_000L, state.assignedTotalKurus)
        assertConserved(state)
    }

    @Test
    fun assign_multipleItemsToSamePerson_addsTheirAmounts() {
        val state = assign(assign(initial(), "burger", "ahmet"), "pizza", "ahmet")

        assertEquals(listOf(55_000L, 0L, 0L), amounts(state))
        assertEquals(5_000L, state.unassignedTotalKurus)
        assertConserved(state)
    }

    @Test
    fun assign_existingLineToAnotherPerson_replacesPreviousAssignment() {
        val old = assign(initial(), "burger", "ahmet")
        val moved = assign(old, "burger", "mehmet")

        assertEquals(mapOf("burger" to "mehmet"), moved.assignments)
        assertEquals(listOf(0L, 25_000L, 0L), amounts(moved))
        assertEquals(listOf(25_000L, 0L, 0L), amounts(old))
        assertConserved(moved)
    }

    @Test
    fun unassign_assignedLine_returnsItToUnassignedItems() {
        val old = assign(initial(), "burger", "ahmet")
        val state = ItemAssignmentCalculator.unassign(old, "burger")

        assertEquals(emptyMap<String, String>(), state.assignments)
        assertEquals(items, state.unassignedItems)
        assertEquals(60_000L, state.unassignedTotalKurus)
        assertEquals(listOf(0L, 0L, 0L), amounts(state))
        assertConserved(state)
    }

    @Test
    fun unassignedItems_partialAssignment_preservesOrderAndTotal() {
        val state = assign(initial(), "pizza", "ayse")

        assertEquals(listOf(items[0], items[2]), state.unassignedItems)
        assertEquals(30_000L, state.unassignedTotalKurus)
        assertConserved(state)
    }

    @Test
    fun fullyAssigned_hasNoUnassignedLines() {
        val state = fullyAssigned()

        assertEquals(emptyList<SplitLineItem>(), state.unassignedItems)
        assertEquals(0L, state.unassignedTotalKurus)
        assertEquals(state.totalKurus, state.assignedTotalKurus)
    }

    @Test
    fun noAssignments_allLinesRemainUnassigned() {
        val state = initial()

        assertEquals(items, state.unassignedItems)
        assertEquals(60_000L, state.totalKurus)
        assertEquals(60_000L, state.unassignedTotalKurus)
        assertEquals(0L, state.assignedTotalKurus)
        assertEquals(listOf(0L, 0L, 0L), amounts(state))
    }

    @Test
    fun assign_unknownOrBlankParticipant_isRejected() {
        for (id in listOf("missing", "", " ", "AHMET")) {
            assertThrows(IllegalArgumentException::class.java) { assign(initial(), "burger", id) }
        }
    }

    @Test
    fun assign_unknownOrBlankLine_isRejected() {
        for (id in listOf("missing", "", " ")) {
            assertThrows(IllegalArgumentException::class.java) { assign(initial(), id, "ahmet") }
        }
    }

    @Test
    fun unassign_unknownLine_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ItemAssignmentCalculator.unassign(initial(), "missing")
        }
    }

    @Test
    fun duplicateLineIds_areRejectedEvenWhenNamesAndAmountsDiffer() {
        assertThrows(IllegalArgumentException::class.java) {
            ItemAssignmentState(people, items + SplitLineItem("burger", "Other", 1L))
        }
    }

    @Test
    fun duplicateParticipantIds_areRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ItemAssignmentState(people + SplitParticipant("ahmet"), items)
        }
    }

    @Test
    fun equalNamesWithDifferentIds_areAssignedIndependently() {
        val lines = listOf(SplitLineItem("cola-1", "Kola", 5_000L), SplitLineItem("cola-2", "Kola", 7_000L))
        val state = assign(assign(ItemAssignmentState(people, lines), "cola-1", "ahmet"), "cola-2", "ayse")

        assertEquals(listOf(5_000L, 0L, 7_000L), amounts(state))
        assertEquals(2, state.assignments.size)
        assertConserved(state)
    }

    @Test
    fun repeatAssignment_isIdempotent() {
        val state = assign(initial(), "burger", "ahmet")

        repeat(20) { assertSame(state, assign(state, "burger", "ahmet")) }
        assertEquals(25_000L, state.assignedTotalKurus)
    }

    @Test
    fun repeatUnassignment_isIdempotent() {
        val state = ItemAssignmentCalculator.unassign(fullyAssigned(), "burger")

        repeat(20) { assertSame(state, ItemAssignmentCalculator.unassign(state, "burger")) }
        assertConserved(state)
    }

    @Test
    fun zeroPricedLine_canBeAssignedAndUnassignedByIdentity() {
        val item = SplitLineItem("free", "Water", 0L)
        val state = ItemAssignmentState(people, listOf(item))
        val assigned = assign(state, "free", "ahmet")

        assertEquals(mapOf("free" to "ahmet"), assigned.assignments)
        assertEquals(emptyList<SplitLineItem>(), assigned.unassignedItems)
        assertEquals(listOf(item), ItemAssignmentCalculator.unassign(assigned, "free").unassignedItems)
        assertConserved(assigned)
    }

    @Test
    fun negativeAmount_isRejectedIncludingDiscountNamedLines() {
        for (amount in listOf(-1L, Long.MIN_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) {
                SplitLineItem("discount", "Indirim", amount)
            }
        }
    }

    @Test
    fun blankLineId_isRejected() {
        assertThrows(IllegalArgumentException::class.java) { SplitLineItem(" ", "Kola", 1L) }
    }

    @Test
    fun blankLineName_isRejected() {
        assertThrows(IllegalArgumentException::class.java) { SplitLineItem("id", " ", 1L) }
    }

    @Test
    fun longMaxTotal_supportsAssignmentMovementAndUnassignment() {
        val lines = listOf(SplitLineItem("large", "Large", Long.MAX_VALUE - 1L), SplitLineItem("small", "Small", 1L))
        val initial = ItemAssignmentState(people, lines)
        val separate = assign(assign(initial, "large", "ahmet"), "small", "mehmet")
        val combined = assign(separate, "small", "ahmet")
        val removed = ItemAssignmentCalculator.unassign(combined, "large")

        assertEquals(Long.MAX_VALUE, initial.totalKurus)
        assertEquals(listOf(Long.MAX_VALUE, 0L, 0L), amounts(combined))
        assertEquals(Long.MAX_VALUE - 1L, removed.unassignedTotalKurus)
        for (state in listOf(initial, separate, combined, removed)) assertConserved(state)
    }

    @Test
    fun overflowingProductTotal_isRejectedRegardlessOfAssignments() {
        val lines = listOf(SplitLineItem("max", "Max", Long.MAX_VALUE), SplitLineItem("extra", "Extra", 1L))
        for (assignments in listOf(
            emptyMap(),
            mapOf("max" to "ahmet", "extra" to "ahmet"),
            mapOf("max" to "ahmet", "extra" to "mehmet")
        )) {
            assertThrows(ArithmeticException::class.java) { ItemAssignmentState(people, lines, assignments) }
        }
    }

    @Test
    fun repeatedMoveAndRemoveSequence_preservesTotalsAtEveryStep() {
        var state = initial()
        repeat(50) {
            for (person in people) {
                for (item in items) {
                    state = assign(state, item.id, person.id)
                    assertConserved(state)
                }
            }
            for (item in items) {
                state = ItemAssignmentCalculator.unassign(state, item.id)
                assertConserved(state)
            }
        }
        assertEquals(items, state.unassignedItems)
    }

    @Test
    fun sameInputsAndOperations_produceIdenticalValues() {
        val first = ItemAssignmentCalculator.unassign(fullyAssigned(), "pizza")
        val second = ItemAssignmentCalculator.unassign(fullyAssigned(), "pizza")

        assertStateEquals(first, second)
    }

    @Test
    fun failedOperations_preservePreviouslyValidState() {
        val state = fullyAssigned()
        assertThrows(IllegalArgumentException::class.java) { assign(state, "burger", "missing") }
        assertThrows(IllegalArgumentException::class.java) { assign(state, "missing", "ahmet") }
        assertThrows(IllegalArgumentException::class.java) { ItemAssignmentCalculator.unassign(state, "missing") }

        assertStateEquals(fullyAssigned(), state)
        assertConserved(state)
    }

    @Test
    fun initialAssignments_unknownLineReference_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ItemAssignmentState(people, items, mapOf("missing" to "ahmet"))
        }
    }

    @Test
    fun initialAssignments_unknownParticipantReference_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ItemAssignmentState(people, items, mapOf("burger" to "missing"))
        }
    }

    @Test
    fun emptyCollections_produceZeroTotals() {
        val state = ItemAssignmentState(emptyList(), emptyList())

        assertEquals(emptyList<PersonShare>(), state.personShares)
        assertEquals(emptyList<SplitLineItem>(), state.unassignedItems)
        assertEquals(0L, state.totalKurus)
        assertConserved(state)
    }

    @Test
    fun noParticipants_keepsAllProductsUnassigned() {
        val state = ItemAssignmentState(emptyList(), items)

        assertEquals(items, state.unassignedItems)
        assertEquals(60_000L, state.unassignedTotalKurus)
        assertThrows(IllegalArgumentException::class.java) { assign(state, "burger", "ahmet") }
        assertConserved(state)
    }

    @Test
    fun participantAndLineOrder_arePreservedEvenWhenAssignedInReverse() {
        val state = assign(assign(initial(), "cola", "ayse"), "burger", "mehmet")

        assertEquals(people, state.personShares.map { it.participant })
        assertEquals(items, state.lineItems)
        assertEquals(listOf(items[1]), state.unassignedItems)
    }

    @Test
    fun mutableInputs_cannotChangeCreatedState() {
        val inputPeople = people.toMutableList()
        val inputItems = items.toMutableList()
        val inputAssignments = mutableMapOf("burger" to "ahmet", "pizza" to "mehmet", "cola" to "ayse")
        val state = ItemAssignmentState(inputPeople, inputItems, inputAssignments)

        inputPeople.clear()
        inputItems.clear()
        inputAssignments.clear()

        assertStateEquals(fullyAssigned(), state)
    }

    @Test
    fun returnedCollectionMutation_cannotChangeState() {
        val state = fullyAssigned()
        val unassignedState = initial()
        (state.participants as MutableList).clear()
        (state.lineItems as MutableList).clear()
        (state.personShares as MutableList).clear()
        (state.assignments as MutableMap).clear()
        (unassignedState.unassignedItems as MutableList).clear()

        assertStateEquals(fullyAssigned(), state)
        assertStateEquals(initial(), unassignedState)
        assertConserved(state)
    }

    private fun initial() = ItemAssignmentState(people, items)

    private fun assign(state: ItemAssignmentState, item: String, person: String) =
        ItemAssignmentCalculator.assign(state, item, person)

    private fun fullyAssigned(): ItemAssignmentState =
        assign(assign(assign(initial(), "burger", "ahmet"), "pizza", "mehmet"), "cola", "ayse")

    private fun amounts(state: ItemAssignmentState) = state.personShares.map { it.amountKurus }

    private fun assertConserved(state: ItemAssignmentState) {
        val checkedProductTotal = state.lineItems.fold(0L) { total, item -> Math.addExact(total, item.totalPriceKurus) }
        val checkedShares = state.personShares.fold(0L) { total, share -> Math.addExact(total, share.amountKurus) }
        assertEquals(checkedProductTotal, state.totalKurus)
        assertEquals(checkedShares, state.assignedTotalKurus)
        assertEquals(state.totalKurus, Math.addExact(state.assignedTotalKurus, state.unassignedTotalKurus))
    }

    private fun assertStateEquals(expected: ItemAssignmentState, actual: ItemAssignmentState) {
        assertEquals(expected.participants, actual.participants)
        assertEquals(expected.lineItems, actual.lineItems)
        assertEquals(expected.assignments, actual.assignments)
        assertEquals(expected.personShares, actual.personShares)
        assertEquals(expected.unassignedItems, actual.unassignedItems)
        assertEquals(expected.totalKurus, actual.totalKurus)
        assertEquals(expected.assignedTotalKurus, actual.assignedTotalKurus)
        assertEquals(expected.unassignedTotalKurus, actual.unassignedTotalKurus)
    }
}
