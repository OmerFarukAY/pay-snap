package com.example.paysnap.ui.split.app

import android.graphics.Bitmap
import android.view.View
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.pressBack
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paysnap.MainActivity
import com.example.paysnap.data.local.room.database.PaySnapDatabase
import com.example.paysnap.data.local.room.persistence.PeopleRoomStore
import com.example.paysnap.domain.calculator.*
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.people.app.PeopleGroupsAppState
import com.example.paysnap.ui.people.app.PeopleGroupsAppViewModel
import com.example.paysnap.ui.split.TurkishMoney
import com.example.paysnap.ui.testing.hideVisibleDialogIme
import com.example.paysnap.ui.testing.CompactEmulatorRule
import java.io.File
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

/** Real MainActivity; existing VM key injects only a disposable Room fixture. */
class MainActivitySplitModesTest {
    val compose = createEmptyComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(CompactEmulatorRule(setOf(
        "d_compactTabsAndCalculateButtonsRemainAccessible"
    ))).around(compose)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext.applicationContext
    private val name = "paysnap-modes-test-${UUID.randomUUID()}.db"
    private val databases = CopyOnWriteArrayList<PaySnapDatabase>()
    private val opens = AtomicInteger()
    private var scenario: ActivityScenario<MainActivity>? = null
    private lateinit var model: PeopleGroupsAppViewModel
    private lateinit var host: View
    private val productionBefore = fingerprint()
    private val directory = PeopleManagementState(listOf(ManagedPerson(Person("a", "Ahmet")), ManagedPerson(Person("b", "Ayşe"))),
        listOf(PersonGroup("g", "Akşam yemeği", listOf("b", "a"))))

    @After fun cleanUp() {
        scenario?.close()
        if (::model.isInitialized) runBlocking { withTimeout(15000) { model.awaitClosed() } }
        databases.forEach { it.close() }
        context.deleteDatabase(name)
        assertEquals("Production DB/WAL/SHM must remain untouched", productionBefore, fingerprint())
    }

    @Test fun a_launcherTabsReuseOneRoomOwnerAndKeepDraftsSeparate() {
        launch(); enter()
        val coordinator = (model.state.value as PeopleGroupsAppState.Ready).coordinator
        productTab(); createAssignedProduct()
        input("item-list", "adjustment-discount-input", "10")
        input("item-list", "adjustment-tip-input", "5")
        calculateItems()
        val original = ItemAssignmentState(directory.participantsForGroup("g"), listOf(SplitLineItem("i", "Ortak yemek", 10000)),
            allocations = mapOf("i" to ItemAllocation.Shared(listOf("a", "b"))))
        val expected = BillAdjustmentCalculator.calculate(original, DiscountPolicy(BillAdjustment.Fixed("d", 1000)), TipPolicy(BillAdjustment.Fixed("t", 500)))
        expected.personShares.forEach { item("item-share-${it.participant.id}").assertTextEquals(TurkishMoney.format(it.amounts.netKurus)) }
        item("financial-net").assertTextEquals(TurkishMoney.format(expected.totals.netKurus))

        compose.onNodeWithTag("app-split-mode-equal").performClick()
        compose.onNodeWithTag("item-split-screen").assertDoesNotExist()
        inList("split-list", "split-choice-a").performClick()
        input("split-list", "split-amount", "300")
        compose.onNodeWithTag("split-calculate").performClick()
        inList("split-list", "split-share-a").assertTextEquals("300,00 TL")
        productTab()
        item("financial-net").assertTextEquals(TurkishMoney.format(expected.totals.netKurus))
        compose.onNodeWithTag("item-calculate").assertIsNotEnabled()
        item("adjustment-discount-input").assertTextContains("10")
        item("financial-net").assertTextEquals("95,00 TL")
        compose.onNodeWithTag("app-split-mode-equal").performClick()
        inList("split-list", "split-amount").assertTextContains("300")
        inList("split-list", "split-share-a").assertTextEquals("300,00 TL")
        compose.onNodeWithTag("split-calculate").assertIsNotEnabled()
        assertSame(coordinator, (model.state.value as PeopleGroupsAppState.Ready).coordinator)
        assertEquals(1, opens.get())
        val stored = runBlocking(Dispatchers.IO) { PeopleRoomStore(databases.single()).load() }
        assertEquals(directory.people, stored.people)
        assertEquals(directory.groups.map { it.memberIds }, stored.groups.map { it.memberIds })
    }

