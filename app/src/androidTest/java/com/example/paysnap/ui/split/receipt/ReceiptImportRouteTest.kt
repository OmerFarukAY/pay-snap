package com.example.paysnap.ui.split.receipt

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.pressBack
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paysnap.data.local.room.database.PaySnapDatabase
import com.example.paysnap.data.local.room.database.PaySnapDatabaseFactory
import com.example.paysnap.data.local.room.persistence.BillHistoryStore
import com.example.paysnap.data.local.room.persistence.PeopleRoomStore
import com.example.paysnap.domain.calculator.SplitLineItem
import com.example.paysnap.domain.model.ConfirmedReceipt
import com.example.paysnap.domain.model.ReceiptItem
import com.example.paysnap.domain.people.*
import com.example.paysnap.domain.receiptsplit.*
import com.example.paysnap.ui.people.app.PeopleGroupsAppState
import com.example.paysnap.ui.people.app.PeopleGroupsAppViewModel
import com.example.paysnap.ui.split.app.BillSplitAppRoute
import com.example.paysnap.ui.testing.CompactEmulatorRule
import com.example.paysnap.ui.testing.hideVisibleDialogIme
import com.example.paysnap.ui.theme.PaySnapTheme
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

/** B route only, hosted in ComponentActivity. Does not simulate a MainActivity receipt callback. */
class ReceiptImportRouteTest {
    val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(CompactEmulatorRule(setOf(
        "compactImportedActionsRemainFullSizeAcrossImeAndBack"
    ))).around(compose)
    private val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val name = "receipt-import-test-${UUID.randomUUID()}.db"
    private val connections = CopyOnWriteArrayList<PaySnapDatabase>()
    private val acknowledgements = CopyOnWriteArrayList<ReceiptDeliveryResult>()
    private val incoming = mutableStateOf<ReceiptSplitDelivery?>(null)
    private val mounted = mutableStateOf(true)
    private lateinit var model: PeopleGroupsAppViewModel
    private var backCount = 0
    private val productionBefore = fingerprint()
    private val directory = PeopleManagementState(listOf(ManagedPerson(Person("a", "Ahmet")), ManagedPerson(Person("b", "Ayşe"))),
        listOf(PersonGroup("g", "Masa", listOf("b", "a"))))
    private val hostContent: @Composable () -> Unit = { Content() }

    @Before fun seed() {
        val seed = PaySnapDatabaseFactory.create(context, name)
        try { io { PeopleRoomStore(seed).saveTransition(PeopleManagementState(), directory) } } finally { seed.close() }
    }

    @After fun cleanup() {
        if (::model.isInitialized) {
            compose.runOnIdle { mounted.value = false }
            compose.waitForIdle()
            compose.runOnUiThread { compose.activity.viewModelStore.clear() }
            io { withTimeout(15000) { model.awaitClosed() } }
        }
        connections.forEach { it.close() }
        check(name.startsWith("receipt-import-test-")); context.deleteDatabase(name)
        assertEquals("Production DB/WAL/SHM must remain untouched", productionBefore, fingerprint())
    }

    @Composable private fun Content() {
        PaySnapTheme {
            if (mounted.value) BillSplitAppRoute(
                onBack = { backCount++; mounted.value = false }, receiptDelivery = incoming.value,
                onReceiptDeliveryHandled = { acknowledgements.add(it) })
        }
    }

