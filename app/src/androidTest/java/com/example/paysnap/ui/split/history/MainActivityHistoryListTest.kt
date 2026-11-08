package com.example.paysnap.ui.split.history

import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.view.View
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

/** Real MainActivity and disposable FILE fixtures, including actual SQL read failures and keyset pagination. */
class MainActivityHistoryListTest {
    val compose = createEmptyComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(CompactEmulatorRule(setOf(
        "compactHistorySupportsLongTitleLargeFontAndAccessibleBack",
        "compactDetailSearchAndDeleteConfirmationRemainAccessible"
    ))).around(compose)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext.applicationContext
    private val name = "paysnap-history-list-test-${UUID.randomUUID()}.db"
    private val connections = CopyOnWriteArrayList<PaySnapDatabase>()
    private val opens = AtomicInteger()
    private var scenario: ActivityScenario<MainActivity>? = null
    private lateinit var model: PeopleGroupsAppViewModel
    private lateinit var host: View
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

    /** The outer emulator rule supplies and restores the compact profile for this case alone. */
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

    @Test fun itemDetailShowsHistoricalPeopleActualSharesQuantitiesAndPolicies() {
        val saved = detailedItem("detail")
        launch(listOf(saved), removeLivePeople = true); openHistory(); openDetail("detail")
        detail("history-detail-type").assertTextEquals("Ürün Bazlı")
        detail("history-detail-currency").assertTextEquals("Para birimi: TRY")
        detail("history-detail-gross").assertTextEquals("101,52 TL")
        detail("history-detail-discount").assertTextEquals("10,00 TL")
        detail("history-detail-tip").assertTextEquals("5,00 TL")
        detail("history-detail-net").assertTextEquals("96,52 TL")
        detail("history-detail-discount-policy").assertTextEquals("Sabit: 10,00 TL · Orantılı dağıtım · Tüm ürünler")
        saved.participants.forEach {
            detail("history-detail-person-name-${it.person.id}").assertTextEquals(it.person.displayName)
            detail("history-detail-person-net-${it.person.id}").assertTextEquals(com.example.paysnap.ui.split.TurkishMoney.format(it.amounts.netKurus))
        }
        detail("history-detail-item-quantity-pizza").assertTextEquals("3 adet")
        detail("history-detail-item-total-pizza").assertTextEquals("100,01 TL")
        detail("history-detail-item-share-pizza-a").assertTextEquals("50,01 TL")
        detail("history-detail-item-share-pizza-b").assertTextEquals("50,00 TL")
        detail("history-detail-share-quantity-tea-a").assertTextEquals("1 adet")
        detail("history-detail-share-quantity-tea-b").assertTextEquals("2 adet")
        detail("history-detail-item-share-tea-a").assertTextEquals("0,34 TL")
        detail("history-detail-item-share-tea-b").assertTextEquals("0,67 TL")
        compose.onNodeWithTag("history-detail-back").performClick()
        assertEquals(1, opens.get())
    }

    @Test fun searchCoversUnloadedRowsAndKeepsKeysetPagesAndBackState() {
        val newer = (0..24).map { equal("new-$it", time + 10000, title = "Diğer hesap $it") }
        val matching = (0..30).map { equal("hit-${it.toString().padStart(2, '0')}", title = "Aranan yemek $it") }
        launch(newer + matching); openHistory()
        assertTrue(reader().state.value.rows.none { it.id.startsWith("hit") })
        search("ARANAN")
        assertEquals((30 downTo 11).map { "hit-${it.toString().padStart(2, '0')}" }, reader().state.value.rows.map { it.id })
        inHistory("history-more").performClick(); loaded()
        assertEquals(31, reader().state.value.rows.size)
        inHistory("history-card-hit-00").performClick(); detailLoaded()
        detail("history-detail-net").assertTextEquals("100,00 TL")
        onView(isRoot()).perform(pressBack())
        compose.onNodeWithTag("history-search").assertTextContains("ARANAN")
        assertEquals(31, reader().state.value.rows.size)
        compose.onNodeWithTag("history-card-hit-00").assertIsDisplayed()
        search("bulunmayacak-sorgu")
        compose.onNodeWithTag("history-empty").assertTextEquals("Aramana uygun hesap bulunamadı.")
        compose.onNodeWithTag("history-search-clear").performClick(); loaded()
        assertEquals("", reader().state.value.query)
        assertEquals(20, reader().state.value.rows.size)
        assertTrue(reader().state.value.rows.all { it.id.startsWith("new-") })
    }

