package com.omerfarukay.paysnap.features.receipts.domain.editor

import com.omerfarukay.paysnap.features.receipts.domain.ai.model.AiCorrectionResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ConfirmedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import java.util.UUID

data class DeletedItemRecord(
    val item: ReceiptItem,
    val originalIndex: Int
)

data class ReceiptEditorState(
    val items: List<ReceiptItem> = emptyList(),
    val merchantName: String? = null,
    val detectedTotalKurus: Long? = null,
    val lastDeletedItem: DeletedItemRecord? = null,
    val aiInsightNote: String? = null,
    val canUndoAi: Boolean = false,
    val isPreAiStateDirty: Boolean = false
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
 * Fiş üzerinde ekleme, silme, düzenleme, geri alma (undo) ve yapay zeka entegrasyonunu
 * yöneten saf Kotlin durum motoru. Android framework bağımlılığı içermez.
 */
class ReceiptEditor(
    val state: ReceiptEditorState,
    private val preAiState: ReceiptEditorState? = null,
    private val idProvider: () -> String = { UUID.randomUUID().toString() }
) {

    /**
     * Mevcut bir kalemi günceller. Kalemin ID'si korunur.
     * Kullanıcı düzenlemesi olduğu için confidenceWarning kaldırılır.
     * Adet 1..99 sınırına çekilir.
     */
    fun updateItem(updatedItem: ReceiptItem): ReceiptEditor {
        val clampedQuantity = updatedItem.quantity.coerceIn(1, 99)
        val sanitizedName = sanitizeName(updatedItem.name)
        val cleanItem = updatedItem.copy(
            name = sanitizedName,
            quantity = clampedQuantity,
            confidenceWarning = false
        )

        val newItems = state.items.map { existing ->
            if (existing.id == cleanItem.id) cleanItem else existing
        }

        return ReceiptEditor(
            state = state.copy(
                items = newItems,
                isPreAiStateDirty = preAiState != null
            ),
            preAiState = preAiState,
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
                lastDeletedItem = DeletedItemRecord(removedItem, index),
                isPreAiStateDirty = preAiState != null
            ),
            preAiState = preAiState,
            idProvider = idProvider
        )
    }

    /**
     * Son silinen kalemi orijinal indeksi ve ID'si ile listeye geri yükler.
     * AI geri alma durumunu etkilemez.
     */
    fun undoDelete(): ReceiptEditor {
        val record = state.lastDeletedItem ?: return this

        val newItems = state.items.toMutableList()
        val insertIndex = record.originalIndex.coerceIn(0, newItems.size)
        newItems.add(insertIndex, record.item)

        return ReceiptEditor(
            state = state.copy(
                items = newItems,
                lastDeletedItem = null,
                isPreAiStateDirty = preAiState != null
            ),
            preAiState = preAiState,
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
            name = sanitizeName(name),
            quantity = clampedQty,
            totalPriceKurus = priceKurus,
            confidenceWarning = false
        )

        return ReceiptEditor(
            state = state.copy(
                items = state.items + newItem,
                isPreAiStateDirty = preAiState != null
            ),
            preAiState = preAiState,
            idProvider = idProvider
        )
    }

    private fun sanitizeName(raw: String): String {
        return raw.map { ch -> if (Character.isISOControl(ch)) ' ' else ch }
            .joinToString("")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(160)
            .trim()
    }

    fun setDetectedTotal(kurus: Long?): ReceiptEditor {
        return ReceiptEditor(
            state = state.copy(
                detectedTotalKurus = kurus,
                isPreAiStateDirty = preAiState != null
            ),
            preAiState = preAiState,
            idProvider = idProvider
        )
    }

    fun setMerchantName(name: String?): ReceiptEditor {
        val cleanName = name?.trim()?.ifBlank { null }
        return ReceiptEditor(
            state = state.copy(
                merchantName = cleanName,
                isPreAiStateDirty = preAiState != null
            ),
            preAiState = preAiState,
            idProvider = idProvider
        )
    }

    fun setAiInsightNote(note: String?): ReceiptEditor {
        return ReceiptEditor(
            state = state.copy(aiInsightNote = note?.trim()?.ifBlank { null }),
            preAiState = preAiState,
            idProvider = idProvider
        )
    }

    /**
     * Gemini onarım sonucunu uygular.
     * Kural: detectedTotalKurus asla sessizce ezilmez, korunur!
     * Kural: İlk AI uygulamasında preAiState snapshot'ı alınır.
     */
    fun applyAiCorrection(aiResult: AiCorrectionResult): ReceiptEditor {
        // Tekrarlanan AI uygulamalarında ilk orijinal durumu koru
        val originalSnapshot = preAiState ?: this.state
        val newMerchant = aiResult.merchantName ?: state.merchantName

        val newState = state.copy(
            items = aiResult.items,
            merchantName = newMerchant,
            // Mevcut tespit edilen toplam varsa korunur; OCR hiç okuyamadıysa (null) AI toplamı kullanılır
            detectedTotalKurus = state.detectedTotalKurus ?: aiResult.aiDetectedTotalKurus,
            canUndoAi = true,
            isPreAiStateDirty = false
        )

        return ReceiptEditor(
            state = newState,
            preAiState = originalSnapshot,
            idProvider = idProvider
        )
    }

    /**
     * AI tarafından uygulanan düzeltmeleri geri alır ve pre-AI durumuna döner.
     * Post-AI dönemde silinen kalemlerin pre-AI listeye çapraz eklenmesini önlemek için lastDeletedItem temizlenir.
     */
    fun undoAiCorrection(): ReceiptEditor {
        val snapshot = preAiState ?: return this

        val restoredState = snapshot.copy(
            lastDeletedItem = null,
            canUndoAi = false,
            isPreAiStateDirty = false
        )

        return ReceiptEditor(
            state = restoredState,
            preAiState = null,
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
            aiInsightNote = state.aiInsightNote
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
                    lastDeletedItem = null,
                    aiInsightNote = parsed.aiInsightNote
                ),
                idProvider = idProvider
            )
        }
    }
}
