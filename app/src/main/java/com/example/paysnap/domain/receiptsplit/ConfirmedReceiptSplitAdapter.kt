package com.example.paysnap.domain.receiptsplit

import com.example.paysnap.domain.calculator.SplitLineItem
import com.example.paysnap.domain.model.ConfirmedReceipt

/** Developer B boundary: validates a receipt without changing A's confirmation policy. */
object ConfirmedReceiptSplitAdapter {
    /**
     * Copies line totals directly; quantity is never a money multiplier here.
     * IDs/names must already be trimmed, as required by historical snapshots. Names
     * also follow the existing manual product UI's 160-character/control-character limit.
     * No identifier generation, name repair, assignment or adjustment is performed.
     *
     * @throws IllegalArgumentException for invalid products or a declared calculated
     * total that differs from the checked sum. The detected receipt total is only metadata.
     * @throws ArithmeticException when the sum exceeds Long.MAX_VALUE.
     */
    fun adapt(receipt: ConfirmedReceipt): ReceiptSplitSnapshot {
        val source = receipt.items.toList()
        require(source.isNotEmpty()) { "A receipt must contain at least one product." }
        val ids = HashSet<String>()
        val lines = ArrayList<SplitLineItem>(source.size)
        val confidenceWarnings = ArrayList<String>()
        var total = 0L
        for (item in source) {
            require(item.id.isNotBlank() && item.id == item.id.trim() && item.id.none { it.isISOControl() }) {
                "Product ID must be nonblank, trimmed and free of control characters."
            }
            require(ids.add(item.id)) { "Product IDs must be unique." }
            require(item.name.isNotBlank() && item.name == item.name.trim() &&
                item.name.length <= 160 && item.name.none { it.isISOControl() }) {
                "Product name must be trimmed, 1-160 characters and free of control characters."
            }
            val line = SplitLineItem(item.id, item.name, item.totalPriceKurus, item.quantity)
            total = Math.addExact(total, line.totalPriceKurus)
            lines.add(line)
            if (item.confidenceWarning) confidenceWarnings.add(item.id)
        }
        require(receipt.calculatedTotalKurus == total) { "Calculated total differs from product totals." }

        val warnings = ArrayList<ReceiptTotalWarning>()
        val detected = receipt.detectedTotalKurus
        if (detected == null) warnings.add(ReceiptTotalWarning.MISSING_DETECTED_TOTAL)
        else if (detected != total) warnings.add(ReceiptTotalWarning.DETECTED_TOTAL_MISMATCH)
        if (receipt.isTotalMatched != (detected != null && detected == total)) {
            warnings.add(ReceiptTotalWarning.INCONSISTENT_MATCH_FLAG)
        }
        return ReceiptSplitSnapshot(lines, total, detected, receipt.isTotalMatched,
            confidenceWarnings, warnings, receipt.merchantName, receipt.aiInsightNote)
    }
}
