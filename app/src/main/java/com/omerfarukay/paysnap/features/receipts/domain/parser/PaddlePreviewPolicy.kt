package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptPreviewField
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptPreviewReview
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptPriceObservation

internal object PaddlePreviewPolicy {
    private val detachedRate = Regex("""^[\p{L}\d]{1,2}(?:00|01|08|10|18|20)$""")

    fun annotate(
        frame: ReceiptHybridLab.Inspection,
        receipt: ParsedReceipt,
        alternativePrices: Map<String, ReceiptPriceObservation> = emptyMap(),
    ): ParsedReceipt {
        val flagged = mutableMapOf<String, Set<ReceiptPreviewField>>()
        val rowsByItem = frame.trace.products.mapNotNull { product ->
            frame.receipt.items.getOrNull(product.index)?.id?.let { it to product }
        }.toMap()
        for (item in receipt.items) {
            val evidence = rowsByItem[item.id]
            val source = evidence?.let { frame.trace.rows.getOrNull(it.row) }
            val label = source?.words.orEmpty().joinToString(" ", transform = LabWord::text)
            val fields = buildSet {
                if (evidence?.amount == null || evidence.amount.corrected) add(ReceiptPreviewField.PRICE)
                if (item.confidenceWarning || suspiciousRate(frame, evidence, item.name)) {
                    add(ReceiptPreviewField.NAME)
                    add(ReceiptPreviewField.PRICE)
                }
                if (item.totalPriceKurus < 0L) {
                    if (isNotEmpty()) add(ReceiptPreviewField.DISCOUNT)
                } else if (ReceiptRowLabels.isWeightCell(label) ||
                    label.split(Regex("""\s+""")).windowed(2).any {
                        ReceiptRowLabels.isWeightCell(it.joinToString(" "))
                    } || label.split(' ').any(ReceiptRowLabels::isWeightCell)
                ) {
                    add(ReceiptPreviewField.WEIGHT)
                } else if (item.quantity == 1 && !ReceiptRowLabels.hasExplicitQuantity(label) &&
                    frame.trace.rows.getOrNull((evidence?.row ?: 0) - 1)?.decision != "linked_quantity_and_unit"
                ) {
                    add(ReceiptPreviewField.ASSUMED_QUANTITY)
                }
            }
            if (fields.isNotEmpty()) flagged[item.id] = fields
        }
        val summary = buildSet {
            if (frame.read.ambiguousTotal || !receipt.isTotalMatched) add(ReceiptPreviewField.TOTAL)
            if (frame.read.missingAdjustments > 0) add(ReceiptPreviewField.DISCOUNT)
            if (frame.read.unpricedProductRows > 0 || receipt.items.isEmpty()) add(ReceiptPreviewField.MISSING_ROW)
        }
        val substantiveWarning = flagged.values.any { fields -> fields.any { it != ReceiptPreviewField.ASSUMED_QUANTITY } }
        return receipt.copy(
            requiresOcrReview = receipt.requiresOcrReview || summary.isNotEmpty() || substantiveWarning,
            previewReview = ReceiptPreviewReview(flagged, summary, alternativePrices),
        )
    }

    fun oneSuspectBand(frame: ReceiptHybridLab.Inspection): OcrBox? {
        val suspect = frame.trace.products.filter { row ->
            val item = frame.receipt.items[row.index]
            !row.adjustment && row.amount != null &&
                (row.amount.corrected || suspiciousRate(frame, row, item.name))
        }.singleOrNull() ?: return null
        val words = frame.trace.rows[suspect.row].words
        val top = words.minOfOrNull { it.box.top } ?: return null
        val bottom = words.maxOf { it.box.bottom }
        val margin = (bottom - top).coerceAtLeast(6)
        val band = OcrBox(0, (top - margin).coerceAtLeast(0), frame.width, (bottom + margin).coerceAtMost(frame.height))
        return band.takeIf { it.height * 4L <= frame.height && it.height > 0 }
    }

    private fun suspiciousRate(frame: ReceiptHybridLab.Inspection, product: LabProduct?, name: String): Boolean {
        val price = product?.amount ?: return false
        val words = frame.trace.rows[product.row].words
        if (price.first < 2 || price.first !in words.indices) return false
        val suffix = words[price.first - 1]
        val previous = words[price.first - 2]
        return detachedRate.matches(suffix.text) &&
            name.trimEnd().endsWith(suffix.text, ignoreCase = true) &&
            suffix.left - previous.right > maxOf(suffix.height, previous.height) * 1.05f &&
            words[price.first].left - suffix.right > suffix.height * .35f
    }
}
