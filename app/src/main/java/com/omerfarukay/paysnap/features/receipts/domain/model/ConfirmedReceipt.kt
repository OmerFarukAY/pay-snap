package com.omerfarukay.paysnap.features.receipts.domain.model

/**
 * Geliştirici A'nın doğrulama motorundan çıkıp Geliştirici B'nin hesap bölüştürme motoruna
 * teslim edilen nihai, doğrulanmış ve immutable fiş veri sözleşmesi.
 * Pure Kotlin sınıfıdır.
 */
data class ConfirmedReceipt(
    val items: List<ReceiptItem>,
    val merchantName: String?,
    val calculatedTotalKurus: Long,
    val detectedTotalKurus: Long?,
    val isTotalMatched: Boolean,
    val aiInsightNote: String? = null
) {
    val formattedCalculatedTotal: String
        get() = ReceiptItem.formatKurus(calculatedTotalKurus)

    val formattedDetectedTotal: String?
        get() = detectedTotalKurus?.let { ReceiptItem.formatKurus(it) }

    /**
     * Fişteki resmi toplam ile kalemlerin toplamı arasındaki fark (kuruş).
     * Pozitif: Kalemler fazla. Negatif: Fiş toplamı fazla (eksik kalem var).
     */
    val differenceKurus: Long?
        get() = detectedTotalKurus?.let { calculatedTotalKurus - it }

    val formattedDifference: String?
        get() = differenceKurus?.let { diff ->
            val sign = if (diff > 0) "+" else ""
            "$sign${ReceiptItem.formatKurus(diff)}"
        }
}

