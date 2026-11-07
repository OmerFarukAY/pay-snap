package com.example.paysnap.ui.split.items

import com.example.paysnap.domain.calculator.*
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.split.SplitSelectionMode
import org.junit.Assert.*
import org.junit.Test

class ItemSplitUiStateTest {
    private val directory = PeopleManagementState(listOf(
        ManagedPerson(Person("a", "Ahmet")), ManagedPerson(Person("b", "Ayşe")), ManagedPerson(Person("c", "Ahmet"))
    ), listOf(PersonGroup("g", "Masa", listOf("c", "a", "b"))))
    private fun draft(vararg ids: String): ItemSplitUiState = ItemSplitUiState.empty().let {
        it.withSelection(it.selection.withPeople(directory, ids.toList()))
    }
    private fun line(price: String = "100", quantity: String = "1") = draft("a", "b", "c").saveProduct("i", "Ürün", price, quantity)
    private fun shared(price: String = "100") = line(price).assign(directory, "i", ItemAllocation.Shared(listOf("c", "b", "a")))
    private fun result(state: ItemSplitUiState) = requireNotNull(state.calculate(directory).resultFor(directory))

    @Test fun singleItemAndPerson() {
        val state = draft("a").saveProduct("i", "Çay", "10", "1").assign(directory, "i", ItemAllocation.Whole("a"))
        assertEquals(1000L, result(state).personShares.single().amountKurus)
    }
    @Test fun sharedRemainderUsesParticipantOrder() {
        assertEquals(listOf(3334L, 3333L, 3333L), result(shared()).personShares.map { it.amountKurus })
    }
    @Test fun oneKurusAndZeroSharesAreNotLost() {
        assertEquals(listOf(1L, 0L, 0L), result(shared("0,01")).personShares.map { it.amountKurus })
    }
    @Test fun pizzaExampleUsesRealEngine() {
        var state = draft("a", "b").saveProduct("p", "Pizza", "300", "1").saveProduct("d", "İçecek", "60", "1")
            .saveProduct("t", "Tatlı", "120", "1")
        state = state.assign(directory, "p", ItemAllocation.Shared(listOf("a", "b")))
            .assign(directory, "d", ItemAllocation.Whole("a")).assign(directory, "t", ItemAllocation.Whole("b"))
        assertEquals(listOf(21000L, 27000L), result(state).personShares.map { it.amountKurus })
    }
    @Test fun quantityMeansLineTotalNotUnitPrice() {
        val state = line("100", "4").assign(directory, "i", ItemAllocation.Quantities(linkedMapOf("a" to 2, "b" to 1, "c" to 1)))
        assertEquals(listOf(5000L, 2500L, 2500L), result(state).personShares.map { it.amountKurus })
        assertEquals(10000L, result(state).totalKurus)
    }
    @Test fun partialQuantitiesCannotFinalize() {
        val state = line("100", "3").assign(directory, "i", ItemAllocation.Quantities(mapOf("a" to 1)))
        assertEquals(6666L, state.preview(directory)!!.unassignedTotalKurus)
        assertNull(state.calculate(directory).resultFor(directory))
        assertNotNull(state.calculate(directory).problem)
    }
    @Test fun freeUnassignedUnitsStillBlockFinalization() {
        val state = line("0", "3").assign(directory, "i", ItemAllocation.Quantities(mapOf("a" to 1)))
        assertEquals(0L, state.preview(directory)!!.unassignedTotalKurus)
        assertNotNull(state.validation(directory))
    }
    @Test fun modeReplacementAndResetUseRealEngine() {
        val shared = shared().calculate(directory)
        val whole = shared.assign(directory, "i", ItemAllocation.Whole("b"))
        assertNull(whole.resultFor(directory))
        assertEquals(listOf(0L, 10000L, 0L), result(whole).personShares.map { it.amountKurus })
        assertNull(whole.clearAssignment("i").calculate(directory).resultFor(directory))
    }
    @Test fun productDeleteRemovesOnlyItsAllocation() {
        val state = shared().saveProduct("j", "Ürün", "20", "1").assign(directory, "j", ItemAllocation.Whole("a"))
        val removed = state.removeProduct("i")
        assertEquals(listOf("j"), removed.items.map { it.id })
        assertEquals(setOf("j"), removed.allocations.keys)
        assertEquals(2000L, result(removed).totalKurus)
    }
    @Test fun duplicateNamesStayIndependentByIdentity() {
        val state = line().saveProduct("j", "Ürün", "20", "1")
        assertEquals(2, state.items.size)
        assertEquals(12000L, state.preview(directory)!!.totalKurus)
    }
    @Test fun editingSameIdentityDoesNotDoubleCount() {
        val state = shared().saveProduct("i", "Yeni ad", "20", "2")
        assertEquals(1, state.items.size)
        assertEquals(2000L, result(state).totalKurus)
    }
    @Test fun quantityReductionRetainsInvalidAllocationUntilRepaired() {
        val state = line("100", "3").assign(directory, "i", ItemAllocation.Quantities(mapOf("a" to 3)))
            .saveProduct("i", "Ürün", "100", "2")
        assertTrue(state.lineProblem(directory, "i"))
        assertNotNull(state.allocations["i"])
        assertNull(state.calculate(directory).resultFor(directory))
        assertEquals(10000L, result(state.assign(directory, "i", ItemAllocation.Whole("a"))).totalKurus)
    }
    @Test fun duplicatePeopleRejected() {
        assertThrows(IllegalArgumentException::class.java) { draft("a", "a") }
    }
    @Test fun duplicateOwnersRejectedWithoutChangingDraft() {
        val original = shared().calculate(directory)
        val rejected = original.assign(directory, "i", ItemAllocation.Shared(listOf("a", "a")))
        assertNotNull(rejected.problem)
        assertEquals(original.allocations, rejected.allocations)
        assertNull(rejected.resultFor(directory))
    }
    @Test fun inactivePersonAndGroupRejected() {
        val inactive = PeopleManagementState(directory.people.map { if (it.person.id == "a") it.copy(isActive = false) else it }, directory.groups)
        val state = shared().calculate(directory)
        assertNull(state.resultFor(inactive))
        assertNotNull(state.validation(inactive))
        val group = draft().let { it.withSelection(it.selection.withMode(SplitSelectionMode.GROUP).withGroup(inactive, "g")) }
        assertNotNull(group.validation(inactive))
    }
    @Test fun groupOrderGovernsExtraKurus() {
        val state = draft().let { it.withSelection(it.selection.withMode(SplitSelectionMode.GROUP).withGroup(directory, "g")) }
            .saveProduct("i", "Ürün", "0,01", "1").assign(directory, "i", ItemAllocation.Shared(listOf("a", "b", "c")))
        assertEquals(listOf("c", "a", "b"), result(state).personShares.map { it.participant.id })
        assertEquals(listOf(1L, 0L, 0L), result(state).personShares.map { it.amountKurus })
    }
    @Test fun changedPeopleDoNotReceiveOldAssignments() {
        val state = draft("a").saveProduct("i", "Ürün", "100", "1").assign(directory, "i", ItemAllocation.Whole("a"))
        val changed = state.withSelection(state.selection.withPeople(directory, listOf("b")))
        assertEquals(ItemAllocation.Whole("a"), changed.allocations["i"])
        assertTrue(changed.lineProblem(directory, "i"))
        assertNull(changed.calculate(directory).resultFor(directory))
    }
    @Test fun removedPersonCanBeExplicitlyCleared() {
        val state = shared().withSelection(draft("b").selection)
        assertNotNull(state.clearAssignment("i").assign(directory, "i", ItemAllocation.Whole("b")).calculate(directory).resultFor(directory))
    }
    @Test fun invalidPriceRejectedWithoutChangingProducts() {
        listOf("-1", "1.23", "0,001", "abc", "", "92.233.720.368.547.758,08").forEach { price ->
            val rejected = shared().saveProduct("i", "Ürün", price, "1")
            assertNotNull(price, rejected.problem)
            assertEquals(10000L, rejected.items.single().totalPriceKurus)
        }
    }
    @Test fun invalidIntegerQuantityRejected() {
        listOf("0", "-1", "1,5", "2147483648", "", " 2").forEach {
            assertNotNull(line(quantity = it).problem)
        }
    }
    @Test fun longMaxAndIntMaxNeedNoPerUnitArray() {
        val state = line("92.233.720.368.547.758,07", Int.MAX_VALUE.toString())
            .assign(directory, "i", ItemAllocation.Quantities(mapOf("a" to Int.MAX_VALUE)))
        assertEquals(Long.MAX_VALUE, result(state).totalKurus)
    }
    @Test fun combinedPriceOverflowRejectsSecondLine() {
        val state = line("92.233.720.368.547.758,07").saveProduct("j", "Taşma", "0,01", "1")
        assertNotNull(state.problem)
        assertEquals(1, state.items.size)
    }
    @Test fun countOverflowAndUnknownOwnerAreRejected() {
        assertNotNull(line(quantity = Int.MAX_VALUE.toString()).assign(directory, "i",
            ItemAllocation.Quantities(mapOf("a" to Int.MAX_VALUE, "b" to Int.MAX_VALUE))).problem)
        assertNotNull(line().assign(directory, "i", ItemAllocation.Whole("missing")).problem)
    }
    @Test fun totalsConservedAcrossModesAndDeterministic() {
        val state = shared("100,01").saveProduct("q", "Diğer", "0,07", "3")
            .assign(directory, "q", ItemAllocation.Quantities(mapOf("a" to 1, "b" to 2)))
        val engine = result(state)
        assertEquals(engine.totalKurus, engine.personShares.sumOf { it.amountKurus })
        assertEquals(engine.personShares, result(state).personShares)
        assertTrue(engine.personShares.all { it.amountKurus >= 0 })
    }
    @Test fun editsInvalidateResult() {
        val state = shared().calculate(directory)
        assertNull(state.saveProduct("i", "Ürün", "101", "1").resultFor(directory))
        assertNull(state.saveProduct("i", "Yeni ad", "100", "1").resultFor(directory))
        assertNull(state.removeProduct("i").resultFor(directory))
    }
    @Test fun externalNameAndGroupOrderChangesInvalidateSameRender() {
        val state = shared().calculate(directory)
        val renamed = PeopleManagementState(directory.people.map { if (it.person.id == "a") ManagedPerson(Person("a", "Yeni isim")) else it }, directory.groups)
        assertNull(state.resultFor(renamed))
        val group = draft().let { it.withSelection(it.selection.withMode(SplitSelectionMode.GROUP).withGroup(directory, "g")) }
            .saveProduct("i", "Ürün", "100", "1").assign(directory, "i", ItemAllocation.Whole("a")).calculate(directory)
        assertNull(group.resultFor(PeopleManagementState(directory.people, listOf(PersonGroup("g", "Masa", listOf("a", "b", "c"))))))
    }
    @Test fun nestedCollectionsCannotMutateDraft() {
        val ids = mutableListOf("a", "b")
        val state = line().assign(directory, "i", ItemAllocation.Shared(ids))
        ids.clear()
        assertEquals(listOf("a", "b"), (state.allocations["i"] as ItemAllocation.Shared).participantIds)
        assertThrows(UnsupportedOperationException::class.java) { (state.items as MutableList).clear() }
        assertThrows(UnsupportedOperationException::class.java) { ((state.allocations["i"] as ItemAllocation.Shared).participantIds as MutableList).clear() }
    }
    @Test fun draftRestorationRetainsInputsButNeverOldResult() {
        val state = shared().calculate(directory)
        val restored = ItemSplitUiState.restoreDraft(state.saveDraft())
        assertEquals(state.items, restored.items)
        assertEquals(state.allocations, restored.allocations)
        assertNull(restored.resultFor(directory))
        assertEquals(result(state).personShares, result(restored).personShares)
    }
    @Test fun corruptedDraftDoesNotProduceAResult() {
        val state = ItemSplitUiState.restoreDraft(listOf("1", "PEOPLE", "", "-1"))
        assertNotNull(state.problem)
        assertNull(state.resultFor(directory))
    }
    @Test fun emptyProductsAndEmptyPeopleCannotCalculate() {
        assertNull(draft("a").calculate(directory).resultFor(directory))
        assertNull(ItemSplitUiState.empty().calculate(directory).resultFor(directory))
    }
}
