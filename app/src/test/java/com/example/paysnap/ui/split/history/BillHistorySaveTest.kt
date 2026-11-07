package com.example.paysnap.ui.split.history

import com.example.paysnap.domain.calculator.ItemAllocation
import com.example.paysnap.domain.history.BillHistoryRecord
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.split.BillSplitUiState
import com.example.paysnap.ui.split.adjustments.BillAdjustmentUiState
import com.example.paysnap.ui.split.items.ItemSplitUiState
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BillHistorySaveTest {
    private val directory = PeopleManagementState(listOf(
        ManagedPerson(Person("a", "Ahmet")), ManagedPerson(Person("b", "Ayşe")), ManagedPerson(Person("c", "Can"))))

    private fun equal(amount: String = "100") = BillSplitUiState.empty()
        .withPeople(directory, listOf("c", "a", "b")).withAmount(amount).calculate(directory)

    private fun items() = ItemSplitUiState.empty().let { it.withSelection(it.selection.withPeople(directory, listOf("b", "a"))) }
        .saveProduct("x", "Ortak", "100", "3").assign(directory, "x", ItemAllocation.Shared(listOf("a", "b")))
        .saveProduct("y", "Adet", "10", "3").assign(directory, "y", ItemAllocation.Quantities(mapOf("a" to 1, "b" to 2)))
        .withAdjustments(BillAdjustmentUiState("10", "5")).calculate(directory)

    @Test fun equalSnapshotMatchesVisibleRemainderAndHasZeroPolicies() {
        val draft = equal()
        val snapshot = BillHistorySaveRequest.equal(draft, directory)!!.snapshot("id", 12)
        assertEquals(listOf("c", "a", "b"), snapshot.participants.map { it.person.id })
        assertEquals(listOf(3334L, 3333L, 3333L), snapshot.participants.map { it.amounts.netKurus })
        assertNull(snapshot.discountPolicy.adjustment); assertNull(snapshot.tipPolicy.adjustment)
        assertEquals(10000L, snapshot.totals.netKurus)
        assertEquals(12L, snapshot.createdAtEpochMillis)
    }

    @Test fun itemSnapshotMatchesEveryVisiblePersonAmountAndPolicy() {
        val draft = items(); val visible = draft.financialResultFor(directory)!!
        val record = BillHistorySaveRequest.items(draft, directory)!!.snapshot("id", 1)
        assertEquals(visible.personShares.map { it.amounts.netKurus }, record.participants.map { it.amounts.netKurus })
        assertEquals(visible.discountPolicy, record.discountPolicy); assertEquals(visible.tipPolicy, record.tipPolicy)
        assertEquals(10500L, record.totals.netKurus)
        assertEquals(listOf(10000L, 1000L), record.items.map { it.lineTotalKurus })
        assertEquals(listOf(2, 1), record.items[1].shares.map { it.quantity })
    }

    @Test fun incompleteOrChangedEqualInputsCannotCreateRequest() {
        assertNull(BillHistorySaveRequest.equal(BillSplitUiState.empty(), directory))
        assertNull(BillHistorySaveRequest.equal(equal().withAmount("101"), directory))
        assertNull(BillHistorySaveRequest.equal(equal().withPeople(directory, listOf("a")), directory))
    }

    @Test fun incompleteOrChangedItemsAndAdjustmentsCannotCreateRequest() {
        assertNull(BillHistorySaveRequest.items(items().clearAssignment("x"), directory))
        assertNull(BillHistorySaveRequest.items(items().saveProduct("x", "Ortak", "100", "4"), directory))
        assertNull(BillHistorySaveRequest.items(items().withAdjustments(BillAdjustmentUiState("1", "2")), directory))
        val free = ItemSplitUiState.empty().let { it.withSelection(it.selection.withPeople(directory, listOf("a"))) }
            .saveProduct("free", "Ücretsiz", "0", "2").assign(directory, "free", ItemAllocation.Quantities(mapOf("a" to 1)))
        assertNull(BillHistorySaveRequest.items(free.calculate(directory), directory))
    }

    @Test fun renamedInactiveOrDeletedPersonInvalidatesCapturedRequest() {
        val requests = listOf(BillHistorySaveRequest.equal(equal(), directory)!!, BillHistorySaveRequest.items(items(), directory)!!)
        val renamed = PeopleManagementState(directory.people.map { if (it.person.id == "a") ManagedPerson(Person("a", "Yeni")) else it })
        val inactive = PeopleManagementState(directory.people.map { if (it.person.id == "a") ManagedPerson(it.person, false) else it })
        val deleted = PeopleManagementState(directory.people.filterNot { it.person.id == "a" })
        for (request in requests) {
            assertTrue(request.isCurrent(directory))
            assertFalse(request.isCurrent(renamed)); assertFalse(request.isCurrent(inactive)); assertFalse(request.isCurrent(deleted))
        }
    }

    @Test fun identityAndTimeAreCreatedOnlyOnExplicitSaveAndNotOnDoubleTap() = runTest {
        val gate = CompletableDeferred<Unit>(); val written = mutableListOf<BillHistoryRecord>()
        var ids = 0; var times = 0
        val saver = BillHistorySaver(backgroundScope, { _, record -> gate.await(); written.add(record) },
            newId = { "id-${++ids}" }, now = { ++times; 123L })
        val request = BillHistorySaveRequest.equal(equal(), directory)!!
        assertEquals(BillHistorySaveStatus.Idle, saver.stateFor(request).value)
        assertEquals(0, ids); assertEquals(0, times)
        saver.save(request); saver.save(request)
        assertEquals(BillHistorySaveStatus.Saving, saver.stateFor(request).value)
        runCurrent(); assertTrue(written.isEmpty())
        gate.complete(Unit); runCurrent()
        assertEquals(1, written.size); assertEquals(1, ids); assertEquals(1, times)
        assertEquals(BillHistorySaveStatus.Saved("id-1"), saver.stateFor(request).value)
        saver.save(request); runCurrent(); assertEquals(1, written.size)
    }

    @Test fun databaseFailureIsNotSuccessAndRetryKeepsExactRecordIdAndTime() = runTest {
        var fail = true; var ids = 0; val attempts = mutableListOf<BillHistoryRecord>()
        val saver = BillHistorySaver(backgroundScope, { _, record ->
            attempts.add(record); if (fail) error("sensitive SQL/path details")
        }, newId = { "id-${++ids}" }, now = { 321L })
        val request = BillHistorySaveRequest.equal(equal(), directory)!!
        saver.save(request); runCurrent()
        val failure = saver.stateFor(request).value as BillHistorySaveStatus.Failed
        assertFalse(failure.message.contains("sensitive"))
        fail = false; saver.save(request); runCurrent()
        assertSame(attempts[0], attempts[1]); assertEquals(1, ids)
        assertEquals(BillHistorySaveStatus.Saved("id-1"), saver.stateFor(request).value)
    }

    @Test fun staleDirectoryFailureHasActionableMessageAndNoWrite() = runTest {
        val saver = BillHistorySaver(backgroundScope, { _, _ -> require(false) }, { "id" }, { 1L })
        val request = BillHistorySaveRequest.equal(equal(), directory)!!
        saver.save(request); runCurrent()
        assertTrue((saver.stateFor(request).value as BillHistorySaveStatus.Failed).message.contains("yeniden hesapla"))
    }

    @Test fun newCalculationWithSameInputsCanSaveAsNewRecordAndTabsStayIndependent() = runTest {
        val records = mutableListOf<BillHistoryRecord>(); var ids = 0
        val saver = BillHistorySaver(backgroundScope, { _, record -> records.add(record) }, { "id-${++ids}" }, { 1L })
        val equal = equal(); val first = BillHistorySaveRequest.equal(equal, directory)!!
        saver.save(first); runCurrent()
        val sameResult = BillHistorySaveRequest.equal(equal.withQuery("a"), directory)!!
        assertEquals(BillHistorySaveStatus.Saved("id-1"), saver.stateFor(sameResult).value)
        val item = BillHistorySaveRequest.items(items(), directory)!!
        assertEquals(BillHistorySaveStatus.Idle, saver.stateFor(item).value)
        saver.save(item); saver.save(BillHistorySaveRequest.equal(equal(), directory)!!); runCurrent()
        assertEquals(3, records.size); assertEquals(3, records.map { it.id }.distinct().size)
        assertNotNull(equal.resultFor(directory))
    }

    @Test fun acceptedSaveUsesFrozenSnapshotWhileUserStartsAnotherCalculation() = runTest {
        val gate = CompletableDeferred<Unit>(); val records = mutableListOf<BillHistoryRecord>()
        val saver = BillHistorySaver(backgroundScope, { _, record -> gate.await(); records.add(record) }, { "id" }, { 1L })
        val draft = equal(); val request = BillHistorySaveRequest.equal(draft, directory)!!
        saver.save(request); runCurrent()
        val next = draft.withAmount("200").calculate(directory)
        gate.complete(Unit); runCurrent()
        assertEquals(10000L, records.single().totals.netKurus)
        assertEquals(20000L, next.resultFor(directory)!!.totalKurus)
        assertEquals(BillHistorySaveStatus.Idle, saver.stateFor(BillHistorySaveRequest.equal(next, directory)!!).value)
    }

    @Test fun retryComparisonRejectsDifferentAmountsNamesAndProductAllocations() {
        val first = BillHistorySaveRequest.equal(equal(), directory)!!.snapshot("id", 1)
        assertTrue(sameHistorySnapshot(first, BillHistorySaveRequest.equal(equal(), directory)!!.snapshot("id", 1)))
        assertFalse(sameHistorySnapshot(first, BillHistorySaveRequest.equal(equal("101"), directory)!!.snapshot("id", 1)))
        assertFalse(sameHistorySnapshot(first, BillHistorySaveRequest.items(items(), directory)!!.snapshot("id", 1)))
        assertFalse(sameHistorySnapshot(first, BillHistorySaveRequest.equal(equal(), directory)!!.snapshot("id", 2)))
    }
}
