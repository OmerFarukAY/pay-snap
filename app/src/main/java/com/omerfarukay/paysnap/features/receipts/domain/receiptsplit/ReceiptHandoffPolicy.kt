package com.omerfarukay.paysnap.features.receipts.domain.receiptsplit

import com.omerfarukay.paysnap.features.receipts.domain.model.ConfirmedReceipt

internal object ReceiptHandoffPolicy {
    fun hasValidNet(receipt: ConfirmedReceipt): Boolean {
        val net = try {
            ConfirmedReceiptSplitAdapter.adapt(receipt).totalKurus
        } catch (_: IllegalArgumentException) {
            return false
        } catch (_: ArithmeticException) {
            return false
        }
        return net > 0L && (receipt.detectedTotalKurus == null || receipt.detectedTotalKurus == net)
    }
}