    @Test fun literalCharactersAndTurkishCasePairsAreVerifiedByRealSQLite() {
        val titles = linkedMapOf("percent" to "Yüzde % 100", "underscore" to "alt_çizgi", "slash" to "C:\\fiş\\arşiv",
            "quote" to "O'Brien hesabı", "sql" to "' OR 1=1 --", "dotted" to "İSTANBUL", "dotless" to "IŞIK", "turkish" to "ÇĞÖŞÜ", "ascii" to "ABCdef")
        val personHit = BillHistoryFactory.equal("person", time, "Başka hesap", 100, listOf(BillHistoryPerson("p", "İPEK"), BillHistoryPerson("q", "IŞIL")))
        launch(titles.map { equal(it.key, title = it.value) } + personHit, removeLivePeople = true)
        val cases = mapOf("%" to "percent", "_" to "underscore", "\\" to "slash", "O'Brien" to "quote", "' OR 1=1 --" to "sql",
            "istanbul" to "dotted", "İSTANBUL" to "dotted", "ışık" to "dotless", "IŞIK" to "dotless", "çğöşü" to "turkish", "ABCDEF" to "ascii", "ipek" to "person", "ışıl" to "person")
        cases.forEach { (query, id) -> assertEquals(query, listOf(id), io { BillHistoryStore(db()).searchRecent(query).map { it.id } }) }
        assertTrue(io { BillHistoryStore(db()).searchRecent("isik").isEmpty() })
        assertTrue(io { BillHistoryStore(db()).searchRecent("ıstanbul").isEmpty() })
        assertEquals(10, io { BillHistoryStore(db()).listRecent().size })
    }

