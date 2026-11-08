package com.example.paysnap.ui.split.receipt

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
import com.example.paysnap.AppScreen
import com.example.paysnap.MainActivity
import com.example.paysnap.MainNavigationViewModel
import com.example.paysnap.data.local.room.database.*
import com.example.paysnap.data.local.room.persistence.*
import com.example.paysnap.domain.model.*
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.people.app.*
import com.example.paysnap.ui.testing.CompactEmulatorRule
import com.example.paysnap.ui.testing.hideVisibleDialogIme
import com.example.paysnap.ui.verification.ReceiptVerificationViewModel
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

/** Actual MainActivity content/callback. Input enters its existing navigation VM; no OCR/demo hook. */
class MainActivityReceiptHandoffTest {
    val compose = createEmptyComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(CompactEmulatorRule(setOf(
        "compactImportedReceiptKeepsImeButtonsSeparatedAndSaves"
    ))).around(compose)
    private val context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val name = "root-receipt-handoff-test-${UUID.randomUUID()}.db"
    private val connections = CopyOnWriteArrayList<PaySnapDatabase>()
    private var scenario: ActivityScenario<MainActivity>? = null
    private lateinit var people: PeopleGroupsAppViewModel
    private lateinit var navigation: MainNavigationViewModel
    private lateinit var handoff: ReceiptHandoffViewModel
    private lateinit var host: View
    private val productionBefore = fingerprint()
    private val directory = PeopleManagementState(listOf(ManagedPerson(Person("a", "Ahmet")), ManagedPerson(Person("b", "Ayşe"))),
        listOf(PersonGroup("g", "Masa", listOf("b", "a"))))

    @After fun cleanup() {
        try {
            scenario?.close(); scenario = null
            if (::people.isInitialized) io { withTimeout(15000) { people.awaitClosed() } }
        } finally {
            connections.forEach { it.close() }
            check(name.startsWith("root-receipt-handoff-test-")); context.deleteDatabase(name)
            assertEquals("Production DB/WAL/SHM must remain untouched", productionBefore, fingerprint())
        }
    }

    @Test fun finalUiEditedReceiptDoubleCallbackNavigatesAssignsAdjustsAndSaves() {
        launch(); verify(source())
        compose.onNodeWithText("İlk isim").performClick()
        compose.onNodeWithText("Ürün Adı").performTextReplacement("Onaylanan yemek")
        compose.onNodeWithContentDescription("Adet Artır").performClick().performClick()
        compose.onNodeWithText("Toplam Tutar (₺)").performTextReplacement("1.00")
        compose.hideVisibleDialogIme(); compose.onNodeWithText("Kaydet").performClick()
        compose.onNodeWithText(CONFIRM).performClick()
        compose.onNodeWithText("Toplam Tutmuyor!").assertExists()
        compose.onNodeWithText("Yine de Devam Et").performSemanticsAction(SemanticsActions.OnClick) { click -> click(); click() }
        ready()
        item("receipt-import-total").assertTextEquals("Aktarılan toplam: 51,00 TL")
        item("receipt-warning-DETECTED_TOTAL_MISMATCH").assertExists()
        item("receipt-confidence-r2").assertExists()
        item("item-card-r1").assertExists(); compose.onNodeWithText("Onaylanan yemek").assertExists()
        assertNull(handoff.state.value.pending)
        compose.onNodeWithTag("receipt-import-confirmation").assertDoesNotExist()
        assertTrue(records().isEmpty()) // APPLIED is not a Room save.
        chooseAndAssign(); input("adjustment-discount-input", "10"); input("adjustment-tip-input", "5")
        compose.onNodeWithTag("item-calculate").performClick()
        item("financial-net").assertTextEquals("46,00 TL")
        save()
        val record = records().single()
        assertEquals("Fişten bölüştürme", record.title)
        assertEquals(listOf("r1", "r2"), record.items.map { it.id })
        assertEquals(listOf("Onaylanan yemek", "Çay"), record.items.map { it.name })
        assertEquals(listOf(3, 2), record.items.map { it.quantity })
        assertEquals(listOf(100L, 5000L), record.items.map { it.lineTotalKurus })
        assertEquals(listOf("b", "a"), record.participants.map { it.person.id })
        assertEquals(4600L, record.totals.netKurus)
        assertGap()
    }

