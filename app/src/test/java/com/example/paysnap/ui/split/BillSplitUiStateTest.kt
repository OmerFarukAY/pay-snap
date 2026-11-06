package com.example.paysnap.ui.split

import com.example.paysnap.domain.calculator.PersonShare
import com.example.paysnap.domain.calculator.SplitParticipant
import com.example.paysnap.domain.people.*
import org.junit.Assert.*
import org.junit.Test

class BillSplitUiStateTest {
    private fun directory(bActive: Boolean = true, groupIds: List<String> = listOf("c", "a", "b"), name: String = "İpek") =
        PeopleManagementState(listOf(
            ManagedPerson(Person("a", "Deniz")), ManagedPerson(Person("b", "Deniz"), bActive),
            ManagedPerson(Person("c", name)), ManagedPerson(Person("inactive", "Pasif"), false)
        ), listOf(PersonGroup("g", "Yemek", groupIds), PersonGroup("empty", "Boş")))

    private fun draft(source: PeopleManagementState = directory(), amount: String = "100") =
        BillSplitUiState.empty().withAmount(amount).withPeople(source, listOf("a", "b", "c"))

    @Test fun activeSearchUsesRealDomainAndTurkishCase() {
        val source = directory()
        assertEquals(listOf("a", "b", "c"), source.activePeople.map { it.id })
        assertEquals(listOf("c"), source.searchPeople("ipek").map { it.id })
    }
    @Test fun inactiveCannotBeSelected() {
        assertThrows(IllegalArgumentException::class.java) { BillSplitUiState.empty().selectPerson(directory(), "inactive", true) }
    }
    @Test fun invalidAndUnknownIdsAreRejected() {
        for (id in listOf("missing", " ", "a b")) assertThrows(IllegalArgumentException::class.java) {
            BillSplitUiState.empty().selectPerson(directory(), id, true)
        }
    }
    @Test fun sameNamesRemainDifferentIdentitiesAndOrderIsClickOrder() {
        val source = directory()
        val state = BillSplitUiState.empty().selectPerson(source, "b", true).selectPerson(source, "a", true).withAmount("0,01")
        assertEquals(listOf("b", "a"), state.selectedPersonIds)
        val rows = state.calculate(source).resultFor(source)!!.rows
        assertEquals(listOf("b", "a"), rows.map { it.personId })
        assertEquals(listOf(1L, 0L), rows.map { it.amountKurus })
    }
    @Test fun duplicateListRejectedAndRepeatedCheckboxIntentIsIdempotent() {
        val source = directory()
        assertThrows(IllegalArgumentException::class.java) { BillSplitUiState.empty().withPeople(source, listOf("a", "a")) }
        val selected = BillSplitUiState.empty().selectPerson(source, "a", true)
        assertSame(selected, selected.selectPerson(source, "a", true))
    }
    @Test fun removeAndReselectGoesToEnd() {
        val source = directory()
        val state = draft(source).selectPerson(source, "a", false).selectPerson(source, "a", true)
        assertEquals(listOf("b", "c", "a"), state.selectedPersonIds)
    }
    @Test fun groupPreservesDomainMemberOrder() {
        val source = directory()
        val result = BillSplitUiState.empty().withMode(SplitSelectionMode.GROUP).withGroup(source, "g")
            .withAmount("100").calculate(source).resultFor(source)!!
        assertEquals(listOf("c", "a", "b"), result.rows.map { it.personId })
        assertEquals(listOf(3334L, 3333L, 3333L), result.rows.map { it.amountKurus })
    }
    @Test fun inactiveGroupHasExactActionableErrorWithoutDroppingMembers() {
        val source = directory(bActive = false)
        val state = BillSplitUiState.empty().withMode(SplitSelectionMode.GROUP).withGroup(source, "g").withAmount("100")
        assertEquals(INACTIVE_GROUP_MESSAGE, state.selectionError(source))
        assertEquals(listOf("c", "a", "b"), state.selectedPeople(source).map { it.first })
        assertFalse(state.canCalculate(source))
        assertNull(state.calculate(source).resultFor(source))
        assertFalse(source.findPerson("b")!!.isActive)
    }
    @Test fun emptyAndMissingGroupCannotCalculate() {
        val source = directory()
        val state = BillSplitUiState.empty().withMode(SplitSelectionMode.GROUP).withGroup(source, "empty").withAmount("100")
        assertFalse(state.canCalculate(source))
        assertThrows(IllegalArgumentException::class.java) { state.withGroup(source, "missing") }
    }
    @Test fun modesNeverMergeSelections() {
        val source = directory()
        val group = draft(source).withMode(SplitSelectionMode.GROUP).withGroup(source, "g")
        assertTrue(group.selectedPersonIds.isEmpty())
        val people = group.withMode(SplitSelectionMode.PEOPLE)
        assertNull(people.selectedGroupId)
        assertTrue(people.selectedPersonIds.isEmpty())
        assertNotNull(people.selectionError(source))
        assertFalse(people.canCalculate(source))
    }
    @Test fun noParticipantsOrAmountCannotCalculate() {
        assertFalse(BillSplitUiState.empty().withAmount("100").canCalculate(directory()))
        assertFalse(draft(amount = "").canCalculate(directory()))
    }
    @Test fun hundredLiraUsesExistingEngineRemainderPolicy() {
        val source = directory()
        val result = draft(source).calculate(source).resultFor(source)!!
        assertEquals(listOf(3334L, 3333L, 3333L), result.rows.map { it.amountKurus })
        assertEquals(listOf(true, false, false), result.rows.map { it.extraKurus })
        assertEquals(10000L, result.distributedKurus)
    }
    @Test fun tinyZeroAndMaximumTotalsAreConserved() {
        val source = directory()
        for (amount in listOf("0", "0,01", "1", "300", "92.233.720.368.547.758,07")) {
            val result = draft(source, amount).calculate(source).resultFor(source)!!
            assertEquals(TurkishMoney.parse(amount), result.rows.fold(0L) { sum, row -> Math.addExact(sum, row.amountKurus) })
            assertEquals(result.totalKurus, result.distributedKurus)
        }
    }
    @Test fun amountChangeInvalidatesEvenEquivalentTextAndFailedCalculationClearsOldResult() {
        val source = directory()
        val calculated = draft(source).calculate(source)
        assertNotNull(calculated.resultFor(source))
        assertNull(calculated.withAmount("100,00").resultFor(source))
        val invalid = calculated.withAmount("100,999").calculate(source)
        assertNull(invalid.resultFor(source))
        assertNotNull(invalid.calculationError)
    }
    @Test fun participantChangeInvalidatesResult() {
        val source = directory()
        assertNull(draft(source).calculate(source).selectPerson(source, "a", false).resultFor(source))
    }
    @Test fun nameChangeInvalidatesBeforeRenderingWithoutCopyingDirectoryIntoDraft() {
        val source = directory()
        assertNull(draft(source).calculate(source).resultFor(directory(name = "Çağla")))
    }
    @Test fun statusChangeRejectsOldSelectionAndAllowsRemovingInactivePerson() {
        val source = directory()
        val calculated = draft(source).calculate(source)
        val updated = directory(bActive = false)
        assertNull(calculated.resultFor(updated))
        assertFalse(calculated.canCalculate(updated))
        assertTrue(calculated.selectPerson(updated, "b", false).canCalculate(updated))
    }
    @Test fun groupMembershipRenameAndDeletionInvalidateResult() {
        val source = directory()
        val calculated = BillSplitUiState.empty().withMode(SplitSelectionMode.GROUP).withGroup(source, "g").withAmount("100").calculate(source)
        assertNull(calculated.resultFor(directory(groupIds = listOf("a", "b"))))
        assertNull(calculated.resultFor(PeopleManagementState(source.people, listOf(PersonGroup("g", "Yeni", listOf("c", "a", "b"))))))
        assertNull(calculated.resultFor(PeopleManagementState(source.people)))
    }
    @Test fun repeatedCalculateDoesNotCallEngineAgainAndQueryDoesNotInvalidate() {
        val source = directory()
        val calculated = draft(source).calculate(source)
        val failing = BillSplitCalculatorAdapter { _, _ -> throw AssertionError("Engine should not run twice") }
        assertSame(calculated, calculated.calculate(source, failing))
        assertSame(calculated.resultFor(source), calculated.withQuery("Deniz").withChooser(true).resultFor(source))
    }
    @Test fun engineFailuresAreSafeAndDoNotExposeExceptionText() {
        val source = directory()
        val failure = BillSplitCalculatorAdapter { _, _ -> throw IllegalArgumentException("secret internal diagnostic") }
        val failed = draft(source).calculate(source, failure)
        assertEquals(BillSplitUiState.ENGINE_ERROR, failed.calculationError)
        assertNull(failed.resultFor(source))
        assertTrue(failed.canCalculate(source))
    }
    @Test fun malformedEngineIdentityTotalAndOverflowAreRejected() {
        val source = directory()
        val invalidEngines = listOf<BillSplitCalculatorAdapter>(
            BillSplitCalculatorAdapter { _, people -> people.reversed().map { PersonShare(it, 0L) } },
            BillSplitCalculatorAdapter { _, people -> people.map { PersonShare(it, 1L) } },
            BillSplitCalculatorAdapter { _, people -> people.map { PersonShare(it, Long.MAX_VALUE) } },
            BillSplitCalculatorAdapter { _, _ -> listOf(PersonShare(SplitParticipant("unknown"), 10000L)) }
        )
        for (engine in invalidEngines) {
            val failed = draft(source).calculate(source, engine)
            assertEquals(BillSplitUiState.ENGINE_ERROR, failed.calculationError)
            assertNull(failed.resultFor(source))
        }
    }
    @Test fun collectionsAreDetachedAndUnmodifiable() {
        val source = directory()
        val ids = mutableListOf("a", "b")
        val state = BillSplitUiState.empty().withPeople(source, ids).withAmount("1")
        ids.clear()
        assertEquals(listOf("a", "b"), state.selectedPersonIds)
        assertThrows(UnsupportedOperationException::class.java) { (state.selectedPersonIds as MutableList).clear() }
        val rows = state.calculate(source).resultFor(source)!!.rows
        assertThrows(UnsupportedOperationException::class.java) { (rows as MutableList).clear() }
    }
    @Test fun restorationKeepsDraftButNeverRestoresOldFinancialResult() {
        val source = directory()
        val state = draft(source).calculate(source)
        val restored = BillSplitUiState.restore(state.mode, state.selectedPersonIds, state.selectedGroupId, state.amountInput, state.query, false)
        assertEquals(state.selectedPersonIds, restored.selectedPersonIds)
        assertNull(restored.resultFor(source))
        assertTrue(restored.canCalculate(source))
    }
}
