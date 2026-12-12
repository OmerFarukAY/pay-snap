package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem

internal enum class ReceiptRegion { PRODUCTS, SUMMARY, PRODUCTS_AND_SUMMARY }

internal data class ReceiptRead(
    val ocr: OcrResult,
    val parsed: ParsedReceipt,
    val productRegion: OcrBox? = null,
    val summaryRegion: OcrBox? = null,
    val missingAdjustments: Int = 0,
    val unpricedProductRows: Int = 0,
    val ambiguousTotal: Boolean = false,
    val subtotalMismatch: Boolean = false,
    val printedSubtotalKurus: Long? = null,
) {
    val products get() = parsed.items.filter { it.totalPriceKurus >= 0 }
    val adjustments get() = parsed.items.filter { it.totalPriceKurus < 0 }
    val needsSemanticRetry get() = products.isEmpty() || unpricedProductRows > 0 || missingAdjustments > 0 ||
        ambiguousTotal || subtotalMismatch || !parsed.isTotalMatched || parsed.items.any { it.confidenceWarning }
    val complete get() = !needsSemanticRetry
    val subtotalSupported get() = printedSubtotalKurus != null && !subtotalMismatch && products.isNotEmpty()
    val shouldReadProducts get() = productRegion != null && (
        products.isEmpty() || unpricedProductRows > 0 || products.any { it.confidenceWarning } ||
            subtotalMismatch || !parsed.isTotalMatched
        )
    val shouldReadSummary get() = summaryRegion != null && (
        missingAdjustments > 0 || ambiguousTotal || subtotalMismatch || parsed.detectedTotalKurus == null ||
            adjustments.any { it.confidenceWarning } || (products.isNotEmpty() && !parsed.isTotalMatched)
        )

    fun forReview(): OcrResult = ocr.copy(requiresReview = ocr.requiresReview || needsSemanticRetry)
}

/** Keeps each independently read row intact. A matching sum cannot resolve contradictory good reads. */
internal object ReceiptReadSelection {
    private fun key(item: ReceiptItem) = Triple(
        ReceiptTextTokenizer.normalizeForComparison(item.name), item.quantity, item.totalPriceKurus,
    )

    private fun keys(items: List<ReceiptItem>) = items.map(::key).groupingBy { it }.eachCount()

    private fun productNamesAndQuantities(items: List<ReceiptItem>) =
        items.map { key(it).let { (name, quantity, _) -> name to quantity } }.groupingBy { it }.eachCount()

    private fun retains(kept: List<ReceiptItem>, next: List<ReceiptItem>): Boolean {
        val counts = keys(next)
        return keys(kept).all { (item, count) -> counts.getOrDefault(item, 0) >= count }
    }

    fun regional(current: ReceiptRead, next: ReceiptRead, region: ReceiptRegion): ReceiptRead {
        val combined = region == ReceiptRegion.PRODUCTS_AND_SUMMARY
        val supportedReduction = region != ReceiptRegion.SUMMARY && next.subtotalSupported &&
            retains(current.products.filterNot { it.confidenceWarning }, next.products)
        if ((current.products.size > next.products.size && !supportedReduction) || next.products.isEmpty() ||
            current.unpricedProductRows < next.unpricedProductRows ||
            current.missingAdjustments < next.missingAdjustments ||
            (current.parsed.detectedTotalKurus != null &&
                current.parsed.detectedTotalKurus != next.parsed.detectedTotalKurus) ||
            (!current.subtotalMismatch && next.subtotalMismatch)
        ) return current

        val independentlyReconciled = region != ReceiptRegion.SUMMARY &&
            !current.complete && next.parsed.isTotalMatched && next.subtotalSupported &&
            !next.ambiguousTotal && next.unpricedProductRows == 0
        val retained = when (region) {
            ReceiptRegion.PRODUCTS ->
                keys(current.adjustments) == keys(next.adjustments) &&
                    (independentlyReconciled || retains(current.products.filterNot { it.confidenceWarning }, next.products) ||
                        (current.subtotalMismatch && !next.subtotalMismatch &&
                            productNamesAndQuantities(current.products) == productNamesAndQuantities(next.products)))
            ReceiptRegion.SUMMARY ->
                keys(current.products) == keys(next.products) &&
                    retains(current.adjustments.filterNot { it.confidenceWarning }, next.adjustments)
            ReceiptRegion.PRODUCTS_AND_SUMMARY ->
                retains(current.adjustments.filterNot { it.confidenceWarning }, next.adjustments) &&
                    (retains(current.products.filterNot { it.confidenceWarning }, next.products) ||
                        (independentlyReconciled && productNamesAndQuantities(current.products) ==
                            productNamesAndQuantities(next.products)))
        }
        if (!retained) return current
        if (region != ReceiptRegion.SUMMARY && !next.complete && !next.subtotalSupported) return current
        if (combined && !next.subtotalSupported && keys(current.products) != keys(next.products)) return current

        val recoveredPrintedAdjustment = region != ReceiptRegion.PRODUCTS &&
            !current.parsed.isTotalMatched && next.parsed.isTotalMatched &&
            next.adjustments.size > current.adjustments.size && !next.ambiguousTotal

        val strongerEvidence = recoveredPrintedAdjustment || independentlyReconciled || next.products.size > current.products.size ||
            (supportedReduction && next.products.size < current.products.size) ||
            next.missingAdjustments < current.missingAdjustments ||
            next.unpricedProductRows < current.unpricedProductRows ||
            (current.ambiguousTotal && !next.ambiguousTotal) ||
            (current.subtotalMismatch && !next.subtotalMismatch) ||
            (current.parsed.detectedTotalKurus == null && next.parsed.detectedTotalKurus != null) ||
            next.parsed.items.count { it.confidenceWarning } < current.parsed.items.count { it.confidenceWarning }

        return if (strongerEvidence && (!current.parsed.isTotalMatched || next.parsed.isTotalMatched)) next else current
    }

    fun global(current: ReceiptRead, next: ReceiptRead): ReceiptRead {
        if (next.products.isEmpty()) return current
        val agree = keys(current.parsed.items) == keys(next.parsed.items) &&
            current.parsed.detectedTotalKurus == next.parsed.detectedTotalKurus
        if (!agree && current.complete && next.complete) {
            return current.copy(ocr = current.ocr.copy(requiresReview = true))
        }
        if (current.complete && !next.complete ||
            (!next.complete && !next.subtotalSupported && keys(current.products) != keys(next.products)) ||
            next.products.size < current.products.size ||
            next.missingAdjustments > current.missingAdjustments ||
            next.unpricedProductRows > current.unpricedProductRows ||
            next.ambiguousTotal && !current.ambiguousTotal ||
            next.subtotalMismatch && !current.subtotalMismatch ||
            !retains(current.adjustments.filterNot { it.confidenceWarning }, next.adjustments) ||
            !retains(current.products.filterNot { it.confidenceWarning }, next.products) ||
            (current.parsed.detectedTotalKurus != null &&
                current.parsed.detectedTotalKurus != next.parsed.detectedTotalKurus)
        ) return current
        return if (
            next.complete && !current.complete ||
            next.products.size > current.products.size ||
            next.missingAdjustments < current.missingAdjustments ||
            next.unpricedProductRows < current.unpricedProductRows ||
            next.parsed.items.count { it.confidenceWarning } < current.parsed.items.count { it.confidenceWarning } ||
            next.parsed.isTotalMatched && !current.parsed.isTotalMatched && agree
        ) next else current
    }
}