    @Test fun cancelledMismatchAndVerificationBackNeverImport() {
        launch(); verify(source())
        compose.runOnIdle { verification().setDetectedTotal(null) }
        compose.onNodeWithText(CONFIRM).performClick()
        compose.onNodeWithText("Düzenlemeye Dön").performClick()
        assertTrue(navigation.currentScreen.value is AppScreen.Verification)
        assertNull(handoff.state.value.pending)
        compose.onNodeWithContentDescription("Geri Dön").performClick()
        compose.onNodeWithTag("app-bill-split-entry").performClick(); ready()
        compose.onNodeWithTag("app-split-mode-equal").assertIsSelected()
        compose.onNodeWithTag("app-split-mode-items").performClick()
        compose.onNodeWithTag("receipt-import-summary").assertDoesNotExist()
        assertTrue(records().isEmpty())
    }

    @Test fun occupiedCalculatedDraftSurvivesScanAndCancelThenSavesOriginalResult() {
        launch(); verify(source()); confirm(); chooseAndAssign()
        compose.onNodeWithTag("item-calculate").performClick()
        item("financial-net").assertTextEquals("53,00 TL")
        val calculation = (people.state.value as PeopleGroupsAppState.Ready).history
        compose.onNodeWithTag("app-bill-split-back").performClick()
        verify(source().copy(items = listOf(ReceiptItem("new", "Yeni", 1, 900)), detectedTotalKurus = 900))
        confirm()
        compose.onNodeWithTag("receipt-import-confirmation").assertExists()
        compose.onNodeWithTag("receipt-import-cancel").performClick()
        // ReceiptImportSession acknowledges through LaunchedEffect, after the click's frame.
        compose.waitUntil(10000) { handoff.state.value.pending == null }
        assertNull(handoff.state.value.pending)
        assertSame(calculation, (people.state.value as PeopleGroupsAppState.Ready).history)
        item("financial-net").assertTextEquals("53,00 TL")
        save(); assertEquals(5300L, records().single().totals.netKurus)
        item("item-card-r1").assertExists()
    }

    @Test fun identicalRealReceiptsRemainDistinctAndNewVerificationUsesItsOwnEditor() {
        launch(); verify(source()); confirm()
        item("item-edit-r1").performClick()
        compose.onNodeWithTag("item-name").performScrollTo().performTextReplacement("B düzenlemesi")
        compose.hideVisibleDialogIme(); compose.onNodeWithTag("item-save").performClick()
        compose.onNodeWithTag("app-bill-split-back").performClick()
        verify(source()); compose.onNodeWithText("İlk isim").assertExists(); confirm()
        compose.onNodeWithTag("receipt-import-confirmation").assertExists()
        compose.onNodeWithTag("receipt-import-confirm").performClick()
        item("item-card-r1").assertExists(); compose.onNodeWithText("İlk isim").assertExists()
        item("item-owners-r1").assertTextEquals("Henüz atanmadı")
        compose.onNodeWithText("B düzenlemesi").assertDoesNotExist()
        assertNull(handoff.state.value.pending)
    }

    @Test fun adapterFailureIsVisibleAndCorrectedVerificationRetriesSafely() {
        launch(); verify(ParsedReceipt(items = listOf(ReceiptItem("bad", "Negatif", 1, -100)), detectedTotalKurus = -100))
        compose.onNodeWithText(CONFIRM).performClick()
        compose.onNodeWithText("Fiş aktarılamadı. Ürün bilgilerini kontrol edip yeniden onayla.").assertExists()
        assertTrue(navigation.currentScreen.value is AppScreen.Verification)
        assertNull(handoff.state.value.pending)
        compose.onNodeWithText("Kapat").performClick()
        compose.runOnIdle {
            verification().updateItem(ReceiptItem("bad", "Düzeltildi", 3, 100))
            verification().setDetectedTotal(100)
        }
        confirm(); item("receipt-import-total").assertTextEquals("Aktarılan toplam: 1,00 TL")
        item("item-card-bad").assertExists(); compose.onNodeWithText("Düzeltildi").assertExists()
        assertTrue(records().isEmpty())
    }

