package com.omerfarukay.paysnap.features.receipts.domain.model

import java.util.Locale
import java.util.UUID

/**
 * Fişteki her bir ayrıştırılmış kalemi temsil eden model.
 * Finansal hesaplama hassasiyeti için para değerleri kuruş cinsinden (Long) tutulur.
 */
data class ReceiptItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val quantity: Int = 1,
    val totalPriceKurus: Long,
    val confidenceWarning: Boolean = false
) {
    /**
     * Birim fiyat saklanmaz, adet üzerinden anlık hesaplanır.
     */
    val unitPriceKurus: Long
        get() = if (quantity > 0) totalPriceKurus / quantity else totalPriceKurus

    val formattedTotalPrice: String
        get() = formatKurus(totalPriceKurus)

    val formattedUnitPrice: String
        get() = formatKurus(unitPriceKurus)

    companion object {
        fun formatKurus(kurus: Long): String {
            val lira = kurus / 100
            val kurusPart = kotlin.math.abs(kurus % 100)
            return String.format(Locale.getDefault(), "%,d.%02d ₺", lira, kurusPart)
        }
    }
}

