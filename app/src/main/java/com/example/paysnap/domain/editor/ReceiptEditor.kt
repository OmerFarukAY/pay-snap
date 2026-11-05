package com.example.paysnap.domain.editor

import com.example.paysnap.domain.model.ConfirmedReceipt
import com.example.paysnap.domain.model.ParsedReceipt
import com.example.paysnap.domain.model.ReceiptItem
import java.util.UUID

data class DeletedItemRecord(
    val item: ReceiptItem,
    val originalIndex: Int
)

data class ReceiptEditorState(
    val items: List<ReceiptItem> = emptyList(),
    val merchantName: String? = null,
    val detectedTotalKurus: Long? = null,
    val lastDeletedItem: DeletedItemRecord? = null
) {
    val calculatedTotalKurus: Long
        get() = items.sumOf { it.totalPriceKurus }

    val isTotalMatched: Boolean
        get() = detectedTotalKurus != null && detectedTotalKurus == calculatedTotalKurus

    val differenceKurus: Long?
        get() = detectedTotalKurus?.let { calculatedTotalKurus - it }

    val formattedCalculatedTotal: String
        get() = ReceiptItem.formatKurus(calculatedTotalKurus)

    val formattedDetectedTotal: String?
        get() = detectedTotalKurus?.let { ReceiptItem.formatKurus(it) }

    val formattedDifference: String?
        get() = differenceKurus?.let { diff ->
            val sign = if (diff > 0) "+" else ""
            "$sign${ReceiptItem.formatKurus(diff)}"
        }
}

/**
 * Fiş üzerinde ekleme, silme, düzenleme ve geri alma (undo) işlemlerini yöneten
 * saf Kotlin durum motoru. Android framework bağımlılığı içermez.
 */
class ReceiptEditor(
    val state: ReceiptEditorState,
    private val idProvider: () -> String = { UUID.randomUUID().toString() }
) {

    /**
     * Mevcut bir kalemi günceller. Kalemin ID'si korunur.
     * Kullanıcı düzenlemesi olduğu için confidenceWarning kaldırılır.
     * Adet 1..99 sınırına çekilir.
     */
    fun updateItem(updatedItem: ReceiptItem): ReceiptEditor {
        val clampedQuantity = updatedItem.quantity.coerceIn(1, 99)
        val cleanItem = updatedItem.copy(
            quantity = clampedQuantity,
            confidenceWarning = false
        )

        val newItems = state.items.map { existing ->
            if (existing.id == cleanItem.id) cleanItem else existing
        }

        return ReceiptEditor(
            state = state.copy(items = newItems),
            idProvider = idProvider
        )
    }

    /**
     * Kalemi listeden siler ve geri alınabilmesi için kaydeder.
     */
    fun deleteItem(itemId: String): ReceiptEditor {
        val index = state.items.indexOfFirst { it.id == itemId }
        if (index == -1) return this

        val removedItem = state.items[index]
        val newItems = state.items.toMutableList().apply { removeAt(index) }

        return ReceiptEditor(
            state = state.copy(
                items = newItems,
                lastDeletedItem = DeletedItemRecord(removedItem, index)
            ),
            idProvider = idProvider
        )
    }

    /**
     * Son silinen kalemi orijinal indeksi ve ID'si ile listeye geri yükler.
     */
    fun undoDelete(): ReceiptEditor {
        val record = state.lastDeletedItem ?: return this

        val newItems = state.items.toMutableList()
        val insertIndex = record.originalIndex.coerceIn(0, newItems.size)
        newItems.add(insertIndex, record.item)

        return ReceiptEditor(
            state = state.copy(
                items = newItems,
                lastDeletedItem = null
            ),
            idProvider = idProvider
        )
    }

    /**
     * Listeye yeni bir kalem ekler.
     * Adet 1..99 aralığında sınırlanır, idProvider ile benzersiz ID üretilir.
     */
    fun addItem(name: String, quantity: Int, priceKurus: Long): ReceiptEditor {
        val clampedQty = quantity.coerceIn(1, 99)
        val newItem = ReceiptItem(
            id = idProvider(),
            name = name.trim(),
            quantity = clampedQty,
            totalPriceKurus = priceKurus,
            confidenceWarning = false
        )

        return ReceiptEditor(
            state = state.copy(items = state.items + newItem),
            idProvider = idProvider
        )
    }

    fun setDetectedTotal(kurus: Long?): ReceiptEditor {
        return ReceiptEditor(
            state = state.copy(detectedTotalKurus = kurus),
            idProvider = idProvider
        )
    }

    fun setMerchantName(name: String?): ReceiptEditor {
        val cleanName = name?.trim()?.ifBlank { null }
        return ReceiptEditor(
            state = state.copy(merchantName = cleanName),
            idProvider = idProvider
        )
    }

    /**
     * Geliştirici B'nin hesap bölüştürme motoruna aktarılacak nihai sözleşmeyi üretir.
     */
    fun toConfirmedReceipt(): ConfirmedReceipt {
        return ConfirmedReceipt(
            items = state.items,
            merchantName = state.merchantName,
            calculatedTotalKurus = state.calculatedTotalKurus,
            detectedTotalKurus = state.detectedTotalKurus,
            isTotalMatched = state.isTotalMatched,
            aiInsightNote = null
        )
    }

    companion object {
        fun fromParsedReceipt(
            parsed: ParsedReceipt,
            idProvider: () -> String = { UUID.randomUUID().toString() }
        ): ReceiptEditor {
            return ReceiptEditor(
                state = ReceiptEditorState(
                    items = parsed.items,
                    merchantName = parsed.merchantName,
                    detectedTotalKurus = parsed.detectedTotalKurus,
                    lastDeletedItem = null
                ),
                idProvider = idProvider
            )
        }
    }
}