    @Test fun recreationRetainsPendingPayloadThenBackCancelsWithoutReplacingDraft() {
        launch(); verify(source()); confirm()
        compose.onNodeWithTag("app-bill-split-back").performClick()
        verify(source().copy(items = listOf(ReceiptItem("new", "Yeni", 1, 100)), detectedTotalKurus = 100)); confirm()
        val pending = handoff.state.value.pending!!
        scenario!!.recreate(); scenario!!.onActivity { host = it.window.decorView }
        ready()
        assertSame(pending, handoff.state.value.pending)
        compose.onNodeWithTag("receipt-import-confirm").assertIsEnabled()
        onView(isRoot()).perform(pressBack())
        compose.onNodeWithTag("receipt-import-confirmation").assertDoesNotExist()
        item("item-card-r1").assertExists(); item("receipt-import-restored").assertExists()
        assertNull(handoff.state.value.pending)
        onView(isRoot()).perform(pressBack())
        compose.onNodeWithTag("app-bill-split-entry").assertExists()
    }

    @Test fun recreationAfterAppliedKeepsEditsWithoutImportingAgain() {
        launch(); verify(source()); confirm()
        item("item-edit-r1").performClick()
        compose.onNodeWithTag("item-name").performScrollTo().performTextReplacement("Korunan düzenleme")
        compose.hideVisibleDialogIme(); compose.onNodeWithTag("item-save").performClick()
        scenario!!.recreate(); scenario!!.onActivity { host = it.window.decorView }
        ready(); item("item-card-r1").assertExists(); compose.onNodeWithText("Korunan düzenleme").assertExists()
        compose.onNodeWithTag("receipt-import-confirmation").assertDoesNotExist()
        assertNull(handoff.state.value.pending)
        assertTrue(records().isEmpty())
    }

    @Test fun independentEntryIsStillFreshEqualSplitAfterReceiptBack() {
        launch(); verify(source()); confirm()
        compose.onNodeWithTag("app-bill-split-back").performClick()
        compose.onNodeWithTag("app-bill-split-entry").performClick(); ready()
        compose.onNodeWithTag("app-split-mode-equal").assertIsSelected()
        compose.onNodeWithTag("app-split-mode-items").performClick()
        compose.onNodeWithTag("receipt-import-summary").assertDoesNotExist()
        compose.onNodeWithTag("item-calculate").assertIsNotEnabled()
    }

    @Test fun compactImportedReceiptKeepsImeButtonsSeparatedAndSaves() {
        launch(); verify(source()); confirm(); chooseAndAssign()
        assertEquals(320, context.resources.configuration.screenWidthDp)
        assertEquals(1.6f, context.resources.configuration.fontScale, 0.01f)
        input("adjustment-tip-input", "5")
        item("adjustment-tip-input").performClick()
        compose.waitUntil(10000) { imeVisible() }
        compose.onNodeWithTag("item-list").performScrollToNode(hasTestTag("item-calculate"))
        val calculate = compose.onNodeWithTag("item-calculate").getUnclippedBoundsInRoot()
        val save = compose.onNodeWithTag("item-save-history").getUnclippedBoundsInRoot()
        assertTrue(calculate.bottom - calculate.top >= 48.dp)
        assertTrue(save.bottom - save.top >= 48.dp)
        assertTrue(save.top - calculate.bottom >= 12.dp)
        onView(isRoot()).perform(pressBack()); compose.waitUntil(10000) { !imeVisible() }
        assertGap()
        compose.onNodeWithTag("item-calculate").performTouchInput { click() }
        item("financial-net").assertTextEquals("58,00 TL")
        save(); assertEquals(5800L, records().single().totals.netKurus); assertGap()
    }

