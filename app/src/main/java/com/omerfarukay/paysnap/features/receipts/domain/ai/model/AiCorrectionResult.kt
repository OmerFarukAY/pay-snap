package com.omerfarukay.paysnap.features.receipts.domain.ai.model

import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem

/**
 * Gemini REST modeli tarafından onarılan ve ayrıştırılan fiş sonucu.
 * Güvenlik kuralı gereği ham JSON içeriği veya istek detayları barındırmaz.
 */
data class AiCorrectionResult(
    val merchantName: String? = null,
    val items: List<ReceiptItem>,
    val aiDetectedTotalKurus: Long? = null
) {
    val calculatedTotalKurus: Long
        get() = items.sumOf { it.totalPriceKurus }

    val isAiTotalMatched: Boolean
        get() = aiDetectedTotalKurus != null && aiDetectedTotalKurus == calculatedTotalKurus

    val formattedCalculatedTotal: String
        get() = ReceiptItem.formatKurus(calculatedTotalKurus)

    val formattedAiDetectedTotal: String?
        get() = aiDetectedTotalKurus?.let { ReceiptItem.formatKurus(it) }
}