    @Test fun importedProductsAssignCalculateAndSaveWithRealRoomAndAdjustments() {
        show(delivery())
        item("receipt-import-count").assertTextEquals("2 ürün aktarıldı")
        item("receipt-import-merchant").assertTextEquals("Test Mekanı")
        item("item-owners-r1").assertTextEquals("Henüz atanmadı")
        item("item-owners-r2").assertTextEquals("Henüz atanmadı")
        compose.onNodeWithTag("item-save-history").assertIsNotEnabled()
        chooseGroup(); assignShared("r1"); assignQuantities("r2", complete = false)
        item("receipt-import-unassigned").assertTextEquals("Dağıtımı tamamlanmamış ürün: 1")
        compose.onNodeWithTag("item-calculate").assertIsNotEnabled()
        assignQuantities("r2")
        input("item-list", "adjustment-discount-input", "10")
        input("item-list", "adjustment-tip-input", "5")
        assertDockedGap()
        compose.onNodeWithTag("item-calculate").assertIsEnabled().performTouchInput { click() }
        item("financial-net").assertTextEquals("145,00 TL")
        compose.onNodeWithTag("item-save-history").assertIsEnabled().performTouchInput { click() }
        waitSaved()
        val saved = records().single()
        assertEquals("Fişten bölüştürme", saved.title)
        assertEquals(listOf("r1", "r2"), saved.items.map { it.id })
        assertEquals(listOf(3, 2), saved.items.map { it.quantity })
        assertEquals(listOf(10000L, 5000L), saved.items.map { it.lineTotalKurus })
        assertEquals(listOf("b", "a"), saved.participants.map { it.person.id })
        assertEquals(14500L, saved.totals.netKurus)
        assertEquals(1000L, saved.totals.discountKurus); assertEquals(500L, saved.totals.tipKurus)
        assertDockedGap()
    }

    @Test fun replacementCancellationKeepsResultAndAcceptedReplacementClearsOldAssignments() {
        show(delivery("first")); chooseGroup(); assignShared("r1"); assignShared("r2")
        compose.onNodeWithTag("item-calculate").performClick()
        item("financial-net").assertTextEquals("150,00 TL")
        deliver(delivery("cancelled", "new"))
        compose.onNodeWithTag("receipt-import-confirmation").assertExists()
        compose.onNodeWithTag("receipt-import-cancel").performClick()
        item("financial-net").assertTextEquals("150,00 TL")
        compose.onNodeWithTag("item-save-history").assertIsEnabled()
        deliver(delivery("cancelled", "new"))
        compose.onNodeWithTag("receipt-import-confirmation").assertDoesNotExist()
        deliver(delivery("accepted", "new"))
        compose.onNodeWithTag("receipt-import-confirm").performClick()
        item("item-owners-new").assertTextEquals("Henüz atanmadı")
        compose.onNodeWithTag("financial-net").assertDoesNotExist()
        compose.onNodeWithTag("item-save-history").assertIsNotEnabled()
        item("item-people").assertIsEnabled()
        assertEquals(ReceiptDeliveryOutcome.CANCELLED, acknowledgements.single { it.deliveryId == "cancelled" }.outcome)
    }

    @Test fun sourceWarningsRemainAfterEditingDeletingAndSwitchingTabs() {
        show(delivery())
        item("receipt-warning-DETECTED_TOTAL_MISMATCH").assertExists()
        item("item-edit-r1").performClick()
        compose.onNodeWithTag("item-name").performScrollTo().performTextReplacement("Düzeltilmiş yemek")
        compose.hideVisibleDialogIme(); compose.onNodeWithTag("item-save").performClick()
        item("receipt-confidence-r1").assertExists()
        item("item-delete-r1").performClick(); compose.onNodeWithTag("item-delete-confirm").performClick()
        item("receipt-confidence-summary").assertTextEquals("Kaynak fişte 1 şüpheli ürün vardı. Düzenleme veya silme kaynak uyarısını kendiliğinden kaldırmaz.")
        compose.onNodeWithTag("app-split-mode-equal").performClick()
        compose.onNodeWithTag("app-split-mode-items").performClick()
        item("receipt-warning-DETECTED_TOTAL_MISMATCH").assertExists()
        item("receipt-import-total").assertTextEquals("Aktarılan toplam: 150,00 TL")
        assertEquals(0, records().size)
    }

