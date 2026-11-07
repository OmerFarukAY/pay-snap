package com.example.paysnap.ui.split.history

import com.example.paysnap.data.local.room.persistence.BillHistoryCursor
import com.example.paysnap.domain.history.BillHistoryFactory
import com.example.paysnap.domain.history.BillHistoryPerson
import com.example.paysnap.domain.history.BillHistoryRecord
import com.example.paysnap.ui.split.TurkishMoney
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BillHistoryListLoaderTest {
    private fun record(index: Int, total: Long = 10000) = BillHistoryFactory.equal(
        "id-$index", index.toLong(), "Hesap $index", total,
        listOf(BillHistoryPerson("a", "Eski isim"), BillHistoryPerson("b", "Ayşe")))

    @Test fun loadingThenEmptyIsDifferentFromFailure() = runTest {
        val gate = CompletableDeferred<Unit>()
        val loader = BillHistoryListLoader(backgroundScope) { limit, cursor ->
            assertEquals(21, limit); assertNull(cursor); gate.await(); emptyList()
        }
        loader.refresh(); runCurrent()
        assertTrue(loader.state.value.isLoading); assertFalse(loader.state.value.failed)
        gate.complete(Unit); runCurrent()
        assertTrue(loader.state.value.rows.isEmpty())
        assertFalse(loader.state.value.isLoading || loader.state.value.failed || loader.state.value.hasMore)
    }

    @Test fun projectionUsesOnlyHistoricalFieldsAndRetainsStoreOrder() = runTest {
        val records = listOf(record(7, Long.MAX_VALUE), record(3))
        val loader = BillHistoryListLoader(backgroundScope) { _, _ -> records }
        loader.refresh(); runCurrent()
        assertEquals(listOf("id-7", "id-3"), loader.state.value.rows.map { it.id })
        val first = loader.state.value.rows.first()
        assertEquals("Hesap 7", first.title); assertEquals(7L, first.createdAtEpochMillis)
        assertEquals(Long.MAX_VALUE, first.netKurus); assertEquals(2, first.participantCount)
        assertEquals("92.233.720.368.547.758,07 TL", TurkishMoney.format(first.netKurus))
    }

    @Test fun paginationUsesLastVisibleCursorAndNeverAddsLookAheadRowTwice() = runTest {
        val calls = mutableListOf<BillHistoryCursor?>(); val gate = CompletableDeferred<Unit>()
        val firstPage = (40 downTo 20).map { record(it) }
        val loader = BillHistoryListLoader(backgroundScope) { _, cursor ->
            calls.add(cursor)
            if (cursor == null) firstPage else { gate.await(); listOf(record(20), record(19)) }
        }
        loader.refresh(); runCurrent()
        assertEquals(20, loader.state.value.rows.size); assertTrue(loader.state.value.hasMore)
        loader.loadMore(); loader.loadMore(); runCurrent()
        assertEquals(listOf(null, BillHistoryCursor(21, "id-21")), calls)
        assertEquals(20, loader.state.value.rows.size)
        gate.complete(Unit); runCurrent()
        assertEquals((40 downTo 19).map { "id-$it" }, loader.state.value.rows.map { it.id })
        assertFalse(loader.state.value.hasMore)
        loader.loadMore(); runCurrent(); assertEquals(2, calls.size)
    }

    @Test fun exactPageWithoutLookAheadIsTheEndWithoutAnExtraQuery() = runTest {
        var reads = 0
        val loader = BillHistoryListLoader(backgroundScope) { _, _ -> reads++; (20 downTo 1).map { record(it) } }
        loader.refresh(); runCurrent(); loader.loadMore(); runCurrent()
        assertEquals(20, loader.state.value.rows.size); assertFalse(loader.state.value.hasMore); assertEquals(1, reads)
    }

    @Test fun initialFailureCanRetryAndDoesNotPublishFakeEmptySuccess() = runTest {
        var fail = true
        val loader = BillHistoryListLoader(backgroundScope) { _, _ -> if (fail) error("private path/SQL") else listOf(record(1)) }
        loader.refresh(); runCurrent()
        assertTrue(loader.state.value.failed); assertFalse(loader.state.value.isLoading)
        fail = false; loader.retry(); runCurrent()
        assertFalse(loader.state.value.failed); assertEquals("id-1", loader.state.value.rows.single().id)
    }

    @Test fun failedNextPageKeepsRowsAndRetriesSameCursor() = runTest {
        var fail = true; val cursors = mutableListOf<BillHistoryCursor?>()
        val loader = BillHistoryListLoader(backgroundScope) { _, cursor ->
            cursors.add(cursor)
            when { cursor == null -> (40 downTo 20).map { record(it) }
                fail -> error("read failed")
                else -> listOf(record(20)) }
        }
        loader.refresh(); runCurrent(); loader.loadMore(); runCurrent()
        assertEquals(20, loader.state.value.rows.size); assertTrue(loader.state.value.failed)
        fail = false; loader.retry(); runCurrent()
        assertEquals(cursors[1], cursors[2]); assertEquals(21, loader.state.value.rows.size)
        assertEquals(21, loader.state.value.rows.map { it.id }.distinct().size)
    }

    @Test fun refreshReplacesPagesAndIncludesNewlySavedRecords() = runTest {
        var records = (25 downTo 1).map { record(it) }
        val loader = BillHistoryListLoader(backgroundScope) { limit, cursor ->
            records.filter { cursor == null || it.createdAtEpochMillis < cursor.createdAtEpochMillis }.take(limit)
        }
        loader.refresh(); runCurrent(); loader.loadMore(); runCurrent()
        assertEquals(25, loader.state.value.rows.size)
        records = listOf(record(26)) + records
        loader.refresh(); assertTrue(loader.state.value.rows.isEmpty()); runCurrent()
        assertEquals(20, loader.state.value.rows.size); assertEquals("id-26", loader.state.value.rows.first().id)
    }

    @Test fun cancelledOldRefreshCannotOverwriteNewerRowsEvenIfReadIgnoresCancellation() = runTest {
        val gate = CompletableDeferred<Unit>(); var reads = 0
        val loader = BillHistoryListLoader(backgroundScope) { _, _ ->
            if (++reads == 1) withContext(NonCancellable) { gate.await(); listOf(record(1)) } else listOf(record(2))
        }
        try {
            loader.refresh(); runCurrent(); loader.refresh(); runCurrent()
            assertEquals("id-2", loader.state.value.rows.single().id)
            gate.complete(Unit); runCurrent()
            assertEquals("id-2", loader.state.value.rows.single().id)
            assertFalse(loader.state.value.failed)
        } finally { gate.complete(Unit) }
    }

    @Test fun turkishDateUsesStoredTimestampAndExplicitDisplayZone() {
        val time = 1704067200000L
        assertEquals("1 Ocak 2024 • 00:00", formatHistoryDate(time, ZoneId.of("UTC")))
        assertEquals("1 Ocak 2024 • 03:00", formatHistoryDate(time, ZoneId.of("Europe/Istanbul")))
    }

    @Test fun cursorRejectsInvalidKeys() {
        for (operation in listOf({ BillHistoryCursor(-1, "id") }, { BillHistoryCursor(0, " ") })) {
            try { operation(); fail("Invalid cursor accepted") } catch (_: IllegalArgumentException) { }
        }
    }
}
