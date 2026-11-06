package com.example.paysnap.ui.people.integration

import com.example.paysnap.data.local.room.persistence.PeopleStateConflictException
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.people.PeopleFilter
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PeopleGroupsCoordinatorTest {
    @Test fun initialLoadPublishesBothProjectionsOnlyAfterReadCompletes() = runTest {
        val disk = MemoryStorage(seed())
        disk.readGate = CompletableDeferred()
        withCoordinator(disk) { c ->
            runCurrent()
            assertTrue(c.state.value.isLoading)
            assertNull(c.state.value.snapshot)
            c.setPeopleQuery("Deniz"); c.setPeopleFilter(PeopleFilter.INACTIVE); c.setGroupQuery("Ev")
            disk.readGate!!.complete(Unit)
            assertTrue(c.initialLoad.await().succeeded)
            assertEquals(listOf("a", "b"), c.state.value.peopleUi.people.map { it.id })
            assertEquals(c.state.value.peopleUi.people, c.state.value.groupsUi.people)
            assertEquals("Deniz", c.state.value.peopleUi.query)
            assertEquals(PeopleFilter.INACTIVE, c.state.value.peopleUi.filter)
            assertEquals(setOf("old"), c.state.value.groupsUi.retiredGroupIds)
        }
    }

    @Test fun emptyDatabaseIsSuccessfulButFailedReadIsNotFakeEmptySuccess() = runTest {
        val disk = MemoryStorage()
        disk.readError = IllegalStateException("private database error")
        withCoordinator(disk) { c ->
            assertFalse(c.initialLoad.await().succeeded)
            assertTrue(c.state.value.peopleUi.loadFailed)
            assertTrue(c.state.value.groupsUi.loadFailed)
            assertNull(c.state.value.snapshot)
            assertFalse(c.addPerson("Ece").await().succeeded)
            assertEquals(0, disk.writes)
            disk.readError = null
            assertTrue(c.reload().await().succeeded)
            assertFalse(c.state.value.loadFailed)
            assertTrue(c.state.value.peopleUi.people.isEmpty())
        }
    }

    @Test fun saveDoesNotPublishUncommittedDataAndCompletionContainsSameSnapshot() = runTest {
        val disk = MemoryStorage()
        withCoordinator(disk) { c ->
            c.initialLoad.await()
            val publications = mutableListOf<PeopleGroupsIntegrationState>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { c.state.collect { publications.add(it) } }
            disk.writeGate = CompletableDeferred()
            val result = c.addPerson("İpek")
            runCurrent()
            assertTrue(c.state.value.peopleUi.isSaving && c.state.value.groupsUi.isSaving)
            assertTrue(c.state.value.peopleUi.people.isEmpty())
            assertNull(c.state.value.peopleResult)
            c.setPeopleQuery("İp"); c.setPeopleFilter(PeopleFilter.ACTIVE)
            disk.writeGate!!.complete(Unit)
            assertTrue(result.await().succeeded)
            val completed = publications.first { it.peopleResult?.succeeded == true }
            assertEquals("İpek", completed.peopleUi.people.single().displayName)
            assertEquals(completed.peopleUi.people, completed.groupsUi.people)
            assertEquals(disk.saved.people, completed.snapshot!!.people)
            assertEquals("İp", completed.peopleQuery)
            assertFalse(completed.isSaving)
        }
    }

    @Test fun renameAndStatusUseIdAndRefreshGroupPeopleWithoutLosingMemberships() = runTest {
        withCoordinator(MemoryStorage(seed())) { c ->
            c.initialLoad.await()
            assertTrue(c.renamePerson("b", "Işıl").await().succeeded)
            assertEquals(listOf("Deniz", "Işıl"), c.state.value.groupsUi.people.map { it.displayName })
            assertTrue(c.setPersonActive("b", false).await().succeeded)
            assertFalse(c.state.value.groupsUi.people.last().isActive)
            assertEquals(listOf("a", "b"), c.state.value.groupsUi.groups.single().memberIds)
            assertTrue(c.setPersonActive("b", true).await().succeeded)
            assertTrue(c.state.value.peopleUi.people.last().isActive)
        }
    }

    @Test fun validationFailureAcknowledgesOnlyItsChannelAndNeverWrites() = runTest {
        val disk = MemoryStorage(seed())
        withCoordinator(disk) { c ->
            c.initialLoad.await()
            assertFalse(c.renamePerson("missing", "Ad").await().succeeded)
            assertEquals(1L, c.state.value.peopleResult!!.sequence)
            assertNull(c.state.value.groupResult)
            assertFalse(c.createGroup(" ", emptyList()).await().succeeded)
            assertEquals(1L, c.state.value.groupResult!!.sequence)
            assertEquals(1L, c.state.value.peopleResult!!.sequence)
            assertEquals(0, disk.writes)
        }
    }

    @Test fun rapidRequestsAreSerializedAgainstLatestCommittedSnapshot() = runTest {
        val disk = MemoryStorage()
        withCoordinator(disk) { c ->
            c.initialLoad.await()
            disk.writeGate = CompletableDeferred()
            val one = c.addPerson("Aynı")
            val two = c.addPerson("Aynı")
            runCurrent()
            assertEquals(1, disk.writes)
            disk.writeGate!!.complete(Unit)
            assertTrue(one.await().succeeded); assertTrue(two.await().succeeded)
            assertEquals(listOf("id-1", "id-2"), disk.saved.people.map { it.person.id })
            assertEquals(1, disk.expectedStates.last().people.size)
            assertEquals(2L, c.state.value.peopleResult!!.sequence)
        }
    }

    @Test fun queuedListInputsAreDetachedBeforeCallerMutatesThem() = runTest {
        withCoordinator(MemoryStorage(seed())) { c ->
            c.initialLoad.await()
            val ids = mutableListOf("b", "a")
            val result = c.setGroupMembers("g", ids)
            ids.clear()
            assertTrue(result.await().succeeded)
            assertEquals(listOf("b", "a"), c.state.value.groupsUi.groups.single().memberIds)
        }
    }

    @Test fun conflictReloadsWinnerFailsRequestAndRejectsQueuedOldIntentWithoutRetry() = runTest {
        val disk = MemoryStorage(seed())
        withCoordinator(disk) { c ->
            c.initialLoad.await()
            c.setPeopleQuery("Deniz"); c.setGroupQuery("Ev")
            disk.saved = PeopleManagement().renamePerson(disk.saved, "a", "Winner")
            disk.writeError = PeopleStateConflictException()
            val first = c.renamePerson("a", "Loser")
            val queued = c.renameGroup("g", "Old intent")
            assertEquals(PeopleGroupsProblem.CONFLICT, first.await().problem)
            assertEquals(PeopleGroupsProblem.STALE_REQUEST, queued.await().problem)
            assertEquals(1, disk.writes)
            assertEquals("Winner", c.state.value.peopleUi.people.first().displayName)
            assertEquals(c.state.value.peopleUi.people, c.state.value.groupsUi.people)
            assertEquals("Ev", disk.saved.groups.single().name)
            assertEquals("Deniz", c.state.value.peopleQuery)
            disk.writeError = null
            assertTrue(c.renamePerson("a", "Explicit retry").await().succeeded)
            assertEquals(2L, c.state.value.peopleResult!!.sequence)
        }
    }

    @Test fun conflictReloadFailureBlocksWritesUntilExplicitSuccessfulReload() = runTest {
        val disk = MemoryStorage(seed())
        withCoordinator(disk) { c ->
            c.initialLoad.await()
            disk.writeError = PeopleStateConflictException()
            disk.readError = IllegalStateException()
            assertEquals(PeopleGroupsProblem.RELOAD_FAILED, c.deleteGroup("g").await().problem)
            assertTrue(c.state.value.loadFailed)
            assertFalse(c.state.value.isSaving)
            assertEquals(PeopleGroupsProblem.NOT_LOADED, c.addPerson("Blocked").await().problem)
            assertEquals(1, disk.writes)
            disk.readError = null; disk.writeError = null
            assertTrue(c.reload().await().succeeded)
            assertTrue(c.renameGroup("g", "Recovered").await().succeeded)
        }
    }

    @Test fun saveFailureKeepsConfirmedStateFinishesAndAllowsRetryWithoutLeakingException() = runTest {
        val disk = MemoryStorage(seed())
        withCoordinator(disk) { c ->
            c.initialLoad.await()
            disk.writeError = IllegalStateException("SQL details should stay private")
            assertFalse(c.deleteGroup("g").await().succeeded)
            assertEquals(1, c.state.value.groupsUi.groups.size)
            assertFalse(c.state.value.isSaving)
            assertFalse(c.state.value.problem!!.message.contains("SQL details"))
            disk.writeError = null
            assertTrue(c.deleteGroup("g").await().succeeded)
            assertTrue(c.state.value.groupsUi.groups.isEmpty())
            assertEquals(setOf("old", "g"), c.state.value.groupsUi.retiredGroupIds)
        }
    }

    @Test fun operationCancellationWithLiveOwnerReloadsAndAcknowledgesFailure() = runTest {
        val disk = MemoryStorage(seed())
        withCoordinator(disk) { c ->
            c.initialLoad.await()
            disk.writeError = CancellationException("operation only")
            assertEquals(PeopleGroupsProblem.CANCELLED, c.renamePerson("a", "Not committed").await().problem)
            assertFalse(c.state.value.isSaving)
            assertFalse(c.state.value.peopleResult!!.succeeded)
            assertEquals("Deniz", c.state.value.peopleUi.people.first().displayName)
            disk.writeError = null
            assertTrue(c.renamePerson("a", "Retry").await().succeeded)
        }
    }

    @Test fun ownerCancellationCancelsPendingRepliesAndReplacementHolderLoadsDisk() = runTest {
        val disk = MemoryStorage()
        val owner = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val c = PeopleGroupsCoordinator(disk, owner, dispatcher = StandardTestDispatcher(testScheduler))
        c.initialLoad.await()
        disk.writeGate = CompletableDeferred()
        val active = c.addPerson("A")
        val queued = c.addPerson("B")
        runCurrent()
        owner.cancel(); runCurrent()
        assertTrue(active.isCancelled); assertTrue(queued.isCancelled)
        assertTrue(disk.saved.people.isEmpty())
        disk.writeGate = null
        withCoordinator(disk) { replacement ->
            replacement.initialLoad.await()
            assertFalse(replacement.state.value.isSaving)
            assertTrue(replacement.state.value.peopleUi.people.isEmpty())
        }
    }

    @Test fun closingCoordinatorDoesNotCancelBorrowedOwnerScope() = runTest {
        val disk = MemoryStorage()
        val c = PeopleGroupsCoordinator(disk, this, dispatcher = StandardTestDispatcher(testScheduler))
        c.initialLoad.await(); c.close(); runCurrent()
        assertTrue(currentCoroutineContext().isActive)
        assertTrue(c.addPerson("Closed").isCancelled)
        assertEquals(0, disk.writes)
    }

    @Test fun unexpectedIdGeneratorFailureDoesNotKillWorkerOrLeaveSavingStuck() = runTest {
        var fails = true
        val service = PeopleManagement { if (fails) error("Generator failed") else "recovered-id" }
        withCoordinator(MemoryStorage(), service) { c ->
            c.initialLoad.await()
            assertFalse(c.addPerson("Ece").await().succeeded)
            assertFalse(c.state.value.isSaving)
            fails = false
            assertTrue(c.addPerson("Ece").await().succeeded)
            assertEquals(2L, c.state.value.peopleResult!!.sequence)
        }
    }

    @Test fun reloadPreservesQueriesFiltersAndDoesNotInventMutationCompletion() = runTest {
        withCoordinator(MemoryStorage(seed())) { c ->
            c.initialLoad.await()
            c.setPeopleQuery("İpek"); c.setPeopleFilter(PeopleFilter.INACTIVE); c.setGroupQuery("EV")
            c.reload().await()
            assertEquals("İpek", c.state.value.peopleUi.query)
            assertEquals(PeopleFilter.INACTIVE, c.state.value.peopleUi.filter)
            assertEquals("EV", c.state.value.groupsUi.query)
            assertNull(c.state.value.peopleResult); assertNull(c.state.value.groupResult)
        }
    }

    private suspend fun TestScope.withCoordinator(
        disk: MemoryStorage,
        service: PeopleManagement? = null,
        block: suspend (PeopleGroupsCoordinator) -> Unit
    ) {
        var id = 0
        val c = PeopleGroupsCoordinator(disk, this, service ?: PeopleManagement { "id-${++id}" }, StandardTestDispatcher(testScheduler))
        try { block(c) } finally { c.close() }
    }

    private fun seed() = PeopleManagementState(
        listOf(ManagedPerson(Person("a", "Deniz")), ManagedPerson(Person("b", "Deniz"))),
        listOf(PersonGroup("g", "Ev", listOf("a", "b"))), setOf("old")
    )

    /** JVM scheduling/failure fixture only; real persistence is covered on Android. */
    private class MemoryStorage(var saved: PeopleManagementState = PeopleManagementState()) : PeopleGroupsStorage {
        var readGate: CompletableDeferred<Unit>? = null
        var writeGate: CompletableDeferred<Unit>? = null
        var readError: Exception? = null
        var writeError: Exception? = null
        var writes = 0
        val expectedStates = mutableListOf<PeopleManagementState>()
        override suspend fun load(): PeopleManagementState {
            readGate?.await()
            readError?.let { throw it }
            return saved
        }
        override suspend fun saveTransition(expected: PeopleManagementState, next: PeopleManagementState) {
            writes++
            expectedStates.add(expected)
            writeGate?.await()
            writeError?.let { throw it }
            saved = next
        }
    }
}