    @Test fun duplicateDeliveryAndActivityRecreationKeepEditsAndDoNotReimport() {
        show(delivery())
        item("item-edit-r1").performClick()
        compose.onNodeWithTag("item-name").performScrollTo().performTextReplacement("Benim düzenlemem")
        compose.hideVisibleDialogIme(); compose.onNodeWithTag("item-save").performClick()
        deliver(delivery())
        compose.onNodeWithTag("receipt-import-confirmation").assertDoesNotExist()
        assertEquals(1, acknowledgements.count { it.deliveryId == "ticket" })
        recreateHost()
        item("receipt-import-restored").assertExists()
        compose.onNodeWithTag("item-list").performScrollToNode(hasText("Benim düzenlemem"))
        compose.onNodeWithText("Benim düzenlemem").assertExists()
        compose.onNodeWithTag("receipt-import-confirmation").assertDoesNotExist()
        item("receipt-confidence-r1").assertExists()
        assertTrue(records().isEmpty())
    }

    @Test fun manualAndEqualDraftsArePreservedWhenReceiptReplacementIsCancelled() {
        show()
        compose.onNodeWithTag("app-split-mode-equal").assertIsSelected()
        inList("split-list", "split-choice-a").performClick()
        input("split-list", "split-amount", "300")
        compose.onNodeWithTag("split-calculate").performClick()
        compose.onNodeWithTag("app-split-mode-items").performClick()
        addManualProduct()
        deliver(delivery())
        compose.onNodeWithTag("receipt-import-cancel").performClick()
        compose.onNodeWithTag("receipt-import-summary").assertDoesNotExist()
        compose.onNodeWithTag("item-list").performScrollToNode(hasText("Manuel ürün"))
        compose.onNodeWithText("Manuel ürün").assertExists()
        compose.onNodeWithTag("app-split-mode-equal").performClick()
        inList("split-list", "split-share-a").assertTextEquals("300,00 TL")
    }

    @Test fun invalidImportShowsFailureWithoutOverwritingAManualDraft() {
        show(); compose.onNodeWithTag("app-split-mode-items").performClick(); addManualProduct()
        val invalid = ReceiptSplitSnapshot(emptyList<SplitLineItem>(), 0, null, false,
            emptyList(), listOf(ReceiptTotalWarning.MISSING_DETECTED_TOTAL), null, null)
        deliver(ReceiptSplitDelivery("invalid", invalid))
        compose.onNodeWithTag("receipt-import-error").assertTextEquals("Fiş aktarılamadı. Önceki taslak korundu; fiş bilgilerini kontrol edip yeni teslim kimliğiyle yeniden dene.")
        compose.onNodeWithTag("receipt-import-error-dismiss").performClick()
        compose.onNodeWithTag("item-list").performScrollToNode(hasText("Manuel ürün"))
        compose.onNodeWithText("Manuel ürün").assertExists()
        compose.onNodeWithTag("receipt-import-summary").assertDoesNotExist()
        assertEquals(ReceiptDeliveryOutcome.FAILED, acknowledgements.single { it.deliveryId == "invalid" }.outcome)
    }

    @Test fun compactImportedActionsRemainFullSizeAcrossImeAndBack() {
        show(delivery()); chooseGroup(); assignShared("r1"); assignShared("r2")
        assertEquals(320, compose.activity.resources.configuration.screenWidthDp)
        assertEquals(1.6f, compose.activity.resources.configuration.fontScale, 0.01f)
        input("item-list", "adjustment-tip-input", "5")
        item("adjustment-tip-input").performClick()
        compose.waitUntil(10000) { imeVisible() }
        compose.onNodeWithTag("item-list").performScrollToNode(hasTestTag("item-calculate"))
        val calculate = compose.onNodeWithTag("item-calculate").getUnclippedBoundsInRoot()
        val save = compose.onNodeWithTag("item-save-history").getUnclippedBoundsInRoot()
        assertTrue(calculate.bottom - calculate.top >= 48.dp)
        assertTrue(save.bottom - save.top >= 48.dp)
        assertTrue(save.top - calculate.bottom >= 12.dp)
        onView(isRoot()).perform(pressBack()); compose.waitUntil(10000) { !imeVisible() }
        assertDockedGap()
        compose.onNodeWithTag("item-calculate").performTouchInput { click() }
        compose.onNodeWithTag("item-save-history").performTouchInput { click() }; waitSaved()
        assertEquals(15500L, records().single().totals.netKurus)
        onView(isRoot()).perform(pressBack())
        compose.waitUntil(10000) { backCount == 1 }
    }

