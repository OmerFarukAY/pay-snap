package com.example.paysnap.ui.split.receipt

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.example.paysnap.domain.model.ConfirmedReceipt
import com.example.paysnap.domain.receiptsplit.ConfirmedReceiptSplitAdapter
import com.example.paysnap.domain.receiptsplit.ReceiptSplitSnapshot
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ReceiptHandoffState(
    val pending: ReceiptSplitDelivery? = null,
    val notice: String? = null,
    val canRetry: Boolean = false
)

/** Activity-owned handoff. Only small identity tokens enter SavedStateHandle, never receipt data. */
class ReceiptHandoffViewModel(private val saved: SavedStateHandle) : ViewModel() {
    private var confirmationId: String? = saved[CONFIRMATION]
    private var retrySnapshot: ReceiptSplitSnapshot? = null
    private val mutable = MutableStateFlow(ReceiptHandoffState(notice =
        if (saved.get<String>(PENDING) != null) LOST else null))
    val state = mutable.asStateFlow()

    init { saved.remove<String>(PENDING) }

    /** One immutable delivery per confirmation event; repeated/stale callbacks cannot replace it. */
    fun confirm(eventId: String, receipt: ConfirmedReceipt): Boolean {
        if (eventId == confirmationId) return mutable.value.pending != null
        if (mutable.value.pending != null) {
            mutable.value = mutable.value.copy(notice = "Önce bekleyen fiş aktarımını tamamla veya iptal et.")
            return false
        }
        val snapshot = try { ConfirmedReceiptSplitAdapter.adapt(receipt) }
        catch (_: IllegalArgumentException) { return invalidReceipt() }
        catch (_: ArithmeticException) { return invalidReceipt() }
        confirmationId = eventId
        saved[CONFIRMATION] = eventId
        retrySnapshot = null
        deliver(snapshot)
        return true
    }

    fun handled(result: ReceiptDeliveryResult) {
        val pending = mutable.value.pending ?: return
        if (pending.deliveryId != result.deliveryId) return
        saved.remove<String>(PENDING)
        if (result.outcome == ReceiptDeliveryOutcome.FAILED) {
            retrySnapshot = pending.snapshot
            mutable.value = ReceiptHandoffState(notice = "Fiş taslağa aktarılamadı. Önceki hesap korundu; yeniden deneyebilirsin.", canRetry = true)
        } else {
            retrySnapshot = null
            // APPLIED acknowledges a draft import only. Room persistence remains an explicit action.
            mutable.value = ReceiptHandoffState()
        }
    }

    /** An explicit retry gets a fresh ID because the import session has already handled FAILED. */
    fun retry(): Boolean {
        val snapshot = retrySnapshot ?: return false
        if (mutable.value.pending != null) return false
        retrySnapshot = null
        deliver(snapshot)
        return true
    }

    fun dismissNotice() { mutable.value = mutable.value.copy(notice = null) }

    private fun deliver(snapshot: ReceiptSplitSnapshot) {
        val delivery = ReceiptSplitDelivery(UUID.randomUUID().toString(), snapshot)
        saved[PENDING] = delivery.deliveryId
        mutable.value = ReceiptHandoffState(pending = delivery)
    }

    private fun invalidReceipt(): Boolean {
        retrySnapshot = null
        mutable.value = ReceiptHandoffState(notice = "Fiş aktarılamadı. Ürün bilgilerini kontrol edip yeniden onayla.")
        return false
    }

    private companion object {
        const val PENDING = "receipt-handoff-pending-id"
        const val CONFIRMATION = "receipt-handoff-confirmation-id"
        const val LOST = "Bekleyen fiş verisi bellekten kayboldu. Önceki taslak korundu; fişi yeniden tara ve doğrula."
    }
}