    private fun launch() {
        val seed = PaySnapDatabaseFactory.create(context, name)
        try { io { PeopleRoomStore(seed).saveTransition(PeopleManagementState(), directory) } } finally { seed.close() }
        scenario = ActivityScenario.launch(MainActivity::class.java).also { s -> s.onActivity {
            host = it.window.decorView
            people = ViewModelProvider(it, PeopleGroupsAppViewModel.factory {
                PaySnapDatabaseFactory.create(context, name).also { db -> connections.add(db) }
            })[PeopleGroupsAppViewModel::class.java]
            navigation = ViewModelProvider(it)[MainNavigationViewModel::class.java]
            handoff = ViewModelProvider(it)[ReceiptHandoffViewModel::class.java]
        } }
    }
    private fun verify(receipt: ParsedReceipt) {
        compose.runOnIdle { navigation.navigateToVerification(receipt, null) }
        compose.onNodeWithText(CONFIRM).assertExists(); compose.waitForIdle()
    }
    private fun verification(): ReceiptVerificationViewModel {
        val screen = navigation.currentScreen.value as AppScreen.Verification
        lateinit var model: ReceiptVerificationViewModel
        scenario!!.onActivity { model = ViewModelProvider(it)["receipt-verification:${screen.handoffEventId}", ReceiptVerificationViewModel::class.java] }
        return model
    }
    private fun confirm() { compose.onNodeWithText(CONFIRM).performClick(); ready() }
    private fun ready() {
        compose.waitUntil(15000) { (people.state.value as? PeopleGroupsAppState.Ready)?.coordinator?.state?.value
            ?.let { !it.isLoading && it.snapshot != null } == true }
        compose.waitForIdle()
        assertEquals(AppScreen.BillSplit, navigation.currentScreen.value)
    }
    private fun chooseAndAssign() {
        item("item-people").performClick()
        compose.onNodeWithTag("item-mode-group").performScrollTo().performClick()
        compose.onNodeWithTag("split-group-g").performScrollTo().performClick()
        compose.onNodeWithTag("item-selection-save").performClick()
        for (id in listOf("r1", "r2")) {
            item("item-assign-$id").performClick()
            compose.onNodeWithTag("item-allocation-SHARED").performScrollTo().performClick()
            for (person in listOf("a", "b")) compose.onNodeWithTag("split-choice-$person").performScrollTo().performClick()
            compose.onNodeWithTag("item-allocation-save").performClick()
        }
    }
    private fun item(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("item-list").performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag).performScrollTo()
    }
    private fun input(tag: String, value: String) {
        item(tag).performClick().performTextReplacement(value)
        compose.onNodeWithTag(tag).performImeAction(); compose.waitUntil(10000) { !imeVisible() }
    }
    private fun save() {
        compose.onNodeWithTag("item-save-history").assertIsEnabled().performTouchInput { click() }
        compose.waitUntil(10000) { compose.onAllNodesWithTag("item-save-history-success").fetchSemanticsNodes().isNotEmpty() }
    }
    private fun assertGap() {
        compose.waitUntil(10000) { compose.onNodeWithTag("item-calculate").isDisplayed() && compose.onNodeWithTag("item-save-history").isDisplayed() }
        val a = compose.onNodeWithTag("item-calculate").assertHeightIsAtLeast(48.dp).assertHasClickAction().fetchSemanticsNode()
        val b = compose.onNodeWithTag("item-save-history").assertHeightIsAtLeast(48.dp).assertHasClickAction().fetchSemanticsNode()
        val gap = with(compose.density) { 12.dp.toPx() }
        assertTrue(b.boundsInRoot.top - a.boundsInRoot.bottom >= gap - 1f)
        assertTrue(b.touchBoundsInRoot.top - a.touchBoundsInRoot.bottom >= gap - 1f)
        assertEquals(a.boundsInRoot.left, b.boundsInRoot.left, 1f); assertEquals(a.boundsInRoot.right, b.boundsInRoot.right, 1f)
    }
    private fun records() = io { BillHistoryStore(connections.single()).listRecent() }
    private fun imeVisible() = compose.runOnUiThread { ViewCompat.getRootWindowInsets(host)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
    private fun fingerprint() = listOf("", "-wal", "-shm").mapNotNull { suffix ->
        val file = context.getDatabasePath(PeopleGroupsAppViewModel.DATABASE_NAME + suffix)
        if (file.exists()) suffix to MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) } else null
    }.toMap()
    private fun source() = ParsedReceipt(merchantName = "Gerçek callback fixture", items = listOf(
        ReceiptItem("r1", "İlk isim", 1, 300), ReceiptItem("r2", "Çay", 2, 5000, true)), detectedTotalKurus = 5300)
    private fun <T> io(action: suspend () -> T): T = runBlocking(Dispatchers.IO) { action() }
    private companion object { const val CONFIRM = "Adisyonu Onayla ve Masaya Bölüştür" }
}
