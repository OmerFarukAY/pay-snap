package com.example.paysnap.ui.split.app

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.pressBack
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paysnap.AppScreen
import com.example.paysnap.MainActivity
import com.example.paysnap.MainNavigationViewModel
import com.example.paysnap.data.local.room.database.PaySnapDatabase
import com.example.paysnap.data.local.room.persistence.PeopleRoomStore
import com.example.paysnap.domain.calculator.BillSplitCalculator
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.people.app.PeopleGroupsAppState
import com.example.paysnap.ui.people.app.PeopleGroupsAppViewModel
import com.example.paysnap.ui.people.integration.PeopleGroupsCoordinator
import com.example.paysnap.ui.split.INACTIVE_GROUP_MESSAGE
import com.example.paysnap.ui.split.TurkishMoney
import com.example.paysnap.ui.testing.hideVisibleDialogIme
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runners.MethodSorters

/** Real launcher + production routes. Fixtures are injected through the existing Activity VM key. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class MainActivityBillSplitTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext.applicationContext
    private val name = "paysnap-split-launcher-test-${UUID.randomUUID()}.db"
    private val databases = CopyOnWriteArrayList<PaySnapDatabase>()
    private val models = mutableListOf<PeopleGroupsAppViewModel>()
    private val opens = AtomicInteger()
    private var scenario: ActivityScenario<MainActivity>? = null
    private lateinit var model: PeopleGroupsAppViewModel
    private lateinit var hostView: View
    private lateinit var productionBefore: Map<String, String>

    @Before fun before() { productionBefore = productionFingerprint() }

    @After fun after() {
        try { closeActivity() } finally {
            databases.forEach { it.close() }
            require(name.startsWith("paysnap-split-launcher-test-"))
            context.deleteDatabase(name)
            assertEquals("Production paysnap.db/WAL/SHM must remain untouched", productionBefore, productionFingerprint())
        }
    }

    @Test fun a_homeAndSplitActionsRemainAccessible() {
        seed(); launch()
        assertHome()
        compose.onNodeWithTag("app-people-groups-entry").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        compose.onNodeWithTag("app-bill-split-entry").assertHeightIsAtLeast(48.dp).assertTextContains("Hesabı Bölüştür")
        capture("home")
        enterSplit()
        compose.onNodeWithTag("split-calculate").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        split("split-choice-a").performClick()
        amount("100")
        calculate()
        split("split-share-a").assertTextEquals("100,00 TL")
        capture("split-result")
        compose.onNodeWithTag("app-bill-split-back").assertHeightIsAtLeast(48.dp).performClick()
        assertHome()
        assertEquals(1, opens.get())
    }

    @Test fun b_realEngineRemainderAndUiSumUseTheStoredPeopleIds() {
        seed(); launch(); assertScannerActions(); enterSplit()
        val before = diskSignature()
        for (id in listOf("a", "b", "c")) split("split-choice-$id").performClick()
        amount("100,00"); calculate()
        val directory = disk()
        val expected = BillSplitCalculator.splitEqually(10000L, listOf("a", "b", "c").map { directory.participantForPerson(it) })
        var sum = 0L
        for (share in expected) {
            val node = split("split-share-${share.participant.id}").assertTextEquals(TurkishMoney.format(share.amountKurus))
            val text = node.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text]
                .joinToString("") { it.text }
            sum = Math.addExact(sum, TurkishMoney.parse(text.removeSuffix(" TL")))
        }
        assertEquals(10000L, sum)
        split("split-result-identity-a").assertTextEquals("Kimlik: a")
        split("split-result-identity-b").assertTextEquals("Kimlik: b")
        split("split-distributed").assertTextEquals("Toplam dağıtılan: 100,00 TL")
        assertEquals(before, diskSignature())
        assertEquals(1, opens.get())
    }

    @Test fun c_groupUsesRealMemberOrderInsteadOfNameOrDirectoryOrder() {
        seed(); launch(); enterSplit(); chooseGroup()
        amount("100"); calculate()
        val expected = BillSplitCalculator.splitEqually(10000L, disk().participantsForGroup("g"))
        assertEquals(listOf("c", "a", "b"), expected.map { it.participant.id })
        expected.forEach { split("split-share-${it.participant.id}").assertTextEquals(TurkishMoney.format(it.amountKurus)) }
        split("split-share-c").assertTextEquals("33,34 TL")
    }

    @Test fun d_returnAndReentryDiscardThePreviousDraftAndResultButReuseTheOwner() {
        seed(); launch(); enterSplit()
        val original = coordinator()
        split("split-choice-b").performClick(); amount("100"); calculate()
        systemBack(); assertHome()
        enterPeople()
        assertSame(original, coordinator())
        compose.onNodeWithTag("app-people-groups-back").performClick()
        enterSplit()
        split("split-count").assertTextEquals("0 kişi seçili")
        split("split-amount")
        assertEquals("", compose.onNodeWithTag("split-amount").fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text)
        compose.onNodeWithTag("split-totals").assertDoesNotExist()
        assertSame(original, coordinator())
        assertEquals(1, opens.get())
    }

    @Test fun e_peopleCreatedInManagementReachSplitThroughTheSameRoomOwner() {
        launch(); enterPeople()
        addPerson("Ahmet"); addPerson("Ayşe")
        val stored = disk().activePeople
        assertEquals(listOf("Ahmet", "Ayşe"), stored.map { it.displayName })
        val owner = model
        val original = coordinator()
        compose.onNodeWithTag("app-people-groups-back").performClick()
        enterSplit()
        stored.forEach { split("split-choice-${it.id}").performClick() }
        amount("300,00"); calculate()
        stored.forEach { split("split-share-${it.id}").assertTextEquals("150,00 TL") }
        assertSame(owner, model)
        assertSame(original, coordinator())
        assertEquals(1, opens.get())
        assertEquals(stored, disk().activePeople)
    }

    @Test fun f_liveMembershipAndStatusUpdatesInvalidateTheVisibleResult() {
        seed(); launch(); enterSplit(); chooseGroup(); amount("100"); calculate()
        split("split-totals").assertIsDisplayed()
        assertTrue(io { coordinator().setGroupMembers("g", listOf("b", "c")).await().succeeded })
        compose.waitForIdle()
        compose.onNodeWithTag("split-totals").assertDoesNotExist()
        split("split-count").assertTextEquals("2 kişi seçili")
        calculate()
        split("split-share-b").assertTextEquals("50,00 TL")
        assertTrue(io { coordinator().setPersonActive("b", false).await().succeeded })
        compose.waitForIdle()
        compose.onNodeWithTag("split-totals").assertDoesNotExist()
        split("split-selection-error").assertTextEquals(INACTIVE_GROUP_MESSAGE)
        compose.onNodeWithTag("split-calculate").assertIsNotEnabled()
        assertEquals(listOf("b", "c"), disk().findGroup("g")!!.memberIds)
        assertFalse(disk().findPerson("b")!!.isActive)
    }

    @Test fun g_managementChangesAreSeenAfterReturningToSplit() {
        seed(); launch(); enterSplit(); chooseGroup(); amount("100"); calculate()
        compose.onNodeWithTag("app-bill-split-back").performClick()
        enterPeople()
        val original = coordinator()
        person("menu-b").performClick()
        compose.onNodeWithText("Pasifleştir").performClick()
        compose.onNodeWithTag("confirm-deactivate").performClick()
        waitFor { coordinator().state.value.peopleResult?.sequence == 1L }
        compose.onNodeWithTag("integration-groups-tab").performClick()
        group("group-members-g").performClick()
        form("member-remove-b").performClick()
        compose.onNodeWithTag("group-save").performClick()
        waitFor { coordinator().state.value.groupResult?.sequence == 1L }
        assertEquals(listOf("c", "a"), disk().findGroup("g")!!.memberIds)
        compose.onNodeWithTag("app-people-groups-back").performClick()
        enterSplit()
        compose.onNodeWithTag("split-totals").assertDoesNotExist()
        compose.onNodeWithTag("split-choice-b").assertDoesNotExist()
        chooseGroup(); amount("100"); calculate()
        split("split-share-c").assertTextEquals("50,00 TL")
        split("split-share-a").assertTextEquals("50,00 TL")
        assertSame(original, coordinator())
        assertEquals(1, opens.get())
    }

    @Test fun h_recreationRetainsRouteAndOwnerButRequiresFreshCalculation() {
        seed(); launch(); enterSplit()
        for (id in listOf("a", "b", "c")) split("split-choice-$id").performClick()
        amount("100"); calculate()
        val originalModel = model
        val originalCoordinator = coordinator()
        lateinit var navigation: MainNavigationViewModel
        scenario!!.onActivity { navigation = ViewModelProvider(it)[MainNavigationViewModel::class.java] }
        scenario!!.recreate()
        scenario!!.onActivity {
            hostView = it.window.decorView
            assertSame(originalModel, ViewModelProvider(it)[PeopleGroupsAppViewModel::class.java])
            assertSame(navigation, ViewModelProvider(it)[MainNavigationViewModel::class.java])
        }
        compose.onNodeWithTag("app-bill-split-route").assertIsDisplayed()
        assertSame(AppScreen.BillSplit, navigation.currentScreen.value)
        split("split-count").assertTextEquals("3 kişi seçili")
        compose.onNodeWithTag("split-totals").assertDoesNotExist()
        calculate()
        split("split-share-a").assertTextEquals("33,34 TL")
        assertSame(originalCoordinator, coordinator())
        assertEquals(1, opens.get())
    }

    @Test fun i_newActivityReloadsStoredPeopleAndNeverPersistsTheCalculation() {
        seed(); launch(); enterSplit()
        val ids = disk().people.map { it.person.id }
        val original = coordinator()
        split("split-choice-a").performClick(); amount("100"); calculate()
        closeActivity()
        assertTrue(databases.none { it.isOpen })
        launch(); assertHome(); enterSplit()
        assertEquals(ids, disk().people.map { it.person.id })
        split("split-count").assertTextEquals("0 kişi seçili")
        compose.onNodeWithTag("split-totals").assertDoesNotExist()
        assertNotSame(original, coordinator())
        assertEquals(2, opens.get())
        assertEquals(1, disk().groups.size)
    }

    @Test fun j_databaseOpeningFailureCanRetryAndThenShareTheRecoveredOwner() {
        seed()
        val attempts = AtomicInteger()
        launch { if (attempts.incrementAndGet() == 1) error("isolated opening failure") else openOwnerDatabase() }
        enterSplit(awaitReady = false)
        waitFor { model.state.value == PeopleGroupsAppState.Unavailable }
        compose.onNodeWithTag("app-bill-split-unavailable").assertIsDisplayed()
        compose.onNodeWithTag("app-bill-split-retry").performClick()
        ready()
        split("split-choice-a").assertIsDisplayed()
        compose.onNodeWithTag("app-bill-split-back").performClick()
        enterPeople()
        assertEquals(2, attempts.get())
        assertEquals(1, opens.get())
    }

    @Test fun k_keyboardBackDismissesImeBeforeLeavingTheSplitRoute() {
        seed(); launch(); enterSplit()
        split("split-choice-a").performClick()
        split("split-amount").performClick()
        compose.onNodeWithTag("split-amount").performTextInput("100")
        compose.waitUntil(10000) { imeVisible() }
        // UX-01 keeps these actions scrollable above the IME instead of docking them.
        split("split-calculate").assertIsDisplayed().assertIsEnabled()
        systemBack()
        compose.waitUntil(10000) { !imeVisible() }
        compose.onNodeWithTag("app-bill-split-route").assertIsDisplayed()
        systemBack()
        assertHome()
    }

    @Test fun l_loadingRouteCanBeLeftWithoutBlockingAndReusesTheLateOwner() {
        seed()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        launch { entered.countDown(); check(release.await(15, TimeUnit.SECONDS)); openOwnerDatabase() }
        try {
            assertTrue(entered.await(10, TimeUnit.SECONDS))
            enterSplit(awaitReady = false)
            compose.onNodeWithTag("app-bill-split-opening").assertIsDisplayed()
            compose.onNodeWithTag("app-bill-split-back").performClick()
            assertHome()
        } finally { release.countDown() }
        enterPeople()
        assertEquals(1, opens.get())
        assertEquals(3, coordinator().state.value.snapshot!!.activePeople.size)
    }

    private fun launch(factory: () -> PaySnapDatabase = ::openOwnerDatabase) {
        scenario = ActivityScenario.launch(MainActivity::class.java).also { activity ->
            activity.onActivity {
                hostView = it.window.decorView
                // Home has no DB dependency, so injection precedes either route's first read.
                model = ViewModelProvider(it, PeopleGroupsAppViewModel.factory(factory))[PeopleGroupsAppViewModel::class.java]
                models.add(model)
            }
        }
    }
    private fun openOwnerDatabase(): PaySnapDatabase {
        opens.incrementAndGet()
        return Room.databaseBuilder(context, PaySnapDatabase::class.java, name).build().also { databases.add(it) }
    }
    private fun closeActivity() {
        scenario?.close(); scenario = null
        models.forEach { owner -> io { withTimeout(15000) { owner.awaitClosed() } } }
    }
    private fun enterSplit(awaitReady: Boolean = true) {
        compose.onNodeWithTag("app-bill-split-entry").performClick()
        if (awaitReady) ready()
        compose.onNodeWithTag("app-bill-split-route").assertIsDisplayed()
    }
    private fun enterPeople() {
        compose.onNodeWithTag("app-people-groups-entry").performClick(); ready()
        compose.onNodeWithTag("app-people-groups-route").assertIsDisplayed()
    }
    private fun ready() = waitFor {
        (model.state.value as? PeopleGroupsAppState.Ready)?.coordinator?.state?.value?.let {
            it.snapshot != null && !it.isLoading && !it.loadFailed
        } == true
    }
    private fun coordinator(): PeopleGroupsCoordinator = (model.state.value as PeopleGroupsAppState.Ready).coordinator
    private fun waitFor(condition: () -> Boolean) { compose.waitUntil(15000, condition); compose.waitForIdle() }
    private fun assertHome() {
        compose.onNodeWithTag("app-bill-split-entry").assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithTag("app-people-groups-entry").assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithText("PaySnap").assertIsDisplayed()
    }
    private fun assertScannerActions() {
        compose.onNodeWithText("Kamera ile Adisyon Tara").assertIsDisplayed().assertHasClickAction()
        compose.onNodeWithText("Galeriden Fotoğraf Seç").assertIsDisplayed().assertHasClickAction()
    }
    private fun chooseGroup() { split("split-mode-group").performClick(); split("split-group-g").performClick() }
    private fun split(tag: String) = inList("split-list", tag)
    private fun person(tag: String) = inList("people-list", tag)
    private fun group(tag: String) = inList("groups-list", tag)
    private fun form(tag: String) = inList("group-form-list", tag)
    private fun inList(list: String, tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag(list).performScrollToNode(hasTestTag(tag)); return compose.onNodeWithTag(tag)
    }
    private fun amount(value: String) {
        split("split-amount").performClick()
        compose.onNodeWithTag("split-amount").performTextReplacement(value)
        compose.waitUntil(10000) { imeVisible() }
        compose.onNodeWithTag("split-amount").performImeAction()
        compose.waitUntil(10000) { !imeVisible() }
        compose.waitForIdle()
    }
    private fun imeVisible() = compose.runOnUiThread {
        ViewCompat.getRootWindowInsets(hostView)?.isVisible(WindowInsetsCompat.Type.ime()) == true
    }
    private fun calculate() { compose.onNodeWithTag("split-calculate").assertIsEnabled().performClick() }
    private fun systemBack() {
        compose.waitForIdle()
        onView(isRoot()).perform(pressBack())
        compose.waitForIdle()
    }
    private fun addPerson(displayName: String) {
        val sequence = coordinator().state.value.peopleResult?.sequence ?: 0L
        compose.onNodeWithTag("people-add").performClick()
        compose.onNodeWithTag("person-name-input").performTextInput(displayName)
        compose.hideVisibleDialogIme()
        compose.onNodeWithTag("person-save").performClick()
        waitFor { coordinator().state.value.peopleResult?.sequence == sequence + 1L }
        assertTrue(coordinator().state.value.peopleResult!!.succeeded)
    }
    private fun seed() = io { independent { PeopleRoomStore(it).saveTransition(PeopleManagementState(), PeopleManagementState(
        listOf(ManagedPerson(Person("a", "Deniz Kaya")), ManagedPerson(Person("b", "Deniz Kaya")),
            ManagedPerson(Person("c", "İpek Öztürk")), ManagedPerson(Person("inactive", "Pasif Kişi"), false)),
        listOf(PersonGroup("g", "Arkadaşlar", listOf("c", "a", "b")))
    )) } }
    private fun disk(): PeopleManagementState = io { independent { PeopleRoomStore(it).load() } }
    private fun diskSignature(): List<Any> {
        val state = disk()
        return state.people + state.groups.flatMap { listOf(it.id, it.name, it.memberIds) } + state.retiredGroupIds.toList()
    }
    private suspend fun <T> independent(action: suspend (PaySnapDatabase) -> T): T {
        val database = Room.databaseBuilder(context, PaySnapDatabase::class.java, name).build()
        return try { action(database) } finally { database.close() }
    }
    private fun <T> io(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { withTimeout(30000) { block() } }
    private fun productionFingerprint(): Map<String, String> = listOf("", "-wal", "-shm").mapNotNull { suffix ->
        val file = context.getDatabasePath(PeopleGroupsAppViewModel.DATABASE_NAME + suffix)
        if (!file.exists()) null else suffix to MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }
    }.toMap()
    private fun capture(label: String) {
        val folder = File(context.getExternalFilesDir(null), "split-navigation-7.2")
        check(folder.mkdirs() || folder.isDirectory)
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        File(folder, "$label.png").outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        val configuration = hostView.resources.configuration
        File(folder, "configuration.txt").writeText(
            "widthDp=${configuration.screenWidthDp}; heightDp=${configuration.screenHeightDp}; fontScale=${configuration.fontScale}"
        )
    }
}
