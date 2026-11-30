package com.omerfarukay.paysnap.features.receipts.domain.ai

import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem

/**
 * Fiş kalemlerinden tamamen deterministik ve saf Kotlin matematiği ile harcama içgörüsü üreten motor.
 * Kişi sayısı bilinmediğinden kişi başı varsayımı yapmaz; yalnızca fiş gerçeklerini raporlar.
 */
object ReceiptInsightCalculator {

    /**
     * Kuruş değerleri üzerinden taşma korumalı (Long overflow guard) ve
     * yarım-yukarı (HALF_UP) yuvarlamalı tamsayı yüzde payı hesaplar.
     */
    fun calculatePercentageHalfUp(itemKurus: Long, totalKurus: Long): Int {
        if (totalKurus <= 0L || itemKurus <= 0L) return 0
        if (itemKurus >= totalKurus) return 100

        // Taşma koruması (itemKurus * 1000L > Long.MAX_VALUE kontrolü)
        val scaled = if (itemKurus <= Long.MAX_VALUE / 1000L) {
            itemKurus * 1000L
        } else {
            return ((itemKurus.toDouble() / totalKurus.toDouble() * 100.0) + 0.5)
                .toInt()
                .coerceIn(0, 100)
        }

        val divided = scaled / totalKurus
        val rounded = (divided + 5L) / 10L
        return rounded.coerceIn(0L, 100L).toInt()
    }

    /**
     * Çözümlenen veya onaylanan fiş kalemlerini analiz ederek kısa, olgusal bir masa harcama notu üretir.
     */
    fun generateSpendingInsight(items: List<ReceiptItem>, totalKurus: Long): String? {
        if (items.isEmpty() || totalKurus <= 0L) return null

        val topItem = items.filter { it.totalPriceKurus > 0 }.maxByOrNull { it.totalPriceKurus } ?: return null
        val pct = calculatePercentageHalfUp(topItem.totalPriceKurus, totalKurus)

        val itemCount = items.size
        return if (itemCount == 1) {
            "Tek kalemli adisyon: ${topItem.name} (${topItem.formattedTotalPrice})."
        } else {
            "Masanın en yüksek harcama kalemi: ${topItem.name} (${topItem.formattedTotalPrice}, toplamın %${pct}'i)."
        }
    }
}

