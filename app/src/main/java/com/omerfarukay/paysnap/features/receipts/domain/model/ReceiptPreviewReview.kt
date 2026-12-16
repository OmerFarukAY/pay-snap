package com.omerfarukay.paysnap.features.receipts.domain.model

enum class ReceiptPreviewField {
    NAME, PRICE, ASSUMED_QUANTITY, WEIGHT, DISCOUNT, TOTAL, MISSING_ROW
}

data class ReceiptPriceObservation(val minorUnits: Long, val box: OcrBox, val passes: List<String>)

data class ReceiptPreviewReview(
    val rowFields: Map<String, Set<ReceiptPreviewField>>,
    val summaryFields: Set<ReceiptPreviewField>,
    val alternativePrices: Map<String, ReceiptPriceObservation> = emptyMap(),
) {
    fun pendingRows(items: List<ReceiptItem>, reviewedRows: Set<String>): Set<String> =
        items.mapNotNullTo(mutableSetOf()) { row ->
            row.id.takeIf { it !in reviewedRows && (it in rowFields || row.confidenceWarning) }
        }

    fun canConfirm(
        items: List<ReceiptItem>,
        detectedTotal: Long?,
        reviewedRows: Set<String>,
        summaryReviewed: Boolean,
    ): Boolean {
        if (!summaryReviewed || pendingRows(items, reviewedRows).isNotEmpty()) return false
        if (items.none { it.totalPriceKurus > 0L }) return false
        val sum = try {
            items.fold(0L) { total, row -> Math.addExact(total, row.totalPriceKurus) }
        } catch (_: ArithmeticException) {
            return false
        }
        return sum > 0L && (detectedTotal == null || detectedTotal == sum)
    }
}
