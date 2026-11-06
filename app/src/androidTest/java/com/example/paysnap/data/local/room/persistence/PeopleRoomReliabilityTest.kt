package com.example.paysnap.data.local.room.persistence

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteTableLockedException
import android.util.Log
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.paysnap.data.local.room.entity.GroupMembershipEntity
import com.example.paysnap.data.local.room.entity.PersonEntity
import com.example.paysnap.domain.calculator.BillSplitCalculator
import com.example.paysnap.domain.people.PeopleManagement
import com.example.paysnap.domain.people.PeopleManagementState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PeopleRoomReliabilityTest {
    private lateinit var fixture: RoomReliabilityFixture
    private val empty = PeopleManagementState()
    private val service = PeopleManagement { "new" }

    @Before fun createFixture() { fixture = RoomReliabilityFixture() }
    @After fun disposeFixture() { fixture.close() }

    @Test fun independentInstancesSeeCompleteCommittedChangesInBothDirections() = runBlocking {
        withTimeout(30_000) {
            val a = PeopleRoomStore(fixture.open())
            val b = PeopleRoomStore(fixture.open())
            val initial = reliabilitySeed()
            a.saveTransition(empty, initial)
            assertReliabilityState(initial, b.load())
            val next = service.deactivatePerson(service.deleteGroup(service.renamePerson(initial, "a", "Changed"), "h"), "a")
            b.saveTransition(initial, next)
            assertReliabilityState(next, a.load())
            val final = service.createGroup(next, "New", listOf("b", "c"))
            a.saveTransition(next, final)
            assertReliabilityState(final, b.load())
        }
    }

    @Test fun staleStateOnAnotherInstanceCannotUndoWinnerAndCanRecoverAfterReload() = runBlocking {
        withTimeout(30_000) {
            val a = PeopleRoomStore(fixture.open())
            val b = PeopleRoomStore(fixture.open())
            a.saveTransition(empty, reliabilitySeed())
            val seenA = a.load()
            val seenB = b.load()
            val winner = service.renamePerson(seenA, "a", "Winner")
            a.saveTransition(seenA, winner)
            expectReliabilityFailure(PeopleStateConflictException::class.java) {
                b.saveTransition(seenB, service.removeMember(seenB, "g", "a"))
            }
            assertReliabilityState(winner, b.load())
            val refreshed = b.load()
            val next = service.removeMember(refreshed, "g", "a")
            b.saveTransition(refreshed, next)
            assertReliabilityState(next, a.load())
        }
    }

    private enum class WriteOutcome { COMMITTED, CONFLICT, BUSY, LOCKED }

    @Test fun coordinatedWritersOnSeparateInstancesNeverSilentlyOverwriteEachOther() = runBlocking {
        withTimeout(60_000) {
            val a = PeopleRoomStore(fixture.open())
            val b = PeopleRoomStore(fixture.open())
            a.saveTransition(empty, reliabilitySeed())
            repeat(5) { round ->
                val expected = a.load()
                assertReliabilityState(expected, b.load()) // Open/warm both physical connections.
                val targets = listOf(service.renamePerson(expected, "a", "Person $round"),
                    service.renameGroup(expected, "g", "Group $round"))
                val outcomes = coroutineScope {
                    val ready = Channel<Unit>(2)
                    val start = CompletableDeferred<Unit>()
                    val tasks = listOf(a, b).mapIndexed { index, store -> async(Dispatchers.Default) {
                        ready.send(Unit)
                        start.await()
                        try {
                            store.saveTransition(expected, targets[index])
                            WriteOutcome.COMMITTED
                        } catch (_: PeopleStateConflictException) { WriteOutcome.CONFLICT
                        } catch (_: SQLiteDatabaseLockedException) { WriteOutcome.BUSY
                        } catch (_: SQLiteTableLockedException) { WriteOutcome.LOCKED }
                    } }
                    repeat(2) { ready.receive() }
                    start.complete(Unit)
                    tasks.awaitAll().also { ready.close() }
                }
                Log.i("PaySnapReliability", "RACE run=${fixture.name} round=$round outcomes=$outcomes")
                val winners = outcomes.indices.filter { outcomes[it] == WriteOutcome.COMMITTED }
                assertTrue("Two stale writes must never both commit", winners.size <= 1)
                val actual = a.load()
                if (winners.isEmpty()) {
                    assertTrue(outcomes.all { it == WriteOutcome.BUSY || it == WriteOutcome.LOCKED })
                    assertReliabilityState(expected, actual)
                } else {
                    assertReliabilityState(targets[winners.single()], actual)
                }
                assertReliabilityState(actual, b.load())
                val recovered = service.renamePerson(actual, "d", "Recovery $round")
                b.saveTransition(actual, recovered)
                assertReliabilityState(recovered, a.load())
            }
        }
    }

    @Test fun foreignKeyAndUniqueRollbackLeaveDatabaseUsableForNextSave() = runBlocking {
        withTimeout(30_000) {
            val database = fixture.open()
            val store = PeopleRoomStore(database)
            var current = reliabilitySeed()
            store.saveTransition(empty, current)
            repeat(2) { failureKind ->
                expectReliabilityFailure(SQLiteConstraintException::class.java) {
                    database.withTransaction {
                        database.peopleDao().renamePerson("a", "Rolled back")
                        if (failureKind == 0) database.peopleDao().insertMemberships(listOf(GroupMembershipEntity("missing", "a", 0)))
                        else database.peopleDao().insertPerson(PersonEntity("a", "Duplicate", true, 99))
                    }
                }
                assertReliabilityState(current, store.load())
                val next = service.renameGroup(current, "g", "Recovered $failureKind")
                store.saveTransition(current, next)
                current = next
                assertReliabilityState(current, store.load())
            }
        }
    }

    @Test fun rejectedTransitionDoesNotPoisonNextValidTransaction() = runBlocking {
        withTimeout(30_000) {
            val store = PeopleRoomStore(fixture.open())
            val current = reliabilitySeed()
            store.saveTransition(empty, current)
            val missingTombstone = PeopleManagementState(current.people, current.groups.drop(1), current.retiredGroupIds)
            expectReliabilityFailure(IllegalArgumentException::class.java) { store.saveTransition(current, missingTombstone) }
            assertReliabilityState(current, store.load())
            val valid = service.deleteGroup(current, "g")
            store.saveTransition(current, valid)
            assertReliabilityState(valid, store.load())
        }
    }

    @Test fun ordinalOverflowStillAllowsLaterRenameAndReload() = runBlocking {
        withTimeout(30_000) {
            val database = fixture.open()
            database.peopleDao().insertPerson(PersonEntity("a", "Name", true, Long.MAX_VALUE))
            val store = PeopleRoomStore(database)
            val current = store.load()
            expectReliabilityFailure(ArithmeticException::class.java) { store.saveTransition(current, service.createPerson(current, "New")) }
            assertReliabilityState(current, store.load())
            val next = service.renamePerson(current, "a", "Recovered")
            store.saveTransition(current, next)
            assertReliabilityState(next, store.load())
            assertEquals(Long.MAX_VALUE, database.peopleDao().person("a")!!.position)
        }
    }

    @Test fun cancellingActiveTransactionRollsBackAndReleasesResourcesForNextSave() = runBlocking {
        withTimeout(30_000) {
            val database = fixture.open()
            val store = PeopleRoomStore(database)
            val current = reliabilitySeed()
            store.saveTransition(empty, current)
            val written = CompletableDeferred<Unit>()
            val transaction = launch(Dispatchers.Default) {
                database.withTransaction {
                    database.peopleDao().renamePerson("a", "Cancelled")
                    written.complete(Unit)
                    awaitCancellation()
                }
            }
            try { written.await() } finally { transaction.cancelAndJoin() }
            assertTrue(transaction.isCancelled)
            assertReliabilityState(current, store.load())
            val next = service.renamePerson(current, "a", "Recovered")
            store.saveTransition(current, next)
            assertReliabilityState(next, store.load())
        }
    }

    @Test fun cancellingQueuedSaveNeverWritesAndQueueRemainsUsable() = runBlocking {
        withTimeout(30_000) {
            val database = fixture.open()
            val store = PeopleRoomStore(database)
            val current = reliabilitySeed()
            store.saveTransition(empty, current)
            val acquired = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val holder = launch(Dispatchers.Default) {
                database.withTransaction {
                    database.peopleDao().renamePerson("a", "Holder")
                    acquired.complete(Unit)
                    release.await()
                }
            }
            try {
                acquired.await()
                // UNDISPATCHED runs until withTransaction suspends behind the held transaction.
                val queued = async(start = CoroutineStart.UNDISPATCHED) {
                    store.saveTransition(current, service.renamePerson(current, "d", "Must not appear"))
                }
                assertFalse(queued.isCompleted)
                queued.cancelAndJoin()
                assertTrue(queued.isCancelled)
            } finally {
                release.complete(Unit)
                holder.join()
            }
            val committed = service.renamePerson(current, "a", "Holder")
            assertReliabilityState(committed, store.load())
            val next = service.renamePerson(committed, "d", "Queue recovered")
            store.saveTransition(committed, next)
            assertReliabilityState(next, store.load())
        }
    }

    @Test fun deterministicLongTraceMaintainsCompleteStateAndObservesLatency() = runBlocking {
        withTimeout(120_000) {
            val store = PeopleRoomStore(fixture.open())
            val timings = ReliabilityTimings(fixture.name)
            var nextId = 0
            val commands = PeopleManagement { "trace-${++nextId}" }
            var current = empty
            var transitions = 0
            suspend fun step(operation: String, change: (PeopleManagementState) -> PeopleManagementState) {
                val next = change(current)
                timings.measure(operation) { store.saveTransition(current, next) }
                current = next
                assertReliabilityState(current, timings.measure("load") { store.load() })
                val personIds = current.people.map { it.person.id }
                val allIds = personIds + current.groups.map { it.id } + current.retiredGroupIds
                assertEquals(allIds.size, allIds.toSet().size)
                for (group in current.groups) {
                    assertTrue(group.memberIds.all { it in personIds })
                    assertEquals(group.memberIds.size, group.memberIds.toSet().size)
                }
                transitions++
            }
            repeat(40) { index -> step("createPerson") { commands.createPerson(it, "Person $index") } }
            val ids = current.people.map { it.person.id }
            repeat(4) { index -> step("createGroup") { commands.createGroup(it, "Group $index", ids.drop(index * 10).take(10)) } }
            val groupIds = current.groups.map { it.id }
            repeat(12) { round ->
                val id = ids[round]
                val group = groupIds[round % groupIds.size]
                step("update") { commands.renamePerson(it, id, "Renamed $round") }
                step("update") { commands.deactivatePerson(it, id) }
                step("update") { commands.activatePerson(it, id) }
                step("update") { commands.renameGroup(it, group, "Renamed group $round") }
                val member = current.findGroup(group)!!.memberIds.first()
                step("membership") { commands.removeMember(it, group, member) }
                step("membership") { commands.addMember(it, group, member) }
            }
            repeat(6) { round ->
                step("createGroup") { commands.createGroup(it, "Temporary $round", ids.take(3)) }
                val id = current.groups.last().id
                step("tombstone") { commands.deleteGroup(it, id) }
            }
            assertEquals(128, transitions)
            assertEquals(40, current.people.size)
            assertEquals(4, current.groups.size)
            assertEquals(6, current.retiredGroupIds.size)
            for (group in current.groups) {
                val shares = BillSplitCalculator.splitEqually(10_001L, current.participantsForGroup(group.id))
                assertEquals(group.memberIds, shares.map { it.participant.id })
                assertEquals(10_001L, shares.fold(0L) { sum, share -> Math.addExact(sum, share.amountKurus) })
            }
            timings.report()
        }
    }

    @Test fun repeatedReopenPreservesTombstonesInactivePeopleAndCalculatorIdentity() = runBlocking {
        withTimeout(60_000) {
            var database = fixture.open()
            var store = PeopleRoomStore(database)
            val initial = reliabilitySeed()
            store.saveTransition(empty, initial)
            var current = service.deactivatePerson(service.deleteGroup(initial, "h"), "a")
            store.saveTransition(initial, current)
            val retired = mutableSetOf("retired", "h")
            val expectedIds = listOf("b", "c", "d")
            val expectedAmounts = listOf(3_334L, 3_333L, 3_333L)
            repeat(3) { round ->
                fixture.closeConnections()
                database = fixture.open()
                store = PeopleRoomStore(database)
                assertReliabilityState(current, store.load())
                assertFalse(store.load().findPerson("a")!!.isActive)
                for (id in retired) assertTrue(database.peopleDao().members(id).isEmpty())
                val id = "cycle-$round"
                val created = PeopleManagement { id }.createGroup(current, "Calculator $round", expectedIds)
                store.saveTransition(current, created)
                current = created
                fixture.closeConnections()
                database = fixture.open()
                store = PeopleRoomStore(database)
                assertReliabilityState(current, store.load())
                val shares = BillSplitCalculator.splitEqually(10_000L, store.load().participantsForGroup(id))
                assertEquals(expectedIds, shares.map { it.participant.id })
                assertEquals(expectedAmounts, shares.map { it.amountKurus })
                assertEquals(10_000L, shares.sumOf { it.amountKurus })
                expectReliabilityFailure(IllegalArgumentException::class.java) {
                    PeopleManagement { "h" }.createGroup(store.load(), "Reused")
                }
                val changed = service.renamePerson(service.deleteGroup(current, id), "b", "Same name changed $round")
                store.saveTransition(current, changed)
                current = changed
                retired.add(id)
                assertEquals(retired, store.load().retiredGroupIds)
            }
            fixture.closeConnections()
            store = PeopleRoomStore(fixture.open())
            assertReliabilityState(current, store.load())
            assertEquals(retired, store.load().retiredGroupIds)
        }
    }
}
