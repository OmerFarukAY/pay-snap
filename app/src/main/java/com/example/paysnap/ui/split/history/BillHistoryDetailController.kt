package com.example.paysnap.ui.split.history

import com.example.paysnap.domain.history.BillHistoryRecord
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BillHistoryDetailState(
    val id: String? = null,
    val record: BillHistoryRecord? = null,
    val isLoading: Boolean = false,
    val loadFailed: Boolean = false,
    val isDeleting: Boolean = false,
    val deleteFailed: Boolean = false,
    val deleted: Boolean = false
) {
    val missing: Boolean get() = id != null && record == null && !isLoading && !loadFailed && !deleted
}

/** Uses only stored snapshots and the owner's existing IO scope. Confirmation stays an explicit UI action. */
class BillHistoryDetailController internal constructor(
    private val scope: CoroutineScope,
    private val read: suspend (String) -> BillHistoryRecord?,
    private val delete: suspend (String) -> Boolean
) {
    private val lock = Any()
    private var generation = 0L
    private var readJob: Job? = null
    private val mutableState = MutableStateFlow(BillHistoryDetailState())
    val state = mutableState.asStateFlow()

    fun open(id: String) = synchronized(lock) {
        if (!state.value.isDeleting) {
            generation++
            val requestGeneration = generation
            readJob?.cancel()
            mutableState.value = BillHistoryDetailState(id = id, isLoading = true)
            readJob = scope.launch {
                try {
                    val record = read(id)
                    currentCoroutineContext().ensureActive()
                    check(record == null || record.id == id)
                    synchronized(lock) {
                        if (generation == requestGeneration) mutableState.value = BillHistoryDetailState(id, record)
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) {
                    synchronized(lock) {
                        if (generation == requestGeneration) mutableState.value = BillHistoryDetailState(id = id, loadFailed = true)
                    }
                }
            }
        }
    }

    fun retryRead() { state.value.takeIf { it.loadFailed }?.id?.let(::open) }

    fun deleteConfirmed(id: String) {
        val accepted = synchronized(lock) {
            val current = state.value
            if (current.id != id || current.record == null || current.isLoading || current.isDeleting || current.deleted) return
            mutableState.value = current.copy(isDeleting = true, deleteFailed = false)
            generation
        }
        scope.launch {
            try {
                val removed = delete(id)
                synchronized(lock) {
                    if (generation == accepted && state.value.id == id) {
                        // A concurrently missing ID is not reported as a successful deletion.
                        mutableState.value = BillHistoryDetailState(id = id, deleted = removed)
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                synchronized(lock) {
                    if (generation == accepted && state.value.id == id) mutableState.value = state.value.copy(isDeleting = false, deleteFailed = true)
                }
            }
        }
    }
}
