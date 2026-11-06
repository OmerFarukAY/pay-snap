package com.example.paysnap.ui.split

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paysnap.data.local.room.database.PaySnapDatabase
import com.example.paysnap.data.local.room.persistence.PeopleRoomStore
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.people.integration.PeopleGroupsCoordinator
import com.example.paysnap.ui.theme.PaySnapTheme
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Real SQLite + coordinator read-only adapter, on a uniquely named disposable test DB. */
class BillSplitRoomBridgeTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "split-ui-test-${UUID.randomUUID()}.db"
    private val owner = SupervisorJob()
    private lateinit var db: PaySnapDatabase
    private lateinit var store: PeopleRoomStore
    private lateinit var coordinator: PeopleGroupsCoordinator

    @Before fun setUp() = runBlocking {
        db = Room.databaseBuilder(context, PaySnapDatabase::class.java, name).build()
        store = PeopleRoomStore(db)
        store.saveTransition(PeopleManagementState(), PeopleManagementState(listOf(
            ManagedPerson(Person("disk-a", "Veritabanından Deniz")), ManagedPerson(Person("disk-b", "Veritabanından İpek"))
        ), listOf(PersonGroup("disk-group", "Kalıcı Grup", listOf("disk-b", "disk-a")))))
        coordinator = PeopleGroupsCoordinator(store, CoroutineScope(owner + Dispatchers.IO))
        assertTrue(withTimeout(30000) { coordinator.initialLoad.await().succeeded })
    }

    @After fun tearDown() = runBlocking {
        if (::coordinator.isInitialized) coordinator.close()
        owner.cancelAndJoin()
        if (::db.isInitialized) db.close()
        context.deleteDatabase(name)
        Unit
    }

    @Test fun realRoomPeopleReachCalculatorWithoutMutatingPersistentDirectory() {
        show()
        scroll("split-choice-disk-b").performClick()
        scroll("split-choice-disk-a").performClick()
        amount("0,01")
        compose.onNodeWithTag("split-calculate").performClick()
        scroll("split-share-disk-b").assertTextEquals("0,01 TL")
        scroll("split-share-disk-a").assertTextEquals("0,00 TL")
        val loaded = runBlocking { store.load() }
        assertEquals(listOf("disk-a", "disk-b"), loaded.activePeople.map { it.id })
        assertEquals(listOf("disk-b", "disk-a"), loaded.findGroup("disk-group")!!.memberIds)
        assertNull(coordinator.state.value.peopleResult)
        assertNull(coordinator.state.value.groupResult)
    }

    @Test fun externalRoomStatusUpdateInvalidatesOldGroupCalculation() {
        show()
        scroll("split-mode-group").performClick()
        scroll("split-group-disk-group").performClick()
        amount("100")
        compose.onNodeWithTag("split-calculate").performClick()
        scroll("split-totals").assertIsDisplayed()
        assertTrue(runBlocking { withTimeout(30000) { coordinator.setPersonActive("disk-b", false).await().succeeded } })
        compose.waitForIdle()
        compose.onNodeWithTag("split-totals").assertDoesNotExist()
        scroll("split-selection-error").assertTextEquals(INACTIVE_GROUP_MESSAGE)
        compose.onNodeWithTag("split-calculate").assertIsNotEnabled()
        val loaded = runBlocking { store.load() }
        assertFalse(loaded.findPerson("disk-b")!!.isActive)
        assertEquals(listOf("disk-b", "disk-a"), loaded.findGroup("disk-group")!!.memberIds)
    }

    private fun show() { compose.setContent { PaySnapTheme { BillSplitFromPeopleGroups(coordinator) } } }
    private fun scroll(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("split-list").performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag)
    }
    private fun amount(value: String) {
        scroll("split-amount").performTextReplacement(value)
        compose.onNodeWithTag("split-amount").performImeAction()
    }
}
