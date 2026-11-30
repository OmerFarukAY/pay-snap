package com.omerfarukay.paysnap.features.receipts.domain.receiptsplit

import com.omerfarukay.paysnap.features.receipts.domain.calculator.SplitLineItem
import com.omerfarukay.paysnap.features.receipts.domain.model.ConfirmedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import java.math.BigInteger

/** Developer B boundary: validates a receipt without changing A's confirmation policy. */
object ConfirmedReceiptSplitAdapter {
    /**
     * Copies line totals directly; quantity is never a money multiplier here.
     * Negative items represent receipt-level discounts, which are partitioned out of
     * [ReceiptSplitSnapshot.lineItems] into [ReceiptSplitSnapshot.discountKurus] so
     * [SplitLineItem]'s non-negative invariant remains intact.
     * IDs/names must already be trimmed, as required by historical snapshots. Names
     * also follow the existing manual product UI's 160-character/control-character limit.
     * No identifier generation, name repair, assignment or adjustment is performed.
     *
     * @throws IllegalArgumentException for invalid products, negative-only receipts,
     * discounts exceeding gross total, or a declared calculated total that differs
     * from the net sum. The detected receipt total is only metadata.
     * @throws ArithmeticException when the gross product sum exceeds Long.MAX_VALUE.
     */
    fun adapt(receipt: ConfirmedReceipt): ReceiptSplitSnapshot {
        val source = receipt.items.toList()
        require(source.isNotEmpty()) { "A receipt must contain at least one product." }
        val ids = HashSet<String>(source.size)
        val positiveItems = ArrayList<ReceiptItem>(source.size)
        val discountItems = ArrayList<ReceiptItem>()
        for (item in source) {
            require(item.id.isNotBlank() && item.id == item.id.trim() && item.id.none { it.isISOControl() }) {
                "Product ID must be nonblank, trimmed and free of control characters."
            }
            require(ids.add(item.id)) { "Product IDs must be unique." }
            require(item.name.isNotBlank() && item.name == item.name.trim() &&
                item.name.length <= 160 && item.name.none { it.isISOControl() }) {
                "Product name must be trimmed, 1-160 characters and free of control characters."
            }
            require(item.quantity > 0) { "Product quantity must be positive." }
            if (item.totalPriceKurus >= 0L) {
                positiveItems.add(item)
            } else {
                discountItems.add(item)
            }
        }
        require(positiveItems.isNotEmpty()) { "A receipt must contain at least one product." }

        val lines = ArrayList<SplitLineItem>(positiveItems.size)
        val confidenceWarnings = ArrayList<String>()
        var grossTotalKurus = 0L
        for (item in positiveItems) {
            val line = SplitLineItem(item.id, item.name, item.totalPriceKurus, item.quantity)
            grossTotalKurus = Math.addExact(grossTotalKurus, line.totalPriceKurus)
            lines.add(line)
            if (item.confidenceWarning) confidenceWarnings.add(item.id)
        }

        var discountBig = BigInteger.ZERO
        for (item in discountItems) {
            discountBig = discountBig.add(BigInteger.valueOf(item.totalPriceKurus).negate())
        }
        require(discountBig <= BigInteger.valueOf(grossTotalKurus)) { "Discount exceeds gross product total." }
        val discountKurus = if (discountBig.bitLength() > 63) {
            throw ArithmeticException("BigInteger out of long range")
        } else {
            discountBig.toLong()
        }
        val netTotalKurus = grossTotalKurus - discountKurus

        require(receipt.calculatedTotalKurus == netTotalKurus) { "Calculated total differs from product totals." }

        val warnings = ArrayList<ReceiptTotalWarning>()
        val detected = receipt.detectedTotalKurus
        if (detected == null) warnings.add(ReceiptTotalWarning.MISSING_DETECTED_TOTAL)
        else if (detected != netTotalKurus) warnings.add(ReceiptTotalWarning.DETECTED_TOTAL_MISMATCH)
        if (receipt.isTotalMatched != (detected != null && detected == netTotalKurus)) {
            warnings.add(ReceiptTotalWarning.INCONSISTENT_MATCH_FLAG)
        }
        val discountLabel = discountItems.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.name }
        return ReceiptSplitSnapshot(
            lines,
            netTotalKurus,
            detected,
            receipt.isTotalMatched,
            confidenceWarnings,
            warnings,
            receipt.merchantName,
            receipt.aiInsightNote,
            discountKurus,
            discountLabel,
            grossTotalKurus
        )
    }
}
