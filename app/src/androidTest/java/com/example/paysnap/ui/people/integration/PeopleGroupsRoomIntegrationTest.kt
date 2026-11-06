package com.example.paysnap.ui.people.integration

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paysnap.data.local.room.database.PaySnapDatabase
import com.example.paysnap.data.local.room.persistence.PeopleRoomStore
import com.example.paysnap.domain.people.*
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.UUID

/** Every database is a uniquely named file in the test app sandbox. */
class PeopleGroupsRoomIntegrationTest {
    private lateinit var fixture: PeopleGroupsRoomFixture
    @Before fun before() { fixture = PeopleGroupsRoomFixture() }
    @After fun after() { fixture.close() }

    @Test fun emptyAndPopulatedLoadComeFromRealSQLite() = runBlocking {
        withTimeout(30_000) {
            val c = fixture.coordinator()
            assertTrue(c.initialLoad.await().succeeded)
            assertTrue(c.state.value.peopleUi.people.isEmpty())
            fixture.store.saveTransition(PeopleManagementState(), integrationSeed())
            assertTrue(c.reload().await().succeeded)
            assertEquals(3, c.state.value.peopleUi.people.size)
            assertEquals(c.state.value.peopleUi.people, c.state.value.groupsUi.people)
            assertEquals(setOf("old"), c.state.value.groupsUi.retiredGroupIds)
            assertDirectory(integrationSeed(), fixture.independentLoad())
        }
    }

    @Test fun personCreateRenameDeactivateAndReactivateCommitAndRefreshBothScreens() = runBlocking {
        withTimeout(30_000) {
            val c = fixture.coordinator(PeopleManagement { "new-person" })
            c.initialLoad.await()
            assertTrue(c.addPerson("İpek").await().succeeded)
            assertEquals("İpek", fixture.independentLoad().findPerson("new-person")!!.person.displayName)
            assertTrue(c.renamePerson("new-person", "Işıl").await().succeeded)
            assertTrue(c.setPersonActive("new-person", false).await().succeeded)
            assertFalse(fixture.independentLoad().findPerson("new-person")!!.isActive)
            assertFalse(c.state.value.groupsUi.people.single().isActive)
            assertTrue(c.setPersonActive("new-person", true).await().succeeded)
            assertEquals("Işıl", fixture.independentLoad().activePeople.single().displayName)
            assertEquals(4L, c.state.value.peopleResult!!.sequence)
            assertNull(c.state.value.groupResult)
        }
    }

    @Test fun sameNamedPeopleAndGroupsAreUpdatedByExactId() = runBlocking {
        withTimeout(30_000) {
            fixture.seed()
            val c = fixture.coordinator(); c.initialLoad.await()
            c.renamePerson("b", "Yeni Kişi").await()
            c.renameGroup("h", "Yeni Grup").await()
            val disk = fixture.independentLoad()
            assertEquals("Deniz", disk.findPerson("a")!!.person.displayName)
            assertEquals("Yeni Kişi", disk.findPerson("b")!!.person.displayName)
            assertEquals("Ev", disk.findGroup("g")!!.name)
            assertEquals("Yeni Grup", disk.findGroup("h")!!.name)
            assertEquals(listOf("a", "b"), disk.findGroup("g")!!.memberIds)
            assertEquals(c.state.value.peopleUi.people, c.state.value.groupsUi.people)
        }
    }

    @Test fun emptyAndOrderedMemberGroupsCanShareDisplayNameAndPersist() = runBlocking {
        withTimeout(30_000) {
            fixture.seed()
            var id = 0
            val c = fixture.coordinator(PeopleManagement { "new-${++id}" }); c.initialLoad.await()
            assertTrue(c.createGroup("Aynı Grup", emptyList()).await().succeeded)
            assertTrue(c.createGroup("Aynı Grup", listOf("c", "a")).await().succeeded)
            val disk = fixture.independentLoad()
            assertTrue(disk.findGroup("new-1")!!.memberIds.isEmpty())
            assertEquals(listOf("c", "a"), disk.findGroup("new-2")!!.memberIds)
            assertEquals(listOf("g", "h", "new-1", "new-2"), disk.groups.map { it.id })
        }
    }

    @Test fun membershipReplacementPreservesInactiveMemberAndRejectsReadditionAfterRemoval() = runBlocking {
        withTimeout(30_000) {
            fixture.seed(integrationSeed(bActive = false))
            val c = fixture.coordinator(); c.initialLoad.await()
            assertTrue(c.setGroupMembers("g", listOf("b", "c", "a")).await().succeeded)
            assertEquals(listOf("b", "c", "a"), fixture.independentLoad().findGroup("g")!!.memberIds)
            assertTrue(c.setGroupMembers("g", listOf("c", "a")).await().succeeded)
            assertFalse(c.setGroupMembers("g", listOf("b", "c", "a")).await().succeeded)
            assertFalse(c.setGroupMembers("h", listOf("b")).await().succeeded)
            val disk = fixture.independentLoad()
            assertEquals(listOf("c", "a"), disk.findGroup("g")!!.memberIds)
            assertTrue(disk.findGroup("h")!!.memberIds.isEmpty())
            assertEquals(setOf("old"), disk.retiredGroupIds)
        }
    }