    @Test fun missingPendingPayloadAfterRecreationRequiresRedelivery() {
        show(); compose.onNodeWithTag("app-split-mode-items").performClick(); addManualProduct()
        deliver(delivery())
        compose.onNodeWithTag("receipt-import-confirmation").assertExists()
        compose.runOnIdle { incoming.value = null }
        recreateHost()
        compose.onNodeWithTag("receipt-import-confirmation").assertTextEquals("Bekleyen fiş verisi geri yüklenemedi. Kaynağından aynı teslim kimliğiyle yeniden gönderilmeli. Mevcut taslak korundu.")
        compose.onNodeWithTag("receipt-import-confirm").assertIsNotEnabled()
        deliver(delivery())
        compose.onNodeWithTag("receipt-import-confirm").assertIsEnabled().performClick()
        item("receipt-import-count").assertTextEquals("2 ürün aktarıldı")
    }

    @Test fun unsavedProductDialogIsNotSilentlyDiscardedByADelivery() {
        show(); compose.onNodeWithTag("app-split-mode-items").performClick()
        item("item-add").performClick()
        compose.onNodeWithTag("item-name").performScrollTo().performTextInput("Kaybolmasın")
        compose.hideVisibleDialogIme()
        deliver(delivery())
        compose.onNodeWithTag("receipt-import-confirmation").assertExists()
        compose.onNodeWithTag("receipt-import-cancel").performClick()
        compose.onNodeWithTag("item-name").assertTextContains("Kaybolmasın")
        compose.onNodeWithTag("receipt-import-summary").assertDoesNotExist()
    }

    @Test fun zeroPriceReservedLookingIdAndExtremeDetectedTotalRemainSafeInUi() {
        val source = ConfirmedReceiptSplitAdapter.adapt(ConfirmedReceipt(
            listOf(ReceiptItem("header", "İkram", 1, 0, true)), null, 0, Long.MIN_VALUE, false))
        show(ReceiptSplitDelivery("edge", source))
        item("receipt-warning-DETECTED_TOTAL_MISMATCH").assertTextEquals("Kaynak fiş toplamı (doğrulanamayan kaynak tutarı) aktarılan ürün toplamıyla eşleşmiyordu. Fark otomatik uygulanmadı.")
        item("item-card-header").assertExists()
        item("receipt-confidence-header").assertExists()
        assertTrue(records().isEmpty())
    }

