package com.example.paysnap.data.local.room.persistence

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paysnap.data.local.contract.toStorageSnapshot
import com.example.paysnap.data.local.room.database.PaySnapDatabase
import com.example.paysnap.data.local.room.entity.GroupEntity
import com.example.paysnap.data.local.room.entity.GroupMembershipEntity
import com.example.paysnap.data.local.room.entity.PersonEntity
import com.example.paysnap.data.local.room.entity.RetiredGroupIdEntity
import com.example.paysnap.domain.calculator.BillSplitCalculator
import com.example.paysnap.domain.people.ManagedPerson
import com.example.paysnap.domain.people.PeopleManagement
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.domain.people.Person
import com.example.paysnap.domain.people.PersonGroup
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Real Android SQLite/Room tests. All writes are confined to test databases. */
@RunWith(AndroidJUnit4::class)
class PeopleRoomStoreInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fixtureName = "paysnap-b-store-test-${UUID.randomUUID()}.db"
    private lateinit var database: PaySnapDatabase
    private lateinit var store: PeopleRoomStore
    private val empty = PeopleManagementState()
    private val service = PeopleManagement { "new" }

    @Before fun open() {
        database = Room.databaseBuilder(context, PaySnapDatabase::class.java, fixtureName).build()
        store = PeopleRoomStore(database)
    }

    @After fun close() {
        try { if (::database.isInitialized) database.close() }
        finally {
            check(fixtureName.startsWith("paysnap-b-store-test-"))
            context.deleteDatabase(fixtureName)
        }
    }

    @Test fun emptyAndPopulatedDirectoryRoundTripThroughRealTables() = runBlocking {
        assertTrue(store.load().people.isEmpty())
        val original = seed()
        store.saveTransition(empty, original)
        assertState(original, store.load())
        assertEquals(listOf("a", "b", "c"), database.peopleDao().people().map { it.id })
        assertEquals(listOf("g", "h"), database.peopleDao().groups().map { it.id })
        assertEquals(listOf("b", "a"), database.peopleDao().members("g").map { it.personId })
        assertEquals(listOf("retired"), database.peopleDao().retiredGroupIds().map { it.id })
        val shares = BillSplitCalculator.splitEqually(101L, store.load().participantsForGroup("g"))
        assertEquals(listOf("b", "a"), shares.map { it.participant.id })
        assertEquals(listOf(51L, 50L), shares.map { it.amountKurus })
    }

    @Test fun renameAndStatusUpdatePreservePositionsMembershipsAndOldFinancialSnapshot() = runBlocking {
        val original = seed()
        store.saveTransition(empty, original)
        val memberships = database.peopleDao().memberships()
        val beforePerson = database.peopleDao().person("a")!!
        val shares = BillSplitCalculator.splitEqually(101L, original.participantsForGroup("g"))
        val next = service.deactivatePerson(service.renamePerson(original, "a", "Updated"), "a")
        store.saveTransition(original, next)
        assertEquals(beforePerson.copy(displayName = "Updated", isActive = false), database.peopleDao().person("a"))
        assertEquals(memberships, database.peopleDao().memberships())
        expect(IllegalArgumentException::class.java) { store.load().participantsForGroup("g") }
        val active = service.activatePerson(next, "a")
        store.saveTransition(next, active)
        assertEquals(shares, BillSplitCalculator.splitEqually(101L, store.load().participantsForGroup("g")))
    }

    @Test fun renameGroupAndReplaceOnlyItsMembershipOrderWithoutUniqueCollision() = runBlocking {
        val original = seed()
        store.saveTransition(empty, original)
        val other = database.peopleDao().members("h")
        val parent = database.peopleDao().group("g")!!
        val reordered = service.addMember(service.removeMember(original, "g", "b"), "g", "b")
        val renamed = service.renameGroup(reordered, "g", "Renamed")
        store.saveTransition(original, renamed)
        assertEquals(parent.copy(name = "Renamed"), database.peopleDao().group("g"))
        assertEquals(listOf("a", "b"), database.peopleDao().members("g").map { it.personId })
        assertEquals(other, database.peopleDao().members("h"))
        assertState(renamed, store.load())
    }

    @Test fun deletingGroupCascadesOnlyMembershipsAndPersistsTombstone() = runBlocking {
        val original = seed()
        store.saveTransition(empty, original)
        val people = database.peopleDao().people()
        val other = database.peopleDao().members("h")
        val next = service.deleteGroup(original, "g")
        store.saveTransition(original, next)
        assertEquals(null, database.peopleDao().group("g"))
        assertTrue(database.peopleDao().members("g").isEmpty())
        assertEquals(people, database.peopleDao().people())
        assertEquals(other, database.peopleDao().members("h"))
        assertEquals(setOf("retired", "g"), store.load().retiredGroupIds)
        val unsafeReuse = PeopleManagementState(next.people, next.groups + PersonGroup("g", "Reused"), setOf("retired"))
        expect(IllegalArgumentException::class.java) { store.saveTransition(next, unsafeReuse) }
        assertState(next, store.load())
    }

    @Test fun inactiveMemberCanStayButCannotBeNewlyAddedElsewhere() = runBlocking {
        val original = seed()
        store.saveTransition(empty, original)
        val inactive = service.deactivatePerson(original, "a")
        store.saveTransition(original, inactive)
        val nextGroups = listOf(inactive.groups.first(), PersonGroup("h", "Other", listOf("a", "c")))
        val invalid = PeopleManagementState(inactive.people, nextGroups, inactive.retiredGroupIds)
        expect(IllegalArgumentException::class.java) { store.saveTransition(inactive, invalid) }
        assertState(inactive, store.load())
        assertEquals(listOf("b", "a"), database.peopleDao().members("g").map { it.personId })
    }

    @Test fun staleTransitionIsRejectedWithoutUndoingEarlierRename() = runBlocking {
        val original = seed()
        store.saveTransition(empty, original)
        val renamed = service.renamePerson(original, "a", "Updated")
        store.saveTransition(original, renamed)
        val stale = service.removeMember(original, "g", "a")
        expect(PeopleStateConflictException::class.java) { store.saveTransition(original, stale) }
        assertState(renamed, store.load())
    }

    @Test fun twoConcurrentTransitionsFromSameStateHaveExactlyOneWinner() = runBlocking {
        val original = seed()
        store.saveTransition(empty, original)
        val options = listOf(service.renamePerson(original, "a", "Updated"), service.deactivatePerson(original, "b"))
        val results = coroutineScope {
            options.map { next -> async(Dispatchers.Default) {
                try {
                    store.saveTransition(original, next)
                    true
                } catch (_: PeopleStateConflictException) { false }
            } }.awaitAll()
        }
        assertEquals(1, results.count { it })
        assertState(options[results.indexOf(true)], store.load())
    }

    @Test fun missingReferencesAndReferencedPersonDeletionAreRejectedBySQLite() = runBlocking {
        store.saveTransition(empty, seed())
        val dao = database.peopleDao()
        expect(SQLiteConstraintException::class.java) { dao.insertMemberships(listOf(GroupMembershipEntity("g", "missing", 10))) }
        expect(SQLiteConstraintException::class.java) { dao.insertMemberships(listOf(GroupMembershipEntity("missing", "a", 0))) }
        // Constraint probe on an isolated in-memory fixture, not a production delete API.
        expect(SQLiteConstraintException::class.java) {
            database.openHelper.writableDatabase.execSQL("DELETE FROM people WHERE id = 'a'")
        }
        assertState(seed(), store.load())
    }

    @Test fun abortConstraintsNeverReplaceExistingParentsOrSilentlyDropRows() = runBlocking {
        val original = seed()
        store.saveTransition(empty, original)
        val dao = database.peopleDao()
        expect(SQLiteConstraintException::class.java) { dao.insertPerson(PersonEntity("a", "Imposter", true, 99)) }
        expect(SQLiteConstraintException::class.java) { dao.insertPerson(PersonEntity("other", "Other", true, 0)) }
        expect(SQLiteConstraintException::class.java) { dao.insertGroup(GroupEntity("other", "Other", 0)) }
        expect(SQLiteConstraintException::class.java) { dao.insertGroup(GroupEntity("g", "Imposter", 99)) }
        expect(SQLiteConstraintException::class.java) { dao.insertMemberships(listOf(GroupMembershipEntity("g", "a", 99))) }
        expect(SQLiteConstraintException::class.java) { dao.insertMemberships(listOf(GroupMembershipEntity("g", "c", 0))) }
        expect(SQLiteConstraintException::class.java) { dao.insertRetiredGroupId(RetiredGroupIdEntity("retired")) }
        assertState(original, store.load())
    }

    @Test fun transactionRollsBackEarlierInsertAfterLaterForeignKeyFailure() = runBlocking {
        val original = seed()
        store.saveTransition(empty, original)
        expect(SQLiteConstraintException::class.java) {
            database.withTransaction {
                database.peopleDao().insertPerson(PersonEntity("new", "New", true, 99))
                database.peopleDao().insertMemberships(listOf(GroupMembershipEntity("missing", "new", 0)))
            }
        }
        assertEquals(null, database.peopleDao().person("new"))
        assertState(original, store.load())
    }

    @Test fun cancellationRollsBackEarlierUpdate() = runBlocking {
        val original = seed()
        store.saveTransition(empty, original)
        expect(CancellationException::class.java) {
            database.withTransaction {
                database.peopleDao().renamePerson("a", "Cancelled")
                throw CancellationException("Injected cancellation")
            }
        }
        assertState(original, store.load())
    }

    @Test fun invalidTransitionLeavesNoNewPersonOrPartialDeletion() = runBlocking {
        val original = seed()
        store.saveTransition(empty, original)
        val invalid = PeopleManagementState(original.people + ManagedPerson(Person("new", "New")),
            original.groups.filterNot { it.id == "g" }, original.retiredGroupIds)
        expect(IllegalArgumentException::class.java) { store.saveTransition(original, invalid) }
        assertEquals(null, database.peopleDao().person("new"))
        assertState(original, store.load())
    }

    @Test fun corruptedRawPositionsAndGlobalIdsFailClosedOnLoad() = runBlocking {
        val dao = database.peopleDao()
        dao.insertPerson(PersonEntity("a", "Name", true, -1)) // SQL has no nonnegative CHECK.
        expect(IllegalArgumentException::class.java) { store.load() }
        database.openHelper.writableDatabase.execSQL("UPDATE people SET position = 0 WHERE id = 'a'")
        assertEquals(1, store.load().people.size)
        // Use the separate empty groups table to demonstrate that PKs are not global.
        dao.insertGroup(GroupEntity("a", "Group", 0))
        expect(IllegalArgumentException::class.java) { store.load() }
        assertEquals(1, dao.people().size)
        assertEquals(1, dao.groups().size)
    }

    @Test fun deletingMaximumPositionGroupAllowsSafeAppendAndRetainsOthers() = runBlocking {
        val dao = database.peopleDao()
        dao.insertGroup(GroupEntity("g", "First", 7))
        dao.insertGroup(GroupEntity("last", "Last", Long.MAX_VALUE))
        val original = store.load()
        val next = service.createGroup(service.deleteGroup(original, "last"), "New")
        store.saveTransition(original, next)
        assertEquals(listOf(7L, 8L), dao.groups().map { it.position })
        assertTrue("last" in store.load().retiredGroupIds)
    }

    @Test fun noOpAndRenameRetainSparsePhysicalOrdinals() = runBlocking {
        val dao = database.peopleDao()
        dao.insertPerson(PersonEntity("a", "Name", true, Long.MAX_VALUE))
        dao.insertGroup(GroupEntity("g", "Group", 9))
        val original = store.load()
        store.saveTransition(original, original)
        val next = service.renamePerson(original, "a", "Updated")
        store.saveTransition(original, next)
        assertEquals(Long.MAX_VALUE, dao.person("a")!!.position)
        assertEquals(9L, dao.group("g")!!.position)
        expect(ArithmeticException::class.java) { store.saveTransition(next, service.createPerson(next, "New")) }
        assertState(next, store.load())
    }

    @Test fun fileDatabaseReopensWithPeopleMembershipOrderStatusAndRetiredIds() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "paysnap-b-test-${UUID.randomUUID()}.db"
        var fileDatabase: PaySnapDatabase? = null
        try {
            fileDatabase = Room.databaseBuilder(context, PaySnapDatabase::class.java, name).build()
            val fileStore = PeopleRoomStore(fileDatabase)
            val original = seed()
            fileStore.saveTransition(empty, original)
            val next = service.deactivatePerson(service.deleteGroup(original, "h"), "a")
            fileStore.saveTransition(original, next)
            fileDatabase.close()
            fileDatabase = Room.databaseBuilder(context, PaySnapDatabase::class.java, name).build()
            assertState(next, PeopleRoomStore(fileDatabase).load())
            assertEquals(listOf("b", "a"), fileDatabase.peopleDao().members("g").map { it.personId })
            assertFalse(fileDatabase.peopleDao().person("a")!!.isActive)
        } finally {
            fileDatabase?.close()
            context.deleteDatabase(name)
        }
    }

    private fun seed() = PeopleManagementState(
        listOf(ManagedPerson(Person("a", "Ahmet")), ManagedPerson(Person("b", "Mehmet")), ManagedPerson(Person("c", "Ayşe"))),
        listOf(PersonGroup("g", "Group", listOf("b", "a")), PersonGroup("h", "Other", listOf("c"))), setOf("retired")
    )

    private fun assertState(expected: PeopleManagementState, actual: PeopleManagementState) {
        val first = expected.toStorageSnapshot()
        val second = actual.toStorageSnapshot()
        assertEquals(first.people, second.people)
        assertEquals(first.groups, second.groups)
        assertEquals(first.memberships, second.memberships)
        assertEquals(expected.retiredGroupIds, actual.retiredGroupIds)
    }

    private suspend fun <T : Throwable> expect(type: Class<T>, block: suspend () -> Unit) {
        try {
            block()
        } catch (failure: Throwable) {
            if (type.isInstance(failure)) return
            throw failure
        }
        throw AssertionError("Expected ${type.simpleName}")
    }
}
