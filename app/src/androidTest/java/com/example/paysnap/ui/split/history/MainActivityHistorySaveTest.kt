package com.example.paysnap.ui.split.history

import android.view.View
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.pressBack
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paysnap.MainActivity
import com.example.paysnap.data.local.room.database.PaySnapDatabase
import com.example.paysnap.data.local.room.database.PaySnapDatabaseFactory
import com.example.paysnap.data.local.room.persistence.BillHistoryStore
import com.example.paysnap.data.local.room.persistence.PeopleRoomStore
import com.example.paysnap.domain.history.BillHistoryRecord
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.people.app.PeopleGroupsAppState
import com.example.paysnap.ui.people.app.PeopleGroupsAppViewModel
import com.example.paysnap.ui.split.BillSplitUiState
import com.example.paysnap.ui.split.TurkishMoney
import com.example.paysnap.ui.testing.hideVisibleDialogIme
import com.example.paysnap.ui.testing.CompactEmulatorRule
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

/** Real launcher, existing Activity VM key and one disposable FILE database. No production DB access. */
class MainActivityHistorySaveTest {
    val compose = createEmptyComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(CompactEmulatorRule(setOf(
        "compactCalculationAndSaveButtonsStaySeparatedAndFunctional",
        "compactCalculationAndSaveButtonsWorkWithKeyboardClosed"
    ))).around(compose)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext.applicationContext
    private val name = "paysnap-history-save-test-${UUID.randomUUID()}.db"
    private val connections = CopyOnWriteArrayList<PaySnapDatabase>()
    private val opens = AtomicInteger()
    private var scenario: ActivityScenario<MainActivity>? = null
    private lateinit var model: PeopleGroupsAppViewModel
    private lateinit var host: View
    private val productionBefore = fingerprint()
    private val directory = PeopleManagementState(listOf(
        ManagedPerson(Person("a", "Ahmet")), ManagedPerson(Person("b", "Ayşe")), ManagedPerson(Person("c", "Can"))),
        listOf(PersonGroup("g", "Masa", listOf("c", "a", "b"))))

    @After fun cleanup() {
        try { closeActivity() } finally {
            connections.forEach { it.close() }
            check(name.startsWith("paysnap-history-save-test-"))
            context.deleteDatabase(name)
            assertEquals("Real paysnap.db/WAL/SHM must remain untouched", productionBefore, fingerprint())
        }
    }

