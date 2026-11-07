package com.example.paysnap.ui.split.items

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paysnap.data.local.room.database.PaySnapDatabase
import com.example.paysnap.data.local.room.persistence.PeopleRoomStore
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.people.integration.PeopleGroupsCoordinator
import com.example.paysnap.ui.testing.hideVisibleDialogIme
import com.example.paysnap.ui.theme.PaySnapTheme
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The only database constructed here is a disposable, uniquely named instrumentation fixture. */
class ItemSplitRoomBridgeTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "item-split-test-${UUID.randomUUID()}.db"
    private val owner = SupervisorJob()
    private lateinit var db: PaySnapDatabase
    private lateinit var store: PeopleRoomStore
    private lateinit var coordinator: PeopleGroupsCoordinator

    @Before fun setUp() = runBlocking {
        db = Room.databaseBuilder(context, PaySnapDatabase::class.java, name).build()
        store = PeopleRoomStore(db)
        store.saveTransition(PeopleManagementState(), PeopleManagementState(listOf(
            ManagedPerson(Person("disk-a", "Deniz")), ManagedPerson(Person("disk-b", "İpek"))
        ), listOf(PersonGroup("disk-group", "Veritabanındaki grup", listOf("disk-b", "disk-a")))))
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

    @Test fun realRoomGroupOrderAndStatusFeedReadOnlyUi() {
        compose.setContent { PaySnapTheme { ItemSplitFromPeopleGroups(coordinator) } }
        scroll("item-people").performClick()
        compose.onNodeWithTag("item-mode-group").performScrollTo().performClick()
        compose.onNodeWithTag("split-group-disk-group").performScrollTo().performClick()
        compose.onNodeWithTag("item-selection-save").performClick()
        scroll("item-add").performClick()
        compose.onNodeWithTag("item-name").performScrollTo().performClick().performTextInput("Ortak ürün")
        compose.onNodeWithTag("item-price").performScrollTo().performTextInput("0,01")
        compose.hideVisibleDialogIme()
        compose.onNodeWithTag("item-save").performClick()
        compose.onNodeWithTag("item-list").performScrollToNode(hasText("Atamayı düzenle"))
        compose.onNodeWithText("Atamayı düzenle").performClick()
        compose.onNodeWithTag("item-allocation-SHARED").performScrollTo().performClick()
        compose.onNodeWithTag("split-choice-disk-a").performScrollTo().performClick()
        compose.onNodeWithTag("split-choice-disk-b").performScrollTo().performClick()
        compose.onNodeWithTag("item-allocation-save").performClick()
        compose.onNodeWithTag("item-calculate").performClick()
        scroll("item-share-disk-b").assertTextEquals("0,01 TL")
        scroll("item-share-disk-a").assertTextEquals("0,00 TL")
        val before = runBlocking { store.load() }
        assertEquals(listOf("disk-b", "disk-a"), before.findGroup("disk-group")!!.memberIds)
        assertEquals(2, before.activePeople.size)
        assertNull(coordinator.state.value.peopleResult)
        assertNull(coordinator.state.value.groupResult)

        assertTrue(runBlocking { withTimeout(30000) { coordinator.setPersonActive("disk-b", false).await().succeeded } })
        compose.waitForIdle()
        compose.onNodeWithTag("item-result").assertDoesNotExist()
        compose.onNodeWithTag("item-calculate").assertIsNotEnabled()
        scroll("item-people").assertIsEnabled()
        scroll("item-validation").assertTextEquals("Bu grupta pasif kişi bulunuyor. Hesap bölüştürmek için grubu düzenlemelisin.")
        assertFalse(runBlocking { store.load().findPerson("disk-b")!!.isActive })
    }

    private fun scroll(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("item-list").performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag)
    }
}
