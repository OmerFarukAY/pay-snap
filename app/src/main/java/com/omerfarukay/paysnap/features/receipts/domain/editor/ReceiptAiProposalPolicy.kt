package com.omerfarukay.paysnap.features.receipts.domain.editor

import com.omerfarukay.paysnap.features.receipts.domain.ai.model.AiCorrectionResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import com.omerfarukay.paysnap.features.receipts.domain.parser.ReceiptTextTokenizer
import java.math.BigInteger

internal object ReceiptAiProposalPolicy {
    enum class Decision { SHOW_PREVIEW, NO_CHANGE, UNSAFE }

    fun evaluate(current: ReceiptEditorState, proposed: AiCorrectionResult): Decision {
        if (proposed.items.none { it.totalPriceKurus >= 0L } || proposed.items.any {
            it.name.isBlank() || it.quantity !in 1..99 ||
                (it.totalPriceKurus < 0 && !ReceiptTextTokenizer.isDiscountLine(it.name))
        }) return Decision.UNSAFE

        val proposedTotal = sum(proposed.items)?.takeIf { it >= 0 } ?: return Decision.UNSAFE
        // Gemini's parser discards zero-price suggestions. Preserve any such rows the user has in the editor.
        val currentFree = current.items.filter { it.totalPriceKurus == 0L }.groupingBy(::itemDetails).eachCount()
        val proposedFree = proposed.items.filter { it.totalPriceKurus == 0L }.groupingBy(::itemDetails).eachCount()
        if (currentFree.any { (item, count) -> proposedFree.getOrDefault(item, 0) < count }) {
            return Decision.UNSAFE
        }

        val knownTotal = current.detectedTotalKurus
        if (knownTotal != null && proposed.aiDetectedTotalKurus != null &&
            knownTotal != proposed.aiDetectedTotalKurus
        ) return Decision.UNSAFE
        val currentDiscounts = current.items.filter { it.totalPriceKurus < 0 }.map { it.totalPriceKurus }.sorted()
        val proposedDiscounts = proposed.items.filter { it.totalPriceKurus < 0 }.map { it.totalPriceKurus }.sorted()
        if (currentDiscounts.isNotEmpty() && currentDiscounts != proposedDiscounts) return Decision.UNSAFE
        val currentTotal = sum(current.items)
        if (knownTotal != null && current.items.isNotEmpty() && currentTotal != null) {
            if (distance(proposedTotal, knownTotal) > distance(currentTotal, knownTotal)) {
                return Decision.UNSAFE
            }
        } else if (knownTotal == null && proposed.aiDetectedTotalKurus != null &&
            proposed.aiDetectedTotalKurus != proposedTotal
        ) {
            return Decision.UNSAFE
        }

        val resultingTotal = knownTotal ?: proposed.aiDetectedTotalKurus
        val resultingMerchant = proposed.merchantName ?: current.merchantName
        if (resultingTotal == knownTotal && resultingMerchant == current.merchantName &&
            proposed.items.map(::itemDetails) == current.items.map(::itemDetails)
        ) return Decision.NO_CHANGE

        return Decision.SHOW_PREVIEW
    }

    private fun itemDetails(item: ReceiptItem) = Triple(item.name, item.quantity, item.totalPriceKurus)

    private fun sum(items: List<ReceiptItem>): Long? = try {
        items.fold(0L) { total, item -> Math.addExact(total, item.totalPriceKurus) }
    } catch (_: ArithmeticException) {
        null
    }

    private fun distance(actual: Long, expected: Long): BigInteger =
        BigInteger.valueOf(actual).subtract(BigInteger.valueOf(expected)).abs()
}
