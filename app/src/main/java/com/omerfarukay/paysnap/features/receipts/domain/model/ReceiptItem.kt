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
            val isNegative = kurus < 0L
            val absKurus = if (kurus == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(kurus)
            val lira = absKurus / 100L
            val kurusPart = absKurus % 100L
            val sign = if (isNegative) "-" else ""
            val formattedLira = String.format(Locale.US, "%,d", lira)
            return "$sign$formattedLira.${"%02d".format(Locale.US, kurusPart)} ₺"
        }
    }
}

internal val List<ReceiptItem>.productCount: Int
    get() = count { it.totalPriceKurus >= 0L }