    private fun show(delivery: ReceiptSplitDelivery? = null) {
        incoming.value = delivery
        compose.runOnUiThread {
            model = ViewModelProvider(compose.activity, PeopleGroupsAppViewModel.factory {
                PaySnapDatabaseFactory.create(context, name).also { connections.add(it) }
            })[PeopleGroupsAppViewModel::class.java]
        }
        compose.setContent(hostContent)
        ready()
        if (delivery != null) compose.waitUntil(10000) { acknowledgements.any { it.deliveryId == delivery.deliveryId } }
        compose.waitForIdle()
    }
    private fun ready() { compose.waitUntil(15000) {
        (model.state.value as? PeopleGroupsAppState.Ready)?.coordinator?.state?.value?.let { !it.isLoading && it.snapshot != null } == true
    }; compose.waitForIdle() }
    private fun recreateHost() {
        val old = model
        compose.activityRule.scenario.recreate()
        compose.activityRule.scenario.onActivity {
            assertSame(old, ViewModelProvider(it)[PeopleGroupsAppViewModel::class.java])
            it.setContent(content = hostContent)
        }
        ready()
    }
    private fun deliver(delivery: ReceiptSplitDelivery) {
        compose.runOnIdle { incoming.value = delivery }
        compose.waitForIdle()
    }
    private fun chooseGroup() {
        item("item-people").performClick()
        compose.onNodeWithTag("item-mode-group").performScrollTo().performClick()
        compose.onNodeWithTag("split-group-g").performScrollTo().performClick()
        compose.onNodeWithTag("item-selection-save").performClick()
    }
    private fun assignShared(id: String) {
        item("item-assign-$id").performClick()
        compose.onNodeWithTag("item-allocation-SHARED").performScrollTo().performClick()
        for (person in listOf("a", "b")) compose.onNodeWithTag("split-choice-$person").performScrollTo().performClick()
        compose.onNodeWithTag("item-allocation-save").performClick()
    }
    private fun assignQuantities(id: String, complete: Boolean = true) {
        item("item-assign-$id").performClick()
        compose.onNodeWithTag("item-allocation-QUANTITIES").performScrollTo().performClick()
        for (person in if (complete) listOf("b", "a") else listOf("b")) {
            compose.onNodeWithTag("item-count-$person").performScrollTo().performClick().performTextReplacement("1")
            compose.hideVisibleDialogIme()
        }
        compose.onNodeWithTag("item-allocation-save").performClick()
    }
    private fun addManualProduct() {
        item("item-add").performClick()
        compose.onNodeWithTag("item-name").performScrollTo().performTextInput("Manuel ürün")
        compose.onNodeWithTag("item-price").performScrollTo().performTextInput("10")
        compose.hideVisibleDialogIme(); compose.onNodeWithTag("item-save").performClick()
    }
    private fun input(list: String, tag: String, value: String) {
        inList(list, tag).performClick().performTextReplacement(value)
        compose.onNodeWithTag(tag).performImeAction()
        compose.waitUntil(10000) { !imeVisible() }; compose.waitForIdle()
    }
    private fun inList(list: String, tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag(list).performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag).performScrollTo()
    }
    private fun item(tag: String) = inList("item-list", tag)
    private fun waitSaved() { compose.waitUntil(10000) { compose.onAllNodesWithTag("item-save-history-success").fetchSemanticsNodes().isNotEmpty() } }
    private fun records() = io { BillHistoryStore(connections.single()).listRecent() }
    private fun assertDockedGap() {
        val calculate = compose.onNodeWithTag("item-calculate").assertIsDisplayed().assertHasClickAction().assertHeightIsAtLeast(48.dp).fetchSemanticsNode()
        val save = compose.onNodeWithTag("item-save-history").assertIsDisplayed().assertHasClickAction().assertHeightIsAtLeast(48.dp).fetchSemanticsNode()
        val gap = with(compose.density) { 12.dp.toPx() }
        assertTrue(save.boundsInRoot.top - calculate.boundsInRoot.bottom >= gap - 1f)
        assertTrue(save.touchBoundsInRoot.top - calculate.touchBoundsInRoot.bottom >= gap - 1f)
        assertEquals(calculate.boundsInRoot.left, save.boundsInRoot.left, 1f)
        assertEquals(calculate.boundsInRoot.right, save.boundsInRoot.right, 1f)
    }
    private fun imeVisible() = compose.runOnUiThread {
        ViewCompat.getRootWindowInsets(compose.activity.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true
    }
    private fun fingerprint(): Map<String, String> = listOf("", "-wal", "-shm").mapNotNull { suffix ->
        val file = context.getDatabasePath(PeopleGroupsAppViewModel.DATABASE_NAME + suffix)
        if (!file.exists()) null else suffix to MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
    }.toMap()
    private fun delivery(id: String = "ticket", firstId: String = "r1") = ReceiptSplitDelivery(id,
        ConfirmedReceiptSplitAdapter.adapt(ConfirmedReceipt(listOf(ReceiptItem(firstId, "Ortak yemek", 3, 10000, true),
            ReceiptItem("r2", "Çay", 2, 5000)), "Test Mekanı", 15000, 16000, false)))
    private fun <T> io(action: suspend () -> T): T = runBlocking(Dispatchers.IO) { action() }
}