    @Test fun invalidIntentsCannotCorruptPersistedRecords() = runBlocking {
        withTimeout(30_000) {
            fixture.seed()
            val c = fixture.coordinator(); c.initialLoad.await()
            assertFalse(c.setGroupMembers("g", listOf("a", "a")).await().succeeded)
            assertFalse(c.setGroupMembers("g", listOf("missing")).await().succeeded)
            assertFalse(c.renamePerson("missing", "Ad").await().succeeded)
            assertFalse(c.renameGroup("g", " Ad ").await().succeeded)
            assertDirectory(integrationSeed(), fixture.independentLoad())
            assertFalse(c.state.value.isSaving)
        }
    }

    @Test fun deletionPersistsTombstoneKeepsPeopleAndPreventsRetiredIdentityReuse() = runBlocking {
        withTimeout(30_000) {
            fixture.seed()
            val c = fixture.coordinator(PeopleManagement { "g" }); c.initialLoad.await()
            assertTrue(c.deleteGroup("g").await().succeeded)
            val disk = fixture.independentLoad()
            assertNull(disk.findGroup("g"))
            assertEquals(3, disk.people.size)
            assertEquals(setOf("old", "g"), disk.retiredGroupIds)
            assertFalse(c.createGroup("Reuse", emptyList()).await().succeeded)
            assertDirectory(disk, fixture.independentLoad())
        }
    }

    @Test fun staleWriteOnSecondConnectionReloadsWinnerWithoutAutomaticOverwrite() = runBlocking {
        withTimeout(30_000) {
            fixture.seed()
            val c = fixture.coordinator(); c.initialLoad.await()
            c.setPeopleQuery("Deniz"); c.setGroupQuery("Ev")
            val external = PeopleRoomStore(fixture.open())
            val old = external.load()
            external.saveTransition(old, PeopleManagement().renamePerson(old, "a", "Winner"))
            assertEquals(PeopleGroupsProblem.CONFLICT, c.renamePerson("a", "Loser").await().problem)
            assertEquals("Winner", fixture.independentLoad().findPerson("a")!!.person.displayName)
            assertEquals("Winner", c.state.value.groupsUi.people.first().displayName)
            assertFalse(c.state.value.peopleResult!!.succeeded)
            assertNull(c.state.value.groupResult)
            assertEquals("Deniz", c.state.value.peopleQuery)
            assertTrue(c.renamePerson("a", "Explicit retry").await().succeeded)
            assertEquals("Explicit retry", fixture.independentLoad().findPerson("a")!!.person.displayName)
        }
    }

