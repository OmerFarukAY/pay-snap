package com.example.paysnap.ui.split.receipt

import com.example.paysnap.domain.receiptsplit.ReceiptSplitSnapshot
import com.example.paysnap.ui.split.items.ItemSplitUiState
import java.util.Collections

/** Caller supplies a new ID per actual delivery, never a content hash. Payload stays immutable per ID. */
data class ReceiptSplitDelivery(val deliveryId: String, val snapshot: ReceiptSplitSnapshot)

enum class ReceiptDeliveryOutcome { APPLIED, CANCELLED, FAILED }

/** At-least-once acknowledgement across recreation; the caller must handle it idempotently. */
data class ReceiptDeliveryResult(val deliveryId: String, val outcome: ReceiptDeliveryOutcome)

internal data class ReceiptImportUpdate(val session: ReceiptImportSession, val draft: ItemSplitUiState, val applied: Boolean = false)

/** Pure session reducer. Failed/cancelled replacements retain the exact old draft/result object. */
internal class ReceiptImportSession private constructor(
    handledIds: List<String>,
    val pendingId: String? = null,
    val pending: ReceiptSplitDelivery? = null,
    val lastResult: ReceiptDeliveryResult? = null,
    val error: String? = null
) {
    val handledIds: List<String> = Collections.unmodifiableList(ArrayList(handledIds))

    fun offer(draft: ItemSplitUiState, delivery: ReceiptSplitDelivery, requireConfirmation: Boolean = false): ReceiptImportUpdate {
        if (delivery.deliveryId in handledIds || (pendingId == delivery.deliveryId && pending != null)) return ReceiptImportUpdate(this, draft)
        try { requireDeliveryId(delivery.deliveryId) } catch (_: IllegalArgumentException) {
            return ReceiptImportUpdate(ReceiptImportSession(handledIds, pendingId, pending, lastResult, FAILURE), draft)
        }
        if (pendingId != null && pendingId != delivery.deliveryId) {
            return finish(draft, delivery.deliveryId, ReceiptDeliveryOutcome.FAILED, "Önce bekleyen fiş aktarımını tamamla veya iptal et.", clearPending = false)
        }
        val imported = try { ItemSplitUiState.fromReceipt(delivery) } catch (_: IllegalArgumentException) {
            return finish(draft, delivery.deliveryId, ReceiptDeliveryOutcome.FAILED, FAILURE)
        } catch (_: ArithmeticException) {
            return finish(draft, delivery.deliveryId, ReceiptDeliveryOutcome.FAILED, FAILURE)
        }
        if (pendingId != null || draft.hasDraftContent || requireConfirmation) {
            return ReceiptImportUpdate(ReceiptImportSession(handledIds, delivery.deliveryId, delivery, lastResult), draft)
        }
        return finish(imported, delivery.deliveryId, ReceiptDeliveryOutcome.APPLIED)
    }

    fun confirm(draft: ItemSplitUiState): ReceiptImportUpdate {
        val delivery = pending ?: return ReceiptImportUpdate(this, draft)
        val imported = try { ItemSplitUiState.fromReceipt(delivery) } catch (_: IllegalArgumentException) {
            return finish(draft, delivery.deliveryId, ReceiptDeliveryOutcome.FAILED, FAILURE)
        } catch (_: ArithmeticException) {
            return finish(draft, delivery.deliveryId, ReceiptDeliveryOutcome.FAILED, FAILURE)
        }
        return finish(imported, delivery.deliveryId, ReceiptDeliveryOutcome.APPLIED)
    }

    fun cancel(draft: ItemSplitUiState): ReceiptImportUpdate = pendingId?.let {
        finish(draft, it, ReceiptDeliveryOutcome.CANCELLED)
    } ?: ReceiptImportUpdate(this, draft)

    fun dismissError() = ReceiptImportSession(handledIds, pendingId, pending, lastResult)

    private fun finish(draft: ItemSplitUiState, id: String, outcome: ReceiptDeliveryOutcome,
                       error: String? = null, clearPending: Boolean = true): ReceiptImportUpdate =
        ReceiptImportUpdate(ReceiptImportSession(handledIds + id, if (clearPending) null else pendingId,
            if (clearPending) null else pending, ReceiptDeliveryResult(id, outcome), error), draft, outcome == ReceiptDeliveryOutcome.APPLIED)

    /** Only delivery IDs/outcomes enter saved state. Pending receipt payload must be redelivered. */
    fun saveDraft(): List<String> = buildList {
        add("1"); add(handledIds.size.toString()); addAll(handledIds)
        add(pendingId.orEmpty()); add(lastResult?.deliveryId.orEmpty()); add(lastResult?.outcome?.name.orEmpty())
    }

    companion object {
        private const val FAILURE = "Fiş aktarılamadı. Önceki taslak korundu; fiş bilgilerini kontrol edip yeni teslim kimliğiyle yeniden dene."
        fun empty() = ReceiptImportSession(emptyList())
        fun restoreDraft(tokens: List<String>): ReceiptImportSession = try {
            var cursor = 0
            fun next() = tokens[cursor++]
            require(next() == "1")
            val count = next().toInt().also { require(it in 0..tokens.size) }
            val handled = List(count) { next().also(::requireDeliveryId) }
            require(handled.distinct().size == handled.size)
            val pending = next().ifEmpty { null }?.also(::requireDeliveryId)
            val resultId = next().ifEmpty { null }
            val outcome = next()
            val result = resultId?.let { require(it in handled); ReceiptDeliveryResult(it, ReceiptDeliveryOutcome.valueOf(outcome)) }
            require((resultId != null || outcome.isEmpty()) && (pending == null || pending !in handled) && cursor == tokens.size)
            ReceiptImportSession(handled, pending, lastResult = result)
        } catch (_: RuntimeException) {
            ReceiptImportSession(emptyList(), error = "Fiş aktarım oturumu geri yüklenemedi. Mevcut taslağı kontrol et ve fişi yeniden teslim et.")
        }
    }
}
