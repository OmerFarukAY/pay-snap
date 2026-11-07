package com.example.paysnap.ui.split.history

import com.example.paysnap.data.local.room.persistence.historySearchPattern
import com.example.paysnap.domain.calculator.*
import com.example.paysnap.domain.history.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BillHistoryManagementTest {
    private fun record(id: String = "a") = BillHistoryFactory.equal(id, 1, "Hesap $id", 10001,
        listOf(BillHistoryPerson("p", "Eski isim"), BillHistoryPerson("q", "Ayşe")))

    @Test fun detailReadsStoredSnapshotThenDistinguishesMissingFromFailureAndRetries() = runTest {
        var fail = true
        val controller = BillHistoryDetailController(backgroundScope, { id -> if (fail) error("private SQL") else if (id == "none") null else record(id) }, { false })
        controller.open("a"); assertTrue(controller.state.value.isLoading); runCurrent()
        assertTrue(controller.state.value.loadFailed); assertFalse(controller.state.value.missing)
        fail = false; controller.retryRead(); runCurrent()
        assertEquals("Eski isim", controller.state.value.record!!.participants.first().person.displayName)
        controller.open("none"); runCurrent()
        assertTrue(controller.state.value.missing); assertFalse(controller.state.value.loadFailed)
    }

    @Test fun onlyExplicitConfirmationDeletesAndDoubleConfirmationStartsOneWrite() = runTest {
        val gate = CompletableDeferred<Unit>(); var writes = 0
        val controller = BillHistoryDetailController(backgroundScope, { record(it) }, { writes++; gate.await(); true })
        controller.open("a"); runCurrent(); assertEquals(0, writes)
        controller.deleteConfirmed("different"); runCurrent(); assertEquals(0, writes)
        controller.deleteConfirmed("a"); controller.deleteConfirmed("a"); runCurrent()
        assertEquals(1, writes); assertTrue(controller.state.value.isDeleting); assertFalse(controller.state.value.deleted)
        controller.open("b"); assertEquals("a", controller.state.value.id)
        gate.complete(Unit); runCurrent(); assertTrue(controller.state.value.deleted)
        controller.deleteConfirmed("a"); runCurrent(); assertEquals(1, writes)
    }

    @Test fun deleteFailureRetainsSnapshotAndRetryCannotSwitchTheTarget() = runTest {
        var fail = true; val ids = mutableListOf<String>()
        val controller = BillHistoryDetailController(backgroundScope, { record(it) }, { ids.add(it); if (fail) error("SQL") else true })
        controller.open("a"); runCurrent(); val original = controller.state.value.record
        controller.deleteConfirmed("a"); runCurrent()
        assertSame(original, controller.state.value.record); assertTrue(controller.state.value.deleteFailed)
        assertFalse(controller.state.value.deleted || controller.state.value.isDeleting)
        fail = false; controller.deleteConfirmed("a"); runCurrent()
        assertEquals(listOf("a", "a"), ids); assertTrue(controller.state.value.deleted)
    }

    @Test fun absentDeleteDoesNotInventSuccessAndReopeningDeletedIdIsMissing() = runTest {
        var exists = true
        val controller = BillHistoryDetailController(backgroundScope, { if (exists) record(it) else null }, { exists = false; false })
        controller.open("a"); runCurrent(); controller.deleteConfirmed("a"); runCurrent()
        assertFalse(controller.state.value.deleted); assertTrue(controller.state.value.missing)
        controller.open("a"); runCurrent(); assertTrue(controller.state.value.missing)
    }

    @Test fun staleDetailReadCannotOverwriteANewerSelection() = runTest {
        val gate = CompletableDeferred<Unit>()
        val controller = BillHistoryDetailController(backgroundScope, {
            if (it == "a") withContext(NonCancellable) { gate.await(); record(it) } else record(it)
        }, { true })
        try {
            controller.open("a"); runCurrent(); controller.open("b"); runCurrent()
            gate.complete(Unit); runCurrent()
            assertEquals("b", controller.state.value.record!!.id)
        } finally { gate.complete(Unit) }
    }

    @Test fun confirmationWhileLoadingCannotDeleteAnything() = runTest {
        val gate = CompletableDeferred<Unit>(); var writes = 0
        val controller = BillHistoryDetailController(backgroundScope, { gate.await(); record(it) }, { writes++; true })
        controller.open("a"); controller.deleteConfirmed("a"); runCurrent(); assertEquals(0, writes)
        gate.complete(Unit); runCurrent(); assertNotNull(controller.state.value.record)
    }

    @Test fun searchEscapesLiteralWildcardsBackslashAndFoldsTurkishCharacters() {
        assertEquals("%\\%\\_\\\\' or 1=1 --%", historySearchPattern(" %_\\' OR 1=1 -- "))
        assertEquals("%istanbul ışık çğöşü%", historySearchPattern("İSTANBUL IŞIK ÇĞÖŞÜ"))
        try { historySearchPattern("\u0000"); fail("NUL accepted") } catch (_: IllegalArgumentException) { }
    }

    @Test fun fastSearchChangesAreDebouncedAndOldCancelledResultsCannotWin() = runTest {
        val gate = CompletableDeferred<Unit>(); val queries = mutableListOf<String>()
        val loader = BillHistoryListLoader(backgroundScope, { _, _ -> listOf(record("all")) }, { query, limit, _ ->
            assertEquals(21, limit); queries.add(query)
            if (query == "first") withContext(NonCancellable) { gate.await(); listOf(record("old")) } else listOf(record("new"))
        })
        try {
            loader.setQuery("f"); loader.setQuery("first"); advanceTimeBy(250); runCurrent()
            loader.setQuery("second"); advanceTimeBy(250); runCurrent()
            gate.complete(Unit); runCurrent()
            assertEquals(listOf("first", "second"), queries)
            assertEquals("second", loader.state.value.query); assertEquals("new", loader.state.value.rows.single().id)
            loader.setQuery(""); runCurrent()
            assertEquals("", loader.state.value.query); assertEquals("all", loader.state.value.rows.single().id)
        } finally { gate.complete(Unit) }
    }

    @Test fun searchPagesAndRetryKeepTheQueryAndLastSeenCursor() = runTest {
        var fail = true; val seen = mutableListOf<String>()
        val loader = BillHistoryListLoader(backgroundScope, { _, _ -> emptyList() }, { query, _, cursor ->
            seen.add(query)
            if (cursor == null) (30 downTo 10).map { record(it.toString()) }
            else if (fail) error("read failed") else listOf(record("9"))
        })
        loader.setQuery("search"); advanceTimeBy(250); runCurrent()
        assertEquals(20, loader.state.value.rows.size); loader.loadMore(); runCurrent()
        assertTrue(loader.state.value.failed); fail = false; loader.retry(); runCurrent()
        assertEquals(listOf("search", "search", "search"), seen)
        assertEquals(21, loader.state.value.rows.size); assertEquals("search", loader.state.value.query)
        loader.refresh(); runCurrent(); assertEquals("search", loader.state.value.query)
    }

    @Test fun policyPresentationUsesStoredMetadataAndIntegerPercentageFormatting() {
        assertEquals("Uygulanmadı", historyPolicyDescription(null, AdjustmentDistribution.EQUAL, AdjustmentBase.ALL_PRODUCT_LINES))
        val percent = historyPolicyDescription(BillAdjustment.Percentage("d", 125), AdjustmentDistribution.PROPORTIONAL, AdjustmentBase.ASSIGNED_PRODUCT_LINES)
        assertEquals("%1,25 · Orantılı dağıtım · Atanan ürünler", percent)
        assertTrue(historyPolicyDescription(BillAdjustment.Fixed("t", 100), AdjustmentDistribution.EQUAL, AdjustmentBase.ALL_PRODUCT_LINES).startsWith("Sabit: 1,00 TL"))
    }
}
