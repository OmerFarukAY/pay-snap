package com.omerfarukay.paysnap.features.receipts.domain.model

/**
 * OCR ve geometrik ayrıştırma sonucunda oluşan fiş veri modeli.
 */
data class ParsedReceipt(
    val merchantName: String? = null,
    val receiptDate: String? = null,
    val items: List<ReceiptItem> = emptyList(),
    val detectedTotalKurus: Long? = null,
    val aiInsightNote: String? = null,
    val rawOcrText: String? = null,
    val requiresOcrReview: Boolean = false,
    val previewReview: ReceiptPreviewReview? = null,
) {
    /**
     * Ayrıştırılan ürünlerin matematiksel toplamı (kuruş).
     */
    val calculatedTotalKurus: Long
        get() = items.sumOf { it.totalPriceKurus }

    /**
     * Fiş üzerindeki resmi toplam ile kalemlerin toplamının eşleşme durumu.
     * Saklanmaz, anlık hesaplanır.
     */
    val isTotalMatched: Boolean
        get() = detectedTotalKurus != null && detectedTotalKurus == calculatedTotalKurus

    val formattedDetectedTotal: String?
        get() = detectedTotalKurus?.let { ReceiptItem.formatKurus(it) }

    val formattedCalculatedTotal: String
        get() = ReceiptItem.formatKurus(calculatedTotalKurus)
}

