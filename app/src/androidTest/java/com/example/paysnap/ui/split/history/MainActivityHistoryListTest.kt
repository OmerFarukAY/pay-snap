package com.example.paysnap.ui.split.history

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.room.withTransaction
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
import com.example.paysnap.domain.calculator.*
import com.example.paysnap.domain.history.*
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.people.app.PeopleGroupsAppState
import com.example.paysnap.ui.people.app.PeopleGroupsAppViewModel
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Real MainActivity and disposable FILE fixtures, including actual SQL read failures and keyset pagination. */
class MainActivityHistoryListTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext.applicationContext
    private val name = "paysnap-history-list-test-${UUID.randomUUID()}.db"
    private val connections = CopyOnWriteArrayList<PaySnapDatabase>()
    private val opens = AtomicInteger()
    private var scenario: ActivityScenario<MainActivity>? = null
    private lateinit var model: PeopleGroupsAppViewModel
    private val productionBefore = fingerprint()
    private val people = listOf(BillHistoryPerson("a", "Eski Ahmet"), BillHistoryPerson("b", "Ayşe"))
    private val time = 1704067200000L

    @After fun cleanup() {
        try {
            scenario?.close()
            if (::model.isInitialized) io { withTimeout(15000) { model.awaitClosed() } }
        } finally {
            connections.forEach { it.close() }
            check(name.startsWith("paysnap-history-list-test-")); context.deleteDatabase(name)
            assertEquals("Production paysnap.db/WAL/SHM must stay unchanged", productionBefore, fingerprint())
        }
    }

    @Test fun loadingEmptyReadFailureAndRetryUseRealRoomWithoutFakeSuccess() {
        launch(emptyList())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val entered = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        try {
            scope.launch { db().withTransaction { entered.complete(Unit); release.await() } }
            io { withTimeout(10000) { entered.await() } }
            compose.onNodeWithTag("app-bill-history-entry").performClick()
            compose.onNodeWithTag("history-loading").assertIsDisplayed()
            release.complete(Unit); loaded()
            compose.onNodeWithTag("history-empty").assertTextEquals("Henüz kaydedilmiş hesap yok.")
            compose.onNodeWithTag("history-error").assertDoesNotExist()
        } finally { release.complete(Unit); scope.cancel(); io { scope.coroutineContext[Job]!!.join() } }
        compose.onNodeWithTag("history-back").performClick()
        io {
            BillHistoryStore(db()).save(equal("fault"))
            db().openHelper.writableDatabase.execSQL("UPDATE bill_records SET netKurus=10001 WHERE id='fault'")
        }
        openHistory()
        compose.onNodeWithTag("history-error").assertTextEquals("Hesap geçmişi okunamadı. Yeniden deneyebilirsin.")
        compose.onNodeWithTag("history-empty").assertDoesNotExist()
        io { db().openHelper.writableDatabase.execSQL("UPDATE bill_records SET netKurus=10000 WHERE id='fault'") }
        compose.onNodeWithTag("history-retry").performClick(); loaded()
        inHistory("history-total-fault").assertTextEquals("100,00 TL")
        compose.onNodeWithTag("history-error").assertDoesNotExist()
        assertEquals(1, opens.get())
    }

    @Test fun historicalMetadataOrderingAndPagesSurviveNewInsertRenameAndPhysicalDeletion() {
        val records = (0..24).map { index ->
            val id = "i${index.toString().padStart(2, '0')}"
            if (index == 23) item(id) else equal(id, if (index < 5) time + 60000 else time,
                if (index == 24) 123456L else 10000L)
        }
        launch(records, removeLivePeople = true); openHistory()
        val initial = listOf("i04", "i03", "i02", "i01", "i00") + (24 downTo 10).map { "i$it" }
        assertEquals(initial, reader().state.value.rows.map { it.id })
        assertEquals(20, reader().state.value.rows.size)
        inHistory("history-title-i24").assertTextEquals("Hesap i24")
        inHistory("history-type-i24").assertTextEquals("Eşit")
        inHistory("history-total-i24").assertTextEquals("1.234,56 TL")
        inHistory("history-count-i24").assertTextEquals("2 katılımcı")
        inHistory("history-date-i24").assertTextEquals("1 Ocak 2024 • 00:00")
        inHistory("history-type-i23").assertTextEquals("Ürün Bazlı")
        inHistory("history-total-i23").assertTextEquals("95,00 TL")
        val before = io { BillHistoryStore(db()).getById("i24")!! }
        assertEquals(listOf("Eski Ahmet", "Ayşe"), before.participants.map { it.person.displayName })
        assertNull(io { PeopleRoomStore(db()).load().findPerson("a") })
        // Insert above the cursor while reading: the next page must neither skip nor repeat an old record.
        io { BillHistoryStore(db()).save(equal("fresh", time + 120000)) }
        inHistory("history-more").performClick(); loaded()
        assertEquals(initial + (9 downTo 5).map { "i0$it" }, reader().state.value.rows.map { it.id })
        assertEquals(25, reader().state.value.rows.map { it.id }.distinct().size)
        inHistory("history-end").assertTextEquals("Tüm hesaplar gösterildi.")
        compose.onNodeWithTag("history-more").assertDoesNotExist()
        onView(isRoot()).perform(pressBack())
        compose.onNodeWithTag("split-screen").assertExists()
        openHistory()
        assertEquals("fresh", reader().state.value.rows.first().id)
        inHistory("history-title-fresh").assertTextEquals("Hesap fresh")
        compose.onNodeWithTag("history-back").performClick()
        onView(isRoot()).perform(pressBack())
        compose.onNodeWithTag("app-bill-split-entry").assertIsDisplayed()
        compose.onNodeWithText("Kamera ile Adisyon Tara").assertHasClickAction()
        assertEquals(1, opens.get())
    }

    /** Invoked once under an externally bounded/restored 320 dp, 1.6 font-scale configuration. */
    @Test fun compactHistorySupportsLongTitleLargeFontAndAccessibleBack() {
        val title = "Uzun başlıklı ortak akşam yemeği hesabı ".repeat(5).take(160).trimEnd()
        launch(listOf(equal("long", title = title)))
        scenario!!.onActivity {
            assertEquals(320, it.resources.configuration.screenWidthDp)
            assertTrue(it.resources.configuration.fontScale >= 1.59f)
        }
        compose.onNodeWithTag("app-bill-history-entry").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        openHistory()
        compose.onNodeWithTag("history-back").assertIsDisplayed().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        inHistory("history-title-long").assertTextEquals(title).assertIsDisplayed()
        inHistory("history-total-long").assertTextEquals("100,00 TL").assertIsDisplayed()
        inHistory("history-count-long").assertTextEquals("2 katılımcı").assertIsDisplayed()
        inHistory("history-end").assertIsDisplayed()
        compose.onNodeWithTag("history-back").performClick()
        compose.onNodeWithTag("app-split-mode-equal").assertIsSelected()
    }

    private fun equal(id: String, at: Long = time, total: Long = 10000, title: String = "Hesap $id") =
        BillHistoryFactory.equal(id, at, title, total, people)
    private fun item(id: String): BillHistoryRecord {
        val engine = ItemAssignmentState(people.map { SplitParticipant(it.id) }, listOf(SplitLineItem("food", "Yemek", 10000, 3)),
            allocations = mapOf("food" to ItemAllocation.Shared(listOf("a", "b"))))
        return BillHistoryFactory.itemBased(id, time, "Ürün hesabı", engine, people,
            DiscountPolicy(BillAdjustment.Fixed("d", 1000)), TipPolicy(BillAdjustment.Fixed("t", 500)))
    }
    private fun launch(records: List<BillHistoryRecord>, removeLivePeople: Boolean = false) {
        val seed = PaySnapDatabaseFactory.create(context, name)
        try {
            io {
                seed.withTransaction {
                    PeopleRoomStore(seed).saveTransition(PeopleManagementState(), PeopleManagementState(people.map { ManagedPerson(Person(it.id, it.displayName)) }))
                    records.forEach { BillHistoryStore(seed).save(it) }
                    if (removeLivePeople) {
                        seed.openHelper.writableDatabase.execSQL("UPDATE people SET displayName='Yeni isim' WHERE id='b'")
                        seed.openHelper.writableDatabase.execSQL("DELETE FROM people WHERE id='a'")
                    }
                }
            }
        } finally { seed.close() }
        scenario = ActivityScenario.launch(MainActivity::class.java).also { launched -> launched.onActivity {
            model = ViewModelProvider(it, PeopleGroupsAppViewModel.factory {
                opens.incrementAndGet(); PaySnapDatabaseFactory.create(context, name).also { connection -> connections.add(connection) }
            })[PeopleGroupsAppViewModel::class.java]
        } }
        compose.onNodeWithTag("app-bill-split-entry").performClick()
        compose.waitUntil(15000) { (model.state.value as? PeopleGroupsAppState.Ready)?.coordinator?.state?.value
            ?.let { !it.isLoading && it.snapshot != null && !it.loadFailed } == true }
        compose.waitForIdle()
    }
    private fun openHistory() { compose.onNodeWithTag("app-bill-history-entry").performClick(); loaded() }
    private fun loaded() {
        compose.waitUntil(10000) { !reader().state.value.isLoading }; compose.waitForIdle()
    }
    private fun inHistory(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("history-list").performScrollToNode(hasTestTag(tag)); return compose.onNodeWithTag(tag)
    }
    private fun reader() = (model.state.value as PeopleGroupsAppState.Ready).historyList
    private fun db() = connections.single()
    private fun <T> io(action: suspend () -> T): T = runBlocking(Dispatchers.IO) { action() }
    private fun fingerprint(): Map<String, String> = listOf("", "-wal", "-shm").mapNotNull { suffix ->
        val file = context.getDatabasePath(PeopleGroupsAppViewModel.DATABASE_NAME + suffix)
        if (file.exists()) suffix to MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) } else null
    }.toMap()
}