    @Test fun equalSaveIsExplicitDeduplicatedAndSurvivesTabsRenamesDeletionAndReopen() {
        launch(); enter()
        compose.onNodeWithTag("split-save").assertIsNotEnabled().assertHeightIsAtLeast(48.dp)
        assertTrue(records().isEmpty())
        chooseGroup(); amount("100"); compose.onNodeWithTag("split-calculate").performClick()
        val earliest = System.currentTimeMillis()
        compose.onNodeWithTag("split-save").performSemanticsAction(SemanticsActions.OnClick) { click -> click(); click() }
        waitSuccess("split-save")
        val saved = records().single()
        assertEquals(listOf("c", "a", "b"), saved.participants.map { it.person.id })
        assertEquals(listOf(3334L, 3333L, 3333L), saved.participants.map { it.amounts.netKurus })
        assertTrue(saved.createdAtEpochMillis in earliest..System.currentTimeMillis())
        UUID.fromString(saved.id)
        compose.onNodeWithTag("app-bill-history-entry").performClick()
        compose.waitUntil(10000) { !ready().historyList.state.value.isLoading }
        compose.onNodeWithTag("history-list", useUnmergedTree = true).performScrollToNode(hasTestTag("history-total-${saved.id}"))
        compose.onNodeWithTag("history-total-${saved.id}", useUnmergedTree = true).assertTextEquals("100,00 TL")
        compose.onNodeWithTag("history-card-${saved.id}").performClick()
        compose.waitUntil(10000) { !ready().historyDetails.state.value.isLoading }
        compose.onNodeWithTag("history-detail-list").performScrollToNode(hasTestTag("history-detail-net"))
        compose.onNodeWithTag("history-detail-net").assertTextEquals("100,00 TL")
        compose.onNodeWithTag("history-detail-back").performClick()
        compose.onNodeWithTag("history-back").performClick()
        inList("split-list", "split-share-c").assertTextEquals("33,34 TL")
        compose.onNodeWithTag("split-save").assertIsNotEnabled()
        compose.onNodeWithTag("app-split-mode-items").performClick()
        compose.onNodeWithTag("item-save-history").assertIsNotEnabled()
        compose.onNodeWithTag("app-split-mode-equal").performClick()
        compose.onNodeWithTag("split-save-success").assertTextEquals("Hesap kaydedildi")
        inList("split-list", "split-share-c").assertTextEquals("33,34 TL")
        amount("101"); compose.onNodeWithTag("split-save").assertIsNotEnabled()
        compose.onNodeWithTag("split-calculate").performClick()
        compose.onNodeWithTag("split-save").performClick(); waitSuccess("split-save")
        assertEquals(2, records().size)
        compose.onNodeWithTag("app-bill-history-entry").performClick()
        compose.waitUntil(10000) { !ready().historyList.state.value.isLoading }
        assertEquals(2, ready().historyList.state.value.rows.size)
        onView(isRoot()).perform(pressBack())
        inList("split-list", "split-distributed").assertTextEquals("Toplam dağıtılan: 101,00 TL")
        val original = model
        compose.onNodeWithTag("app-bill-split-back").performClick()
        compose.onNodeWithTag("app-people-groups-entry").performClick()
        scenario!!.onActivity { assertSame(original, ViewModelProvider(it)[PeopleGroupsAppViewModel::class.java]) }
        assertEquals(1, opens.get())
        assertTrue(io { ready().coordinator.renamePerson("a", "Yeni isim").await().succeeded })
        io {
            db().openHelper.writableDatabase.execSQL("DELETE FROM group_memberships WHERE personId = 'a'")
            db().openHelper.writableDatabase.execSQL("DELETE FROM people WHERE id = 'a'")
        }
        assertEquals("Ahmet", records().single { it.id == saved.id }.participants.single { it.person.id == "a" }.person.displayName)
        closeActivity()
        val reopened = PaySnapDatabaseFactory.create(context, name)
        try {
            val stored = io { BillHistoryStore(reopened).getById(saved.id)!! }
            assertTrue(sameHistorySnapshot(saved, stored))
        } finally { reopened.close() }
    }

    @Test fun itemUiSavesSharedQuantitiesDiscountTipAndUnchangedVisibleNetAmounts() {
        launch(); enter(); compose.onNodeWithTag("app-split-mode-items").performClick()
        compose.onNodeWithTag("item-save-history").assertIsNotEnabled()
        inList("item-list", "item-people").performClick()
        compose.onNodeWithTag("item-mode-group").performScrollTo().performClick()
        compose.onNodeWithTag("split-group-g").performScrollTo().performClick()
        compose.onNodeWithTag("item-selection-save").performClick()
        addProduct("Ortak yemek", "100", "3")
        assign("Ortak yemek")
        compose.onNodeWithTag("item-allocation-SHARED").performScrollTo().performClick()
        for (id in listOf("a", "b", "c")) compose.onNodeWithTag("split-choice-$id").performScrollTo().performClick()
        compose.onNodeWithTag("item-allocation-save").performClick()
        addProduct("İçecekler", "10", "3")
        assign("İçecekler")
        compose.onNodeWithTag("item-allocation-QUANTITIES").performScrollTo().performClick()
        for (id in listOf("c", "a", "b")) {
            compose.onNodeWithTag("item-count-$id").performScrollTo().performClick().performTextInput("1")
            compose.hideVisibleDialogIme()
        }
        compose.onNodeWithTag("item-allocation-save").performClick()
        input("item-list", "adjustment-discount-input", "10")
        input("item-list", "adjustment-tip-input", "5")
        compose.onNodeWithTag("item-save-history").assertIsNotEnabled()
        compose.onNodeWithTag("item-calculate").performClick()
        assertTrue(records().isEmpty())
        compose.onNodeWithTag("item-save-history").performClick(); waitSuccess("item-save-history")
        val record = records().single()
        assertEquals(11000L, record.totals.grossKurus); assertEquals(1000L, record.totals.discountKurus)
        assertEquals(500L, record.totals.tipKurus); assertEquals(10500L, record.totals.netKurus)
        assertEquals(listOf("Ortak yemek", "İçecekler"), record.items.map { it.name })
        assertEquals(listOf(10000L, 1000L), record.items.map { it.lineTotalKurus })
        assertEquals(listOf(1, 1, 1), record.items[1].shares.map { it.quantity })
        compose.onNodeWithTag("app-bill-history-entry").performClick()
        compose.waitUntil(10000) { !ready().historyList.state.value.isLoading }
        compose.onNodeWithTag("history-list", useUnmergedTree = true).performScrollToNode(hasTestTag("history-total-${record.id}"))
        compose.onNodeWithTag("history-total-${record.id}", useUnmergedTree = true).assertTextEquals("105,00 TL")
        compose.onNodeWithTag("history-card-${record.id}").performClick()
        compose.waitUntil(10000) { !ready().historyDetails.state.value.isLoading }
        compose.onNodeWithTag("history-detail-list").performScrollToNode(hasTestTag("history-detail-net"))
        compose.onNodeWithTag("history-detail-net").assertTextEquals("105,00 TL")
        compose.onNodeWithTag("history-detail-back").performClick()
        compose.onNodeWithTag("history-back").performClick()
        compose.onNodeWithTag("app-split-mode-items").assertIsSelected()
        record.participants.forEach { inList("item-list", "item-share-${it.person.id}")
            .assertTextEquals(TurkishMoney.format(it.amounts.netKurus)) }
        inList("item-list", "financial-net").assertTextEquals("105,00 TL")
        compose.onNodeWithTag("app-split-mode-equal").performClick()
        compose.onNodeWithTag("split-save").assertIsNotEnabled()
        compose.onNodeWithTag("app-split-mode-items").performClick()
        compose.onNodeWithTag("item-save-history-success").assertExists()
        inList("item-list", "financial-net").assertTextEquals("105,00 TL")
        assertEquals(1, records().size); assertEquals(1, opens.get())
        input("item-list", "adjustment-discount-input", "11")
        compose.onNodeWithTag("item-save-history").assertIsNotEnabled()
    }

