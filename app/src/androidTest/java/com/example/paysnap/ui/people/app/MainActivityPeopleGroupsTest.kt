package com.example.paysnap.ui.people.app

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.pressBack
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paysnap.MainActivity
import com.example.paysnap.MainNavigationViewModel
import com.example.paysnap.data.local.room.database.PaySnapDatabase
import com.example.paysnap.data.local.room.persistence.PeopleRoomStore
import com.example.paysnap.domain.model.ParsedReceipt
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.people.integration.PeopleGroupsCoordinator
import com.example.paysnap.ui.people.integration.PeopleGroupsProblem
import com.example.paysnap.ui.testing.hideVisibleDialogIme
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Real launcher Activity + production route + real SQLite, with isolated file-backed DI. */
class MainActivityPeopleGroupsTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val name = "paysnap-launcher-test-${UUID.randomUUID()}.db"
    private val databases = CopyOnWriteArrayList<PaySnapDatabase>()
    private val models = mutableListOf<PeopleGroupsAppViewModel>()
    private val opens = AtomicInteger()
    private var scenario: ActivityScenario<MainActivity>? = null
    private lateinit var model: PeopleGroupsAppViewModel
    private lateinit var productionBefore: Map<String, String>

    @Before fun before() { productionBefore = productionFingerprint() }

    @After fun after() {
        closeActivity()
        databases.forEach { it.close() }
        require(name.startsWith("paysnap-launcher-test-"))
        context.deleteDatabase(name) // Only this test's UUID database; never app data/production DB.
        assertEquals("Launcher tests must not touch production SQLite files", productionBefore, productionFingerprint())
    }

    @Test fun realHomeEntryTabsAndSystemBackKeepScannerActions() {
        launch(); assertHome()
        enter()
        compose.onNodeWithTag("integration-groups-tab").performClick()
        compose.onNodeWithTag("group-create").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithTag("integration-people-tab").performClick()
        compose.onNodeWithTag("people-add").assertIsDisplayed()
        systemBack()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("app-people-groups-entry").fetchSemanticsNodes().size == 1 }
        compose.onNodeWithTag("app-people-groups-route").assertDoesNotExist()
        assertHome()
        assertEquals(1, opens.get())
    }

    @Test fun personCreatedFromLauncherIsCommittedBeforeReturnAndAppearsInGroup() {
        launch(); enter(); addPerson("İpek")
        val saved = disk().people.single().person
        assertEquals("İpek", saved.displayName)
        compose.onNodeWithTag("app-people-groups-back").performClick(); assertHome(); enter()
        person("person-${saved.id}").assertIsDisplayed()
        compose.onNodeWithTag("integration-groups-tab").performClick()
        compose.onNodeWithTag("group-create").performClick()
        form("group-name-input").performTextInput("Arkadaşlar")
        hideDialogIme()
        form("candidate-${saved.id}").performClick()
        form("selected-${saved.id}").assertIsDisplayed()
        compose.onNodeWithTag("group-save").performClick()
        waitFor { coordinator().state.value.groupResult?.sequence == 1L }
        compose.onNodeWithTag("group-editor").assertDoesNotExist()
        assertEquals(listOf(saved.id), disk().groups.single().memberIds)
        assertEquals(1, opens.get())
    }

    @Test fun groupRenameMembershipOrderAndDeletePersistThroughRealRoute() {
        seed(); launch(); enter(); groups()
        group("group-members-g").performClick()
        form("member-up-b").performClick()
        form("member-remove-a").performClick()
        form("candidate-c").performClick()
        compose.onNodeWithTag("group-save").performClick()
        waitFor { coordinator().state.value.groupResult?.sequence == 1L }
        assertEquals(listOf("b", "c"), disk().findGroup("g")!!.memberIds)
        group("group-menu-g").performClick(); compose.onNodeWithText("Adı değiştir").performClick()
        form("group-name-input").performTextReplacement("Yeni Ev"); hideDialogIme()
        compose.onNodeWithTag("group-save").performClick()
        waitFor { coordinator().state.value.groupResult?.sequence == 2L }
        assertEquals("Yeni Ev", disk().findGroup("g")!!.name)
        group("group-menu-g").performClick(); compose.onNodeWithText("Grubu sil").performClick()
        compose.onNodeWithTag("group-save").performClick()
        waitFor { coordinator().state.value.groupResult?.sequence == 3L }
        assertNull(disk().findGroup("g"))
        assertTrue("g" in disk().retiredGroupIds)
        assertNotNull(disk().findGroup("h"))
        assertEquals(3, disk().people.size)
    }

    @Test fun duplicateNamesUseExactIdsAndInactiveMembershipRemainsValid() {
        seed(); launch(); enter()
        person("edit-b").performClick()
        compose.onNodeWithTag("person-name-input").performTextReplacement("Yeni Deniz"); hideDialogIme()
        compose.onNodeWithTag("person-save").performClick()
        waitFor { coordinator().state.value.peopleResult?.sequence == 1L }
        assertEquals("Deniz", disk().findPerson("a")!!.person.displayName)
        assertEquals("Yeni Deniz", disk().findPerson("b")!!.person.displayName)
        person("menu-b").performClick(); compose.onNodeWithText("Pasifleştir").performClick()
        compose.onNodeWithTag("confirm-deactivate").performClick()
        waitFor { coordinator().state.value.peopleResult?.sequence == 2L }
        assertFalse(disk().findPerson("b")!!.isActive)
        assertEquals(listOf("a", "b"), disk().findGroup("g")!!.memberIds)
        groups(); group("group-inactive-g").assertIsDisplayed()
        group("group-members-h").performClick()
        form("candidate-b").assertIsNotEnabled()
        compose.onNodeWithText("Vazgeç").performClick()
        compose.onNodeWithTag("integration-people-tab").performClick()
        person("menu-b").performClick(); compose.onNodeWithText("Yeniden etkinleştir").performClick()
        waitFor { coordinator().state.value.peopleResult?.sequence == 3L }
        assertTrue(disk().findPerson("b")!!.isActive)
    }

    @Test fun activityRecreationRetainsDatabaseCoordinatorAndDialogDraft() {
        launch(); enter(); addPerson("Kayıtlı")
        val originalModel = model
        val originalCoordinator = coordinator()
        compose.onNodeWithTag("people-add").performClick()
        compose.onNodeWithTag("person-name-input").performTextInput("Korunan Taslak")
        scenario!!.recreate()
        scenario!!.onActivity { activity ->
            assertSame(originalModel, ViewModelProvider(activity)[PeopleGroupsAppViewModel::class.java])
        }
        compose.onNodeWithTag("person-name-input").assertTextContains("Korunan Taslak").performClick()
        assertSame(originalCoordinator, coordinator())
        assertEquals(1, opens.get())
        hideDialogIme(); compose.onNodeWithTag("person-save").performClick()
        waitFor { coordinator().state.value.peopleResult?.sequence == 2L }
        assertEquals(listOf("Kayıtlı", "Korunan Taslak"), disk().people.map { it.person.displayName })
    }

    @Test fun finishedActivityClosesOwnerAndNewActivityReloadsSameDiskIds() {
        seed(); launch(); enter()
        val original = coordinator()
        val ids = disk().people.map { it.person.id }
        closeActivity()
        assertTrue(databases.none { it.isOpen })
        launch(); enter()
        assertNotSame(original, coordinator())
        assertEquals(ids, disk().people.map { it.person.id })
        assertEquals(listOf("a", "b"), disk().findGroup("g")!!.memberIds)
        assertEquals(2, opens.get())
    }

    @Test fun sqliteFailureKeepsDraftAndRetryCommitsWithoutInventingSuccess() {
        launch(); enter()
        io { independent { it.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER launcher_abort BEFORE INSERT ON people BEGIN SELECT RAISE(ABORT, 'fixture'); END") } }
        compose.onNodeWithTag("people-add").performClick()
        compose.onNodeWithTag("person-name-input").performTextInput("Gerçek Taslak"); hideDialogIme()
        compose.onNodeWithTag("person-save").performClick()
        waitFor { coordinator().state.value.peopleResult?.sequence == 1L }
        assertEquals(PeopleGroupsProblem.SAVE_FAILED, coordinator().state.value.problem)
        compose.onNodeWithTag("person-name-input").assertTextContains("Gerçek Taslak")
        assertTrue(disk().people.isEmpty())
        io { independent { it.openHelper.writableDatabase.execSQL("DROP TRIGGER launcher_abort") } }
        compose.onNodeWithTag("person-save").assertIsEnabled().performClick()
        waitFor { coordinator().state.value.peopleResult?.sequence == 2L }
        compose.onNodeWithTag("person-name-dialog").assertDoesNotExist()
        assertEquals("Gerçek Taslak", disk().people.single().person.displayName)
    }

    @Test fun databaseOpeningFailureHasARealRetryRoute() {
        val attempts = AtomicInteger()
        launch {
            if (attempts.incrementAndGet() == 1) error("isolated opening failure")
            openOwnerDatabase()
        }
        enter(awaitReady = false)
        compose.waitUntil(10_000) { model.state.value == PeopleGroupsAppState.Unavailable }
        compose.onNodeWithTag("app-people-groups-unavailable").assertIsDisplayed()
        compose.onNodeWithTag("app-people-groups-retry").performClick()
        ready()
        compose.onNodeWithTag("people-add").assertIsEnabled()
        assertEquals(2, attempts.get())
    }

    @Test fun leavingDuringDatabaseOpeningDoesNotBlockMainAndClosesLateDatabase() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        launch {
            entered.countDown()
            check(release.await(15, TimeUnit.SECONDS))
            openOwnerDatabase()
        }
        try {
            assertTrue(entered.await(10, TimeUnit.SECONDS))
            enter(awaitReady = false)
            compose.onNodeWithTag("app-people-groups-opening").assertIsDisplayed()
            compose.onNodeWithTag("app-people-groups-back").performClick(); assertHome()
            scenario!!.close(); scenario = null
        } finally { release.countDown() }
        io { withTimeout(15_000) { model.awaitClosed() } }
        assertEquals(1, opens.get())
        assertTrue(databases.none { it.isOpen })
    }

    @Test fun dialogSystemBackDoesNotLeaveRouteOrWriteDraft() {
        launch(); enter()
        compose.onNodeWithTag("people-add").performClick()
        compose.onNodeWithTag("person-name-input").performTextInput("Vazgeçilen")
        hideDialogIme()
        onView(isRoot()).inRoot(isDialog()).perform(pressBack())
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("person-name-dialog").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithTag("app-people-groups-route").assertIsDisplayed()
        assertTrue(disk().people.isEmpty())
        compose.onNodeWithTag("app-people-groups-back").performClick(); assertHome()
    }

    @Test fun existingVerificationRouteAndItsBackStillReturnToScanner() {
        launch(); enter()
        compose.onNodeWithTag("app-people-groups-back").performClick()
        scenario!!.onActivity { activity ->
            ViewModelProvider(activity)[MainNavigationViewModel::class.java]
                .navigateToVerification(ParsedReceipt(merchantName = "Navigation Fixture"), null)
        }
        compose.onNodeWithText("Adisyonu Doğrula").assertIsDisplayed()
        compose.onNodeWithTag("app-people-groups-entry").assertDoesNotExist()
        compose.onNodeWithContentDescription("Geri Dön").performClick()
        assertHome()
    }

    private fun launch(factory: () -> PaySnapDatabase = ::openOwnerDatabase) {
        val activity = ActivityScenario.launch(MainActivity::class.java)
        scenario = activity
        activity.onActivity {
            // Same standard class key as Compose viewModel(); no production global override.
            model = ViewModelProvider(it, PeopleGroupsAppViewModel.factory(factory))[PeopleGroupsAppViewModel::class.java]
            models.add(model)
        }
    }

    private fun openOwnerDatabase(): PaySnapDatabase {
        opens.incrementAndGet()
        return Room.databaseBuilder(context, PaySnapDatabase::class.java, name).build().also { databases.add(it) }
    }

    private fun closeActivity() {
        scenario?.close(); scenario = null
        models.forEach { owner -> io { withTimeout(15_000) { owner.awaitClosed() } } }
    }

    private fun enter(awaitReady: Boolean = true) {
        compose.onNodeWithTag("app-people-groups-entry").performClick()
        if (awaitReady) ready()
        compose.onNodeWithTag("app-people-groups-route").assertIsDisplayed()
    }

    private fun ready() { waitFor {
        (model.state.value as? PeopleGroupsAppState.Ready)?.coordinator?.state?.value?.let {
            it.snapshot != null && !it.isLoading && !it.loadFailed
        } == true
    } }
    private fun coordinator(): PeopleGroupsCoordinator = (model.state.value as PeopleGroupsAppState.Ready).coordinator
    private fun waitFor(condition: () -> Boolean) { compose.waitUntil(15_000, condition); compose.waitForIdle() }
    private fun groups() { compose.onNodeWithTag("integration-groups-tab").performClick() }
    private fun person(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("people-list").performScrollToNode(hasTestTag(tag)); return compose.onNodeWithTag(tag)
    }
    private fun group(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("groups-list").performScrollToNode(hasTestTag(tag)); return compose.onNodeWithTag(tag)
    }
    private fun form(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("group-form-list").performScrollToNode(hasTestTag(tag)); return compose.onNodeWithTag(tag)
    }
    private fun addPerson(name: String) {
        val sequence = coordinator().state.value.peopleResult?.sequence ?: 0L
        compose.onNodeWithTag("people-add").performClick()
        compose.onNodeWithTag("person-name-input").performTextInput(name); hideDialogIme()
        compose.onNodeWithTag("person-save").performClick()
        waitFor { coordinator().state.value.peopleResult?.sequence == sequence + 1L }
        assertTrue(coordinator().state.value.peopleResult!!.succeeded)
        compose.onNodeWithTag("person-name-dialog").assertDoesNotExist()
    }
    private fun assertHome() {
        compose.onNodeWithTag("app-people-groups-entry").assertIsDisplayed()
        compose.onNodeWithText("PaySnap").assertIsDisplayed()
        compose.onNodeWithText("Kamera ile Adisyon Tara").assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithText("Galeriden Fotoğraf Seç").assertIsDisplayed().assertHasClickAction()
    }
    private fun hideDialogIme() {
        compose.hideVisibleDialogIme()
    }
    private fun systemBack() {
        onView(isRoot()).perform(pressBack())
    }
    private fun seed() { io { independent { database ->
        PeopleRoomStore(database).saveTransition(PeopleManagementState(), PeopleManagementState(
            listOf(ManagedPerson(Person("a", "Deniz")), ManagedPerson(Person("b", "Deniz")), ManagedPerson(Person("c", "İpek"))),
            listOf(PersonGroup("g", "Ev", listOf("a", "b")), PersonGroup("h", "Ev"))
        ))
    } } }
    private fun disk(): PeopleManagementState = io { independent { PeopleRoomStore(it).load() } }
    private suspend fun <T> independent(action: suspend (PaySnapDatabase) -> T): T {
        val database = Room.databaseBuilder(context, PaySnapDatabase::class.java, name).build()
        return try { action(database) } finally { database.close() }
    }
    private fun <T> io(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { withTimeout(30_000) { block() } }
    private fun productionFingerprint(): Map<String, String> = listOf("", "-wal", "-shm").mapNotNull { suffix ->
        val file = context.getDatabasePath(PeopleGroupsAppViewModel.DATABASE_NAME + suffix)
        if (!file.exists()) null else suffix to MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }
    }.toMap()
}
