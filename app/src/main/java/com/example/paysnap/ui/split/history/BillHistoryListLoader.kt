package com.example.paysnap.ui.split.history

import com.example.paysnap.data.local.room.persistence.BillHistoryCursor
import com.example.paysnap.domain.history.BillHistoryRecord
import com.example.paysnap.domain.history.BillHistoryType
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Collections
import java.util.Locale

/** Lightweight projection of stored snapshots; no live directory or financial recalculation. */
data class BillHistoryListItem(
    val id: String, val title: String, val type: BillHistoryType,
    val createdAtEpochMillis: Long, val netKurus: Long, val participantCount: Int
)

data class BillHistoryListState(
    val rows: List<BillHistoryListItem> = emptyList(),
    val isLoading: Boolean = true,
    val hasMore: Boolean = false,
    val failed: Boolean = false,
    val query: String = ""
)

internal fun formatHistoryDate(time: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    DateTimeFormatter.ofPattern("d MMMM yyyy • HH:mm", Locale.forLanguageTag("tr-TR"))
        .withZone(zone).format(Instant.ofEpochMilli(time))

/** Borrows the existing owner's IO scope. Each visit refreshes; overlapping requests cannot publish stale pages. */
class BillHistoryListLoader internal constructor(
    private val scope: CoroutineScope,
    private val readPage: suspend (Int, BillHistoryCursor?) -> List<BillHistoryRecord>,
    private val searchPage: suspend (String, Int, BillHistoryCursor?) -> List<BillHistoryRecord>
) {
    internal constructor(scope: CoroutineScope, readPage: suspend (Int, BillHistoryCursor?) -> List<BillHistoryRecord>) :
        this(scope, readPage, { _, _, _ -> error("No search reader configured") })
    private val lock = Any()
    private var generation = 0L
    private var job: Job? = null
    private var cursor: BillHistoryCursor? = null
    private val mutableState = MutableStateFlow(BillHistoryListState())
    val state = mutableState.asStateFlow()

    fun refresh() = synchronized(lock) {
        restart(state.value.query, false)
    }

    fun setQuery(query: String) = synchronized(lock) {
        if (query != state.value.query) restart(query, query.isNotEmpty())
    }

    private fun restart(query: String, debounce: Boolean) {
        generation++
        job?.cancel()
        cursor = null
        mutableState.value = BillHistoryListState(query = query)
        load(generation, debounce)
    }

    fun loadMore() = synchronized(lock) {
        val current = state.value
        if (!current.isLoading && !current.failed && current.hasMore) load(generation)
    }

    fun retry() = synchronized(lock) {
        if (state.value.failed && !state.value.isLoading) load(generation)
    }

    private fun load(requestGeneration: Long, debounce: Boolean = false) {
        val before = cursor
        val previous = state.value.rows
        val query = state.value.query
        mutableState.value = state.value.copy(isLoading = true, failed = false)
        job = scope.launch {
            try {
                // One look-ahead row tells the UI whether another page really exists.
                if (debounce) delay(250)
                val page = if (query.isBlank()) readPage(PAGE_SIZE + 1, before) else searchPage(query, PAGE_SIZE + 1, before)
                currentCoroutineContext().ensureActive()
                val visible = page.take(PAGE_SIZE)
                val rows = visible.map { BillHistoryListItem(it.id, it.title, it.type,
                    it.createdAtEpochMillis, it.totals.netKurus, it.participants.size) }
                synchronized(lock) {
                    if (generation == requestGeneration) {
                        cursor = visible.lastOrNull()?.let { BillHistoryCursor(it.createdAtEpochMillis, it.id) } ?: before
                        mutableState.value = BillHistoryListState(Collections.unmodifiableList(ArrayList(previous + rows)),
                            isLoading = false, hasMore = page.size > PAGE_SIZE, query = query)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                synchronized(lock) {
                    if (generation == requestGeneration) mutableState.value = state.value.copy(isLoading = false, failed = true)
                }
            }
        }
    }

    companion object { internal const val PAGE_SIZE = 20 }
}