    @Test fun realSqlFailureShowsNoSuccessAndRetrySavesOnceWithoutLosingResult() {
        launch(); enter(); chooseGroup(); amount("100")
        compose.onNodeWithTag("split-calculate").performClick()
        io { db().openHelper.writableDatabase.execSQL("CREATE TRIGGER history_test_failure BEFORE INSERT ON bill_records BEGIN SELECT RAISE(ABORT, 'fixture private error'); END") }
        compose.onNodeWithTag("split-save").performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithTag("split-save-error").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("split-save-success").assertDoesNotExist()
        compose.onNodeWithTag("split-save-error").assertTextEquals("Hesap kaydedilemedi. Yeniden deneyebilirsin.")
        assertTrue(records().isEmpty())
        inList("split-list", "split-share-c").assertTextEquals("33,34 TL")
        io { db().openHelper.writableDatabase.execSQL("DROP TRIGGER history_test_failure") }
        compose.onNodeWithTag("split-save").performClick(); waitSuccess("split-save")
        assertEquals(1, records().size)
        inList("split-list", "split-share-c").assertTextEquals("33,34 TL")
    }

    @Test fun ownerRejectsDatabaseDirectoryChangesEvenBeforeCoordinatorReload() {
        launch(); enter()
        val draft = BillSplitUiState.empty().withPeople(directory, listOf("a")).withAmount("100").calculate(directory)
        val request = BillHistorySaveRequest.equal(draft, directory)!!
        val saver = ready().history
        io { db().openHelper.writableDatabase.execSQL("UPDATE people SET isActive=0 WHERE id='a'") }
        // Coordinator intentionally still has its old snapshot: the transactional DB guard is essential.
        assertTrue(ready().coordinator.state.value.snapshot!!.findPerson("a")!!.isActive)
        saver.save(request)
        compose.waitUntil(10000) { saver.stateFor(request).value is BillHistorySaveStatus.Failed }
        assertTrue(records().isEmpty()); assertEquals(1, opens.get())
    }