    @Test fun b_keyboardBackHidesImeBeforeLeavingProductRoute() {
        launch(); enter(); productTab()
        item("adjustment-discount-input").performClick()
        compose.onNodeWithTag("adjustment-discount-input").performTextInput("1")
        compose.waitUntil(10000) { imeVisible() }
        onView(isRoot()).perform(pressBack())
        compose.waitUntil(10000) { !imeVisible() }
        compose.onNodeWithTag("app-split-mode-items").assertIsSelected()
        compose.onNodeWithTag("item-split-screen").assertExists()
        onView(isRoot()).perform(pressBack())
        compose.onNodeWithTag("app-bill-split-entry").assertIsDisplayed()
        compose.onNodeWithText("Kamera ile Adisyon Tara").assertHasClickAction()
        assertEquals(1, opens.get())
    }

    @Test fun c_recreationRestoresProductTabAndInputsButDropsFinancialResult() {
        launch(); enter(); productTab(); createAssignedProduct()
        input("item-list", "adjustment-discount-input", "10")
        calculateItems(); item("financial-net").assertTextEquals("90,00 TL")
        val owner = model
        scenario!!.recreate()
        scenario!!.onActivity { host = it.window.decorView; assertSame(owner, ViewModelProvider(it)[PeopleGroupsAppViewModel::class.java]) }
        ready()
        compose.onNodeWithTag("app-split-mode-items").assertIsSelected()
        compose.onNodeWithTag("financial-summary").assertDoesNotExist()
        item("adjustment-discount-input").assertTextContains("10")
        calculateItems(); item("financial-net").assertTextEquals("90,00 TL")
        assertEquals(1, opens.get())
    }

    /** The outer rule supplies/restores 320 dp / 1.6 fontScale without changing other tests. */
    @Test fun d_compactTabsAndCalculateButtonsRemainAccessible() {
        launch(); enter()
        compose.onNodeWithTag("app-split-mode-equal").assertIsDisplayed().assertIsSelected().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("split-calculate").assertIsDisplayed()
        productTab()
        compose.onNodeWithTag("app-split-mode-items").assertIsDisplayed().assertIsSelected().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("item-calculate").assertIsDisplayed()
        item("adjustment-tip-input").assertIsDisplayed()
        capture("06-main-tabs-compact")
        compose.onNodeWithTag("app-bill-split-back").performClick()
        compose.onNodeWithTag("app-bill-split-entry").assertIsDisplayed()
    }

    @Test fun e_roomChangesInvalidateResultsEvenWhileTheirTabIsNotComposed() {
        launch(); enter(); productTab(); createAssignedProduct()
        input("item-list", "adjustment-discount-input", "10")
        calculateItems(); item("financial-net").assertTextEquals("90,00 TL")
        compose.onNodeWithTag("app-split-mode-equal").performClick()
        inList("split-list", "split-choice-a").performClick()
        input("split-list", "split-amount", "300")
        compose.onNodeWithTag("split-calculate").performClick()
        val coordinator = (model.state.value as PeopleGroupsAppState.Ready).coordinator
        assertTrue(runBlocking { withTimeout(15000) { coordinator.setGroupMembers("g", listOf("a", "b")).await().succeeded } })
        productTab()
        compose.onNodeWithTag("financial-summary").assertDoesNotExist()
        compose.onNodeWithTag("item-calculate").assertIsEnabled()
        calculateItems(); item("financial-net").assertTextEquals("90,00 TL")
        assertTrue(runBlocking { withTimeout(15000) { coordinator.renamePerson("a", "Yeni Ahmet").await().succeeded } })
        compose.waitForIdle()
        compose.onNodeWithTag("financial-summary").assertDoesNotExist()
        compose.onNodeWithTag("item-calculate").assertIsEnabled()
        compose.onNodeWithTag("app-split-mode-equal").performClick()
        compose.onNodeWithTag("split-calculate").assertIsEnabled()
        compose.onNodeWithTag("split-totals").assertDoesNotExist()
        assertEquals(1, opens.get())
    }

