package com.example.paysnap.ui.split.history

import com.example.paysnap.domain.history.BillHistoryRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.WeakHashMap

sealed interface BillHistorySaveStatus {
    data object Idle : BillHistorySaveStatus
    data object Saving : BillHistorySaveStatus
    data class Saved(val id: String) : BillHistorySaveStatus
    data class Failed(val message: String) : BillHistorySaveStatus
}

/** Activity-owned jobs outlive tab disposal; no second database or global state. */
class BillHistorySaver internal constructor(
    private val scope: CoroutineScope,
    private val write: suspend (BillHistorySaveRequest, BillHistoryRecord) -> Unit,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val now: () -> Long = System::currentTimeMillis
) {
    private class Attempt {
        val status = MutableStateFlow<BillHistorySaveStatus>(BillHistorySaveStatus.Idle)
        var record: BillHistoryRecord? = null
    }
    private val lock = Any()
    // Result objects use identity equality. Attempts never retain their weak calculation key.
    private val attempts = WeakHashMap<Any, Attempt>()

    fun stateFor(request: BillHistorySaveRequest): StateFlow<BillHistorySaveStatus> = synchronized(lock) {
        attempts.getOrPut(request.calculation) { Attempt() }.status.asStateFlow()
    }

    fun save(request: BillHistorySaveRequest) {
        val attempt = synchronized(lock) {
            val entry = attempts.getOrPut(request.calculation) { Attempt() }
            if (entry.status.value == BillHistorySaveStatus.Saving || entry.status.value is BillHistorySaveStatus.Saved) return
            entry.status.value = BillHistorySaveStatus.Saving
            entry
        }
        scope.launch {
            try {
                // Create once, on explicit Save. Keep both ID and timestamp for every retry.
                val record = attempt.record ?: request.snapshot(newId(), now()).also { attempt.record = it }
                write(request, record)
                attempt.status.value = BillHistorySaveStatus.Saved(record.id)
            } catch (cancelled: CancellationException) {
                attempt.status.value = BillHistorySaveStatus.Failed("Kayıt onaylanamadı. Yeniden deneyebilirsin.")
                throw cancelled
            } catch (_: IllegalArgumentException) {
                attempt.status.value = BillHistorySaveStatus.Failed("Hesap bilgileri değişmiş olabilir. Kontrol edip yeniden hesapla.")
            } catch (_: Exception) {
                attempt.status.value = BillHistorySaveStatus.Failed("Hesap kaydedilemedi. Yeniden deneyebilirsin.")
            }
        }
    }
}