    @Test fun retryAfterLostAcknowledgementConfirmsSameRecordButRejectsAnIdCollision() {
        launch(); enter()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val writer = RoomBillHistoryWriter(db(), ready().coordinator)
            val draft = BillSplitUiState.empty().withPeople(directory, listOf("a")).withAmount("100").calculate(directory)
            val request = BillHistorySaveRequest.equal(draft, directory)!!
            var loseAcknowledgement = true
            val saver = BillHistorySaver(scope, { accepted, record ->
                writer.save(accepted, record)
                if (loseAcknowledgement) error("Simulated lost acknowledgement AFTER real commit")
            }, { "retry-id" }, { 123L })
            saver.save(request)
            compose.waitUntil(10000) { saver.stateFor(request).value is BillHistorySaveStatus.Failed }
            val committed = records().single()
            assertEquals("retry-id", committed.id)
            assertTrue(io { ready().coordinator.renamePerson("a", "Değişmiş isim").await().succeeded })
            loseAcknowledgement = false
            saver.save(request)
            compose.waitUntil(10000) { saver.stateFor(request).value is BillHistorySaveStatus.Saved }
            assertTrue(sameHistorySnapshot(committed, records().single()))

            val current = ready().coordinator.state.value.snapshot!!
            val next = draft.withAmount("200").calculate(current)
            val collision = BillHistorySaveRequest.equal(next, current)!!
            val conflicting = BillHistorySaver(scope, writer::save, { "retry-id" }, { 123L })
            conflicting.save(collision)
            compose.waitUntil(10000) { conflicting.stateFor(collision).value is BillHistorySaveStatus.Failed }
            assertTrue(sameHistorySnapshot(committed, records().single()))
            assertEquals(1, opens.get())
        } finally { scope.cancel(); io { scope.coroutineContext[Job]!!.join() } }
    }

    @Test fun normalCalculationAndSaveButtonsStaySeparatedAndFunctional() = verifyButtonSpacing(compact = false)

    @Test fun compactCalculationAndSaveButtonsStaySeparatedAndFunctional() = verifyButtonSpacing(compact = true)

    @Test fun compactCalculationAndSaveButtonsWorkWithKeyboardClosed() =
        verifyButtonSpacing(compact = true, withKeyboard = false)

    private fun verifyButtonSpacing(compact: Boolean, withKeyboard: Boolean = true) {
        launch(); enter()
        val configuration = compose.runOnUiThread { host.resources.configuration }
        if (compact) {
            assertEquals(320, configuration.screenWidthDp)
            assertEquals(1.6f, configuration.fontScale, 0.01f)
        } else {
            assertTrue(configuration.screenWidthDp > 320)
            assertEquals(1f, configuration.fontScale, 0.01f)
        }
        chooseGroup(); amount("100")
        assertButtonGap("split-calculate", "split-save", "split-screen")
        compose.onNodeWithTag("split-calculate").assertIsEnabled()
        compose.onNodeWithTag("split-save").assertIsNotEnabled()
        if (withKeyboard) {
            inList("split-list", "split-amount").performClick()
            compose.waitUntil(10000) { imeVisible() }
            assertImeActions("split-list", "split-calculate", "split-save", "split-screen", compact)
        }
        compose.onNodeWithTag("split-calculate").performTouchInput { click() }
        compose.waitUntil(10000) { !imeVisible() }
        inList("split-list", "split-share-c").assertTextEquals("33,34 TL")
        assertButtonGap("split-calculate", "split-save", "split-screen")
        compose.onNodeWithTag("split-save").assertIsEnabled().performTouchInput { click() }
        waitSuccess("split-save")
        assertEquals(10000L, records().single().totals.netKurus)
        assertButtonGap("split-calculate", "split-save", "split-screen")

        compose.onNodeWithTag("app-split-mode-items").performClick()
        inList("item-list", "item-people").performClick()
        compose.onNodeWithTag("item-mode-group").performScrollTo().performClick()
        compose.onNodeWithTag("split-group-g").performScrollTo().performClick()
        compose.onNodeWithTag("item-selection-save").performClick()
        addProduct("Ortak yemek", "100", "3")
        assign("Ortak yemek")
        compose.onNodeWithTag("item-allocation-SHARED").performScrollTo().performClick()
        for (id in listOf("a", "b", "c")) compose.onNodeWithTag("split-choice-$id").performScrollTo().performClick()
        compose.onNodeWithTag("item-allocation-save").performClick()
        input("item-list", "adjustment-discount-input", "10")
        input("item-list", "adjustment-tip-input", "5")
        assertButtonGap("item-calculate", "item-save-history", "item-split-screen")
        compose.onNodeWithTag("item-calculate").assertIsEnabled()
        compose.onNodeWithTag("item-save-history").assertIsNotEnabled()
        if (withKeyboard) {
            inList("item-list", "adjustment-tip-input").performClick()
            compose.waitUntil(10000) { imeVisible() }
            assertImeActions("item-list", "item-calculate", "item-save-history", "item-split-screen", compact)
        }
        compose.onNodeWithTag("app-split-mode-items").assertIsSelected()
        compose.onNodeWithTag("item-calculate").performTouchInput { click() }
        inList("item-list", "financial-net").assertTextEquals("95,00 TL")
        assertButtonGap("item-calculate", "item-save-history", "item-split-screen")
        compose.onNodeWithTag("item-save-history").assertIsEnabled().performTouchInput { click() }
        waitSuccess("item-save-history")
        assertEquals(listOf(9500L, 10000L), records().map { it.totals.netKurus }.sorted())
        compose.onNodeWithTag("app-split-mode-equal").performClick()
        assertButtonGap("split-calculate", "split-save", "split-screen")
        compose.onNodeWithTag("split-save-success").assertExists()
        compose.onNodeWithTag("app-split-mode-items").performClick()
        assertButtonGap("item-calculate", "item-save-history", "item-split-screen")
        compose.onNodeWithTag("item-save-history-success").assertExists()
        compose.onNodeWithTag("app-bill-split-back").performClick()
        enter()
        assertButtonGap("split-calculate", "split-save", "split-screen")
        compose.onNodeWithTag("split-save").assertIsNotEnabled()
    }

    private fun assertImeActions(listTag: String, calculateTag: String, saveTag: String, screenTag: String, compact: Boolean) {
        // A 640dp-tall screen cannot show both complete actions above the IME and route header.
        // Scrolling must still compose full-size buttons, never zero-height docked controls.
        compose.onNodeWithTag(listTag).performScrollToNode(hasTestTag(calculateTag))
        val calculate = compose.onNodeWithTag(calculateTag).assertHasClickAction().assertIsEnabled().getUnclippedBoundsInRoot()
        val save = compose.onNodeWithTag(saveTag).assertHasClickAction().getUnclippedBoundsInRoot()
        assertTrue("IME must not shrink calculation action", calculate.bottom - calculate.top >= 48.dp)
        assertTrue("IME must not shrink save action", save.bottom - save.top >= 48.dp)
        assertTrue("Scrolled actions must retain 12dp separation", save.top - calculate.bottom >= 12.dp)
        compose.onNodeWithTag(listTag).performScrollToNode(hasTestTag(saveTag))
        if (!compact) assertButtonGap(calculateTag, saveTag, screenTag)
        onView(isRoot()).perform(pressBack())
        compose.waitUntil(10000) { !imeVisible() }
        compose.onNodeWithTag(screenTag).assertIsDisplayed()
        assertButtonGap(calculateTag, saveTag, screenTag)
    }

    private fun assertButtonGap(calculateTag: String, saveTag: String, screenTag: String) {
        // Window-inset animations can still be running after Compose itself is idle.
        try {
            compose.waitUntil(10000) {
                compose.onNodeWithTag(calculateTag).isDisplayed() && compose.onNodeWithTag(saveTag).isDisplayed()
            }
        } catch (failure: ComposeTimeoutException) {
            throw AssertionError("Footer visibility: calculate=${compose.onNodeWithTag(calculateTag).getUnclippedBoundsInRoot()}, " +
                "save=${compose.onNodeWithTag(saveTag).getUnclippedBoundsInRoot()}, " +
                "screen=${compose.onNodeWithTag(screenTag).getUnclippedBoundsInRoot()}, " +
                "ime=${compose.runOnUiThread { ViewCompat.getRootWindowInsets(host)?.getInsets(WindowInsetsCompat.Type.ime()) }}", failure)
        }
        val calculate = compose.onNodeWithTag(calculateTag).assertIsDisplayed().assertHasClickAction()
            .assertHeightIsAtLeast(48.dp).fetchSemanticsNode()
        val save = compose.onNodeWithTag(saveTag).assertIsDisplayed().assertHasClickAction()
            .assertHeightIsAtLeast(48.dp).fetchSemanticsNode()
        val screen = compose.onNodeWithTag(screenTag).fetchSemanticsNode().boundsInRoot
        val minimum = with(compose.density) { 12.dp.toPx() }
        val visualGap = save.boundsInRoot.top - calculate.boundsInRoot.bottom
        val touchGap = save.touchBoundsInRoot.top - calculate.touchBoundsInRoot.bottom
        assertTrue("$calculateTag visual gap must be >= 12dp; actual=${visualGap / compose.density.density}dp",
            visualGap >= minimum - 1f)
        assertTrue("$calculateTag touch targets must be separated by >= 12dp", touchGap >= minimum - 1f)
        assertEquals(calculate.boundsInRoot.left, save.boundsInRoot.left, 1f)
        assertEquals(calculate.boundsInRoot.right, save.boundsInRoot.right, 1f)
        for (bounds in listOf(calculate.touchBoundsInRoot, save.touchBoundsInRoot)) {
            assertTrue("Button must remain within the screen", bounds.left >= screen.left && bounds.right <= screen.right)
        }
    }

    private fun launch() {
        val seed = PaySnapDatabaseFactory.create(context, name)
        try { io { PeopleRoomStore(seed).saveTransition(PeopleManagementState(), directory) } } finally { seed.close() }
        scenario = ActivityScenario.launch(MainActivity::class.java).also { launched -> launched.onActivity {
            host = it.window.decorView
            model = ViewModelProvider(it, PeopleGroupsAppViewModel.factory {
                opens.incrementAndGet()
                PaySnapDatabaseFactory.create(context, name).also { connection -> connections.add(connection) }
            })[PeopleGroupsAppViewModel::class.java]
        } }
    }
    private fun enter() {
        compose.onNodeWithTag("app-bill-split-entry").performClick()
        compose.waitUntil(15000) { (model.state.value as? PeopleGroupsAppState.Ready)?.coordinator?.state?.value
            ?.let { !it.isLoading && !it.loadFailed && it.snapshot != null } == true }
        compose.waitForIdle()
    }
    private fun chooseGroup() {
        inList("split-list", "split-mode-group").performClick()
        inList("split-list", "split-group-g").performClick()
    }
    private fun amount(value: String) = input("split-list", "split-amount", value)
    private fun input(list: String, tag: String, value: String) {
        inList(list, tag).performClick().performTextReplacement(value)
        compose.onNodeWithTag(tag).performImeAction()
        compose.waitUntil(10000) { !imeVisible() }; compose.waitForIdle()
    }
    private fun addProduct(label: String, price: String, quantity: String) {
        inList("item-list", "item-add").performClick()
        compose.onNodeWithTag("item-name").performScrollTo().performClick().performTextInput(label)
        compose.onNodeWithTag("item-price").performScrollTo().performTextInput(price)
        compose.onNodeWithTag("item-quantity").performScrollTo().performTextReplacement(quantity)
        compose.hideVisibleDialogIme(); compose.onNodeWithTag("item-save").performClick()
    }
    private fun assign(label: String) {
        val description = "$label ürününün atamasını düzenle"
        compose.onNodeWithTag("item-list").performScrollToNode(hasContentDescription(description))
        compose.onNodeWithContentDescription(description).performClick()
    }
    private fun waitSuccess(tag: String) {
        compose.waitUntil(10000) { compose.onAllNodesWithTag("$tag-success").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("$tag-success").assertTextEquals("Hesap kaydedildi")
    }
    private fun inList(list: String, tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag(list).performScrollToNode(hasTestTag(tag)); return compose.onNodeWithTag(tag)
    }
    private fun ready() = model.state.value as PeopleGroupsAppState.Ready
    private fun db() = connections.single()
    private fun records(): List<BillHistoryRecord> = io { BillHistoryStore(db()).listRecent() }
    private fun closeActivity() {
        scenario?.close(); scenario = null
        if (::model.isInitialized) io { withTimeout(15000) { model.awaitClosed() } }
    }
    private fun <T> io(action: suspend () -> T): T = runBlocking(Dispatchers.IO) { action() }
    private fun imeVisible() = compose.runOnUiThread { ViewCompat.getRootWindowInsets(host)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
    private fun fingerprint(): Map<String, String> = listOf("", "-wal", "-shm").mapNotNull { suffix ->
        val file = context.getDatabasePath(PeopleGroupsAppViewModel.DATABASE_NAME + suffix)
        if (file.exists()) suffix to MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) } else null
    }.toMap()
}