    @Test fun f_leavingRouteDiscardsBothResultsAndDraftsOnReentry() {
        launch(); enter(); productTab(); createAssignedProduct()
        input("item-list", "adjustment-tip-input", "5")
        calculateItems(); item("financial-net").assertTextEquals("105,00 TL")
        compose.onNodeWithTag("app-split-mode-equal").performClick()
        inList("split-list", "split-choice-a").performClick()
        input("split-list", "split-amount", "300")
        compose.onNodeWithTag("split-calculate").performClick()
        inList("split-list", "split-share-a").assertTextEquals("300,00 TL")
        compose.onNodeWithTag("app-bill-split-back").performClick()
        enter()
        compose.onNodeWithTag("split-calculate").assertIsNotEnabled()
        compose.onNodeWithTag("split-totals").assertDoesNotExist()
        assertEquals("", inList("split-list", "split-amount").fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        productTab()
        compose.onNodeWithTag("item-calculate").assertIsNotEnabled()
        compose.onNodeWithTag("financial-summary").assertDoesNotExist()
        assertEquals("", item("adjustment-tip-input").fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        compose.onNodeWithText("Ortak yemek").assertDoesNotExist()
        assertEquals(1, opens.get())
    }

    private fun launch() {
        runBlocking(Dispatchers.IO) {
            val db = Room.databaseBuilder(context, PaySnapDatabase::class.java, name).build()
            try { PeopleRoomStore(db).saveTransition(PeopleManagementState(), directory) } finally { db.close() }
        }
        scenario = ActivityScenario.launch(MainActivity::class.java).also { scenario -> scenario.onActivity {
            host = it.window.decorView
            model = ViewModelProvider(it, PeopleGroupsAppViewModel.factory {
                opens.incrementAndGet()
                Room.databaseBuilder(context, PaySnapDatabase::class.java, name).build().also { databases.add(it) }
            })[PeopleGroupsAppViewModel::class.java]
        } }
    }
    private fun enter() { compose.onNodeWithTag("app-bill-split-entry").performClick(); ready() }
    private fun ready() { compose.waitUntil(15000) {
        (model.state.value as? PeopleGroupsAppState.Ready)?.coordinator?.state?.value?.let { !it.isLoading && it.snapshot != null && !it.loadFailed } == true
    }; compose.waitForIdle() }
    private fun productTab() { compose.onNodeWithTag("app-split-mode-items").performClick() }
    private fun createAssignedProduct() {
        item("item-people").performClick()
        compose.onNodeWithTag("item-mode-group").performScrollTo().performClick()
        compose.onNodeWithTag("split-group-g").performScrollTo().performClick()
        compose.onNodeWithTag("item-selection-save").performClick()
        item("item-add").performClick()
        compose.onNodeWithTag("item-name").performScrollTo().performClick().performTextInput("Ortak yemek")
        compose.onNodeWithTag("item-price").performScrollTo().performTextInput("100")
        compose.hideVisibleDialogIme()
        compose.onNodeWithTag("item-save").performClick()
        compose.onNodeWithTag("item-list").performScrollToNode(hasText("Atamayı düzenle"))
        compose.onNodeWithText("Atamayı düzenle").performClick()
        compose.onNodeWithTag("item-allocation-SHARED").performScrollTo().performClick()
        for (id in listOf("a", "b")) compose.onNodeWithTag("split-choice-$id").performScrollTo().performClick()
        compose.onNodeWithTag("item-allocation-save").performClick()
    }
    private fun calculateItems() { compose.onNodeWithTag("item-calculate").assertIsEnabled().performClick() }
    private fun item(tag: String) = inList("item-list", tag)
    private fun inList(list: String, tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag(list).performScrollToNode(hasTestTag(tag)); return compose.onNodeWithTag(tag)
    }
    private fun input(list: String, tag: String, value: String) {
        inList(list, tag).performClick()
        compose.onNodeWithTag(tag).performTextReplacement(value)
        compose.waitUntil(10000) { imeVisible() }
        compose.onNodeWithTag(tag).performImeAction()
        compose.waitUntil(10000) { !imeVisible() }
        compose.waitForIdle()
    }
    private fun imeVisible() = compose.runOnUiThread { ViewCompat.getRootWindowInsets(host)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
    private fun fingerprint(): Map<String, String> = listOf("", "-wal", "-shm").mapNotNull { suffix ->
        val file = context.getDatabasePath(PeopleGroupsAppViewModel.DATABASE_NAME + suffix)
        if (!file.exists()) null else suffix to MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
    }.toMap()
    private fun capture(label: String) {
        val folder = File(context.getExternalFilesDir(null), "adjustments-7.4").apply { mkdirs() }
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        File(folder, "$label.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        File(folder, "$label-configuration.txt").writeText("widthDp=${host.resources.configuration.screenWidthDp}; fontScale=${host.resources.configuration.fontScale}")
    }
}