    @Test fun cancelSqlErrorRetryAndConfirmedDeletionOnlyRemoveTargetSnapshot() {
        launch(listOf(detailedItem("target"), equal("keep")))
        assertTrue(io { ready().coordinator.createGroup("Korunan grup", listOf("b", "a")).await().succeeded })
        val groups = io { PeopleRoomStore(db()).load().groups }
        compose.onNodeWithTag("split-list").performScrollToNode(hasTestTag("split-choice-a"))
        compose.onNodeWithTag("split-choice-a").performClick()
        compose.onNodeWithTag("split-list").performScrollToNode(hasTestTag("split-amount"))
        compose.onNodeWithTag("split-amount").performClick().performTextReplacement("2")
        compose.waitUntil(10000) { imeVisible() }; compose.onNodeWithTag("split-amount").performImeAction()
        compose.waitUntil(10000) { !imeVisible() }; compose.onNodeWithTag("split-calculate").performClick()
        openHistory(); search("Ürün hesabı"); openDetail("target")
        val directory = io { PeopleRoomStore(db()).load().people }
        detail("history-delete").performClick()
        compose.onNodeWithTag("history-delete-explanation").assertTextEquals("“Ürün hesabı” kalıcı olarak silinecek. Bu işlem geri alınamaz.")
        compose.onNodeWithTag("history-delete-cancel").performClick()
        assertNotNull(io { BillHistoryStore(db()).getById("target") })
        io { db().openHelper.writableDatabase.execSQL("CREATE TRIGGER history_delete_fault BEFORE DELETE ON bill_records WHEN OLD.id='target' BEGIN SELECT RAISE(ABORT, 'fixture private SQL'); END") }
        detail("history-delete").performClick()
        compose.onNodeWithTag("history-delete-confirm").performSemanticsAction(SemanticsActions.OnClick) { click -> click(); click() }
        compose.waitUntil(10000) { ready().historyDetails.state.value.deleteFailed }
        compose.onNodeWithTag("history-delete-dialog-error").assertTextEquals("Hesap silinemedi. Yeniden deneyebilirsin.")
        assertNotNull(io { BillHistoryStore(db()).getById("target") })
        io { db().openHelper.writableDatabase.execSQL("DROP TRIGGER history_delete_fault") }
        compose.onNodeWithTag("history-delete-confirm").performClick()
        compose.waitUntil(10000) { compose.onAllNodesWithTag("history-screen").fetchSemanticsNodes().isNotEmpty() }
        loaded()
        inHistory("history-notice").assertTextEquals("Hesap silindi.")
        assertEquals("Ürün hesabı", reader().state.value.query)
        assertNull(io { BillHistoryStore(db()).getById("target") })
        assertNotNull(io { BillHistoryStore(db()).getById("keep") })
        assertEquals(directory, io { PeopleRoomStore(db()).load().people })
        assertEquals(groups.map { Triple(it.id, it.name, it.memberIds) },
            io { PeopleRoomStore(db()).load().groups.map { Triple(it.id, it.name, it.memberIds) } })
        for (table in listOf("bill_participants", "bill_items", "bill_item_shares")) {
            assertEquals(0, io { db().openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table WHERE billId=?", arrayOf("target")).use { it.moveToFirst(); it.getInt(0) } })
        }
        compose.onNodeWithTag("history-search-clear").performClick(); loaded()
        assertEquals(listOf("keep"), reader().state.value.rows.map { it.id }); assertEquals(1, opens.get())
        compose.onNodeWithTag("history-back").performClick()
        compose.onNodeWithTag("split-list").performScrollToNode(hasTestTag("split-share-a"))
        compose.onNodeWithTag("split-share-a").assertTextEquals("2,00 TL")
    }

    @Test fun detailLoadingReadFailureRetryAndConcurrentMissingRecordAreExplicit() {
        launch(listOf(equal("detail"))); openHistory()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val entered = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        try {
            scope.launch { db().withTransaction { entered.complete(Unit); release.await() } }
            io { entered.await() }; inHistory("history-card-detail").performClick()
            compose.onNodeWithTag("history-detail-loading").assertIsDisplayed()
            release.complete(Unit); detailLoaded()
        } finally { release.complete(Unit); scope.cancel(); io { scope.coroutineContext[Job]!!.join() } }
        compose.onNodeWithTag("history-detail-products").assertDoesNotExist()
        compose.onNodeWithTag("history-detail-back").performClick()
        io { db().openHelper.writableDatabase.execSQL("UPDATE bill_records SET netKurus=10001 WHERE id='detail'") }
        inHistory("history-card-detail").performClick(); detailLoaded()
        compose.onNodeWithTag("history-detail-error").assertExists()
        compose.onNodeWithTag("history-detail-missing").assertDoesNotExist()
        io { db().openHelper.writableDatabase.execSQL("UPDATE bill_records SET netKurus=10000 WHERE id='detail'") }
        compose.onNodeWithTag("history-detail-retry").performClick(); detailLoaded()
        detail("history-detail-person-name-a").assertTextEquals("Eski Ahmet")
        compose.onNodeWithTag("history-detail-back").performClick()
        io { BillHistoryStore(db()).deleteById("detail") }
        inHistory("history-card-detail").performClick(); detailLoaded()
        compose.onNodeWithTag("history-detail-missing").assertTextEquals("Kayıt bulunamadı.")
        compose.onNodeWithTag("history-detail-back").performClick(); loaded()
        compose.onNodeWithTag("history-empty").assertExists()
    }

    @Test fun compactDetailSearchAndDeleteConfirmationRemainAccessible() {
        val title = "Uzun başlıklı ortak akşam yemeği hesabı ".repeat(5).take(160).trimEnd()
        launch(listOf(detailedItem("long-detail", title)))
        scenario!!.onActivity { assertEquals(320, it.resources.configuration.screenWidthDp); assertTrue(it.resources.configuration.fontScale >= 1.59f) }
        openHistory(); search("Uzun"); openDetail("long-detail")
        compose.onNodeWithTag("history-detail-back").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        detail("history-detail-net").assertTextEquals("96,52 TL")
        detail("history-detail-item-total-tea").assertTextEquals("1,01 TL")
        detail("history-delete").performClick()
        compose.onNodeWithTag("history-delete-confirm").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag("history-delete-cancel").assertIsDisplayed().performClick()
        assertNotNull(io { BillHistoryStore(db()).getById("long-detail") })
        onView(isRoot()).perform(pressBack())
        compose.onNodeWithTag("history-search").assertTextContains("Uzun")
    }

    private fun equal(id: String, at: Long = time, total: Long = 10000, title: String = "Hesap $id") =
        BillHistoryFactory.equal(id, at, title, total, people)
    private fun item(id: String): BillHistoryRecord {
        val engine = ItemAssignmentState(people.map { SplitParticipant(it.id) }, listOf(SplitLineItem("food", "Yemek", 10000, 3)),
            allocations = mapOf("food" to ItemAllocation.Shared(listOf("a", "b"))))
        return BillHistoryFactory.itemBased(id, time, "Ürün hesabı", engine, people,
            DiscountPolicy(BillAdjustment.Fixed("d", 1000)), TipPolicy(BillAdjustment.Fixed("t", 500)))
    }
    private fun detailedItem(id: String, title: String = "Ürün hesabı"): BillHistoryRecord {
        val engine = ItemAssignmentState(people.map { SplitParticipant(it.id) }, listOf(
            SplitLineItem("pizza", "Ortak yemek", 10001, 3), SplitLineItem("tea", "Çaylar", 101, 3), SplitLineItem("whole", "Su", 50)),
            allocations = mapOf("pizza" to ItemAllocation.Shared(listOf("a", "b")), "tea" to ItemAllocation.Quantities(mapOf("a" to 1, "b" to 2)), "whole" to ItemAllocation.Whole("a")))
        return BillHistoryFactory.itemBased(id, time, title, engine, people, DiscountPolicy(BillAdjustment.Fixed("d", 1000)), TipPolicy(BillAdjustment.Fixed("t", 500)))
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
            host = it.window.decorView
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
        // Clickable cards merge their text for accessibility; inspect individual fields in the unmerged tree.
        compose.onNodeWithTag("history-list", useUnmergedTree = true).performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag, useUnmergedTree = true)
    }
    private fun reader() = (model.state.value as PeopleGroupsAppState.Ready).historyList
    private fun ready() = model.state.value as PeopleGroupsAppState.Ready
    private fun search(query: String) {
        compose.onNodeWithTag("history-search").performClick().performTextReplacement(query)
        compose.waitUntil(10000) { imeVisible() }
        compose.onNodeWithTag("history-search").performImeAction()
        compose.waitUntil(10000) { !imeVisible() }
        compose.waitUntil(10000) { reader().state.value.query == query && !reader().state.value.isLoading }; compose.waitForIdle()
    }
    private fun imeVisible() = compose.runOnUiThread { ViewCompat.getRootWindowInsets(host)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
    private fun openDetail(id: String) { inHistory("history-card-$id").performClick(); detailLoaded() }
    private fun detailLoaded() { compose.waitUntil(10000) { !ready().historyDetails.state.value.isLoading }; compose.waitForIdle() }
    private fun detail(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("history-detail-list").performScrollToNode(hasTestTag(tag)); return compose.onNodeWithTag(tag)
    }
    private fun db() = connections.single()
    private fun <T> io(action: suspend () -> T): T = runBlocking(Dispatchers.IO) { action() }
    private fun fingerprint(): Map<String, String> = listOf("", "-wal", "-shm").mapNotNull { suffix ->
        val file = context.getDatabasePath(PeopleGroupsAppViewModel.DATABASE_NAME + suffix)
        if (file.exists()) suffix to MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) } else null
    }.toMap()
}