    @Test fun sqliteFailureAfterDeletionRollsBackGroupMembershipAndRetiredInsertTogether() = runBlocking {
        withTimeout(30_000) {
            fixture.seed()
            val c = fixture.coordinator(); c.initialLoad.await()
            fixture.database.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER integration_abort_retire BEFORE INSERT ON retired_group_ids BEGIN SELECT RAISE(ABORT, 'test rollback'); END"
            )
            assertEquals(PeopleGroupsProblem.SAVE_FAILED, c.deleteGroup("g").await().problem)
            assertDirectory(integrationSeed(), fixture.independentLoad())
            assertNotNull(c.state.value.snapshot!!.findGroup("g"))
            assertFalse(c.state.value.isSaving)
            fixture.database.openHelper.writableDatabase.execSQL("DROP TRIGGER integration_abort_retire")
            assertTrue(c.deleteGroup("g").await().succeeded)
            assertTrue("g" in fixture.independentLoad().retiredGroupIds)
        }
    }

    @Test fun quickCrossScreenCommandsCommitSeriallyWithoutLosingEitherChange() = runBlocking {
        withTimeout(30_000) {
            fixture.seed()
            val c = fixture.coordinator(); c.initialLoad.await()
            val person = c.renamePerson("a", "Yeni Ad")
            val group = c.renameGroup("g", "Yeni Grup")
            assertTrue(person.await().succeeded); assertTrue(group.await().succeeded)
            val disk = fixture.independentLoad()
            assertEquals("Yeni Ad", disk.findPerson("a")!!.person.displayName)
            assertEquals("Yeni Grup", disk.findGroup("g")!!.name)
            assertEquals(1L, c.state.value.peopleResult!!.sequence)
            assertEquals(1L, c.state.value.groupResult!!.sequence)
        }
    }

    @Test fun closingHolderDoesNotCloseDatabaseAndFileReopenRestoresConfirmedState() = runBlocking {
        withTimeout(30_000) {
            fixture.seed(integrationSeed(bActive = false))
            val c = fixture.coordinator(); c.initialLoad.await()
            c.renamePerson("a", "Kalıcı Ad").await()
            c.setGroupMembers("g", listOf("b", "a")).await()
            c.deleteGroup("h").await()
            val expected = c.state.value.snapshot!!
            c.close()
            assertTrue(fixture.database.isOpen)
            fixture.database.close()
            val reopened = fixture.open()
            val restored = fixture.coordinator(database = reopened)
            assertTrue(restored.initialLoad.await().succeeded)
            assertDirectory(expected, PeopleRoomStore(reopened).load())
            assertEquals(listOf("b", "a"), restored.state.value.groupsUi.groups.single().memberIds)
            assertEquals(setOf("old", "h"), restored.state.value.groupsUi.retiredGroupIds)
        }
    }

    @Test fun invalidStoredDataShowsLoadFailureAndExplicitRepairRetryRecovers() = runBlocking {
        withTimeout(30_000) {
            fixture.seed()
            fixture.database.openHelper.writableDatabase.execSQL("UPDATE people SET displayName = ' bad ' WHERE id = 'a'")
            val c = fixture.coordinator()
            assertFalse(c.initialLoad.await().succeeded)
            assertTrue(c.state.value.peopleUi.loadFailed && c.state.value.groupsUi.loadFailed)
            assertFalse(c.addPerson("Blocked").await().succeeded)
            fixture.database.openHelper.writableDatabase.execSQL("UPDATE people SET displayName = 'Deniz' WHERE id = 'a'")
            assertTrue(c.reload().await().succeeded)
            assertDirectory(integrationSeed(), fixture.independentLoad())
        }
    }

    @Test fun cancellationAfterRealSqlWritesRollsBackAndReplacementHolderReloadsSafely() = runBlocking {
        withTimeout(30_000) {
            fixture.seed()
            val entered = CompletableDeferred<Unit>()
            val owner = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val storage = object : PeopleGroupsStorage {
                override suspend fun load() = fixture.store.load()
                override suspend fun saveTransition(expected: PeopleManagementState, next: PeopleManagementState) {
                    fixture.database.withTransaction {
                        fixture.store.saveTransition(expected, next)
                        entered.complete(Unit)
                        awaitCancellation() // Deterministic rollback after SQL, before the outer commit.
                    }
                }
            }
            val c = PeopleGroupsCoordinator(storage, owner)
            try {
                c.initialLoad.await()
                val pending = c.renamePerson("a", "Never committed")
                entered.await()
                owner.coroutineContext[Job]!!.cancelAndJoin()
                assertTrue(pending.isCancelled)
                assertDirectory(integrationSeed(), fixture.independentLoad())
                val replacement = fixture.coordinator(); replacement.initialLoad.await()
                assertFalse(replacement.state.value.isSaving)
                assertEquals("Deniz", replacement.state.value.peopleUi.people.first().displayName)
            } finally { c.close(); owner.cancel() }
        }
    }
}

internal fun integrationSeed(bActive: Boolean = true) = PeopleManagementState(
    listOf(ManagedPerson(Person("a", "Deniz")), ManagedPerson(Person("b", "Deniz"), bActive), ManagedPerson(Person("c", "İpek"))),
    listOf(PersonGroup("g", "Ev", listOf("a", "b")), PersonGroup("h", "Ev")), setOf("old")
)

internal fun assertDirectory(expected: PeopleManagementState, actual: PeopleManagementState) {
    assertEquals(expected.people, actual.people)
    assertEquals(expected.groups.map { Triple(it.id, it.name, it.memberIds) }, actual.groups.map { Triple(it.id, it.name, it.memberIds) })
    assertEquals(expected.retiredGroupIds, actual.retiredGroupIds)
}

internal class PeopleGroupsRoomFixture : AutoCloseable {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "paysnap-integration-6-3-${UUID.randomUUID()}.db"
    private val databases = mutableListOf<PaySnapDatabase>()
    private val coordinators = mutableListOf<PeopleGroupsCoordinator>()
    private val job = SupervisorJob()
    val scope = CoroutineScope(job + Dispatchers.Default)
    val database = open()
    val store = PeopleRoomStore(database)

    fun open(): PaySnapDatabase = Room.databaseBuilder(context, PaySnapDatabase::class.java, name)
        .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING).build().also { databases.add(it) }

    fun coordinator(service: PeopleManagement = PeopleManagement(), database: PaySnapDatabase = this.database) =
        PeopleGroupsCoordinator(PeopleRoomStore(database), scope, service).also { coordinators.add(it) }

    suspend fun seed(state: PeopleManagementState = integrationSeed()) {
        // Existing passive membership must have a valid history: add while active, then deactivate.
        val active = PeopleManagementState(state.people.map { it.copy(isActive = true) }, state.groups, state.retiredGroupIds)
        store.saveTransition(PeopleManagementState(), active)
        if (active.people != state.people) store.saveTransition(active, state)
    }
    suspend fun independentLoad(): PeopleManagementState = PeopleRoomStore(open()).load()

    override fun close() {
        coordinators.forEach { it.close() }
        runBlocking { job.cancelAndJoin() }
        databases.forEach { it.close() }
        context.deleteDatabase(name)
    }
}
