package com.omerfarukay.paysnap.features.receipts.domain.editor

import com.omerfarukay.paysnap.features.receipts.domain.ai.model.AiCorrectionResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptEditorAiTest {

    @Test
    fun applyAiCorrection_preservesOriginalDetectedTotalUnconditionally() {
        val originalItems = listOf(
            ReceiptItem(id = "1", name = "Çorba", quantity = 1, totalPriceKurus = 5000L)
        )
        val initialEditor = ReceiptEditor(
            ReceiptEditorState(
                items = originalItems,
                merchantName = "Eski Lokanta",
                detectedTotalKurus = 20000L // Fişte yazan resmi toplam
            )
        )

        val aiResult = AiCorrectionResult(
            merchantName = "Yeni Lokanta",
            items = listOf(
                ReceiptItem(id = "ai-1", name = "Mercimek Çorbası", quantity = 1, totalPriceKurus = 6000L),
                ReceiptItem(id = "ai-2", name = "Pide", quantity = 2, totalPriceKurus = 14000L)
            ),
            aiDetectedTotalKurus = 20000L
        )

        val updatedEditor = initialEditor.applyAiCorrection(aiResult)

        // AI kalemleri uygulandı
        assertEquals(2, updatedEditor.state.items.size)
        assertEquals("Yeni Lokanta", updatedEditor.state.merchantName)

        // Kural: detectedTotalKurus ASLA sessizce ezilmez, orijinal haliyle korunur!
        assertEquals(20000L, updatedEditor.state.detectedTotalKurus)
        assertTrue(updatedEditor.state.canUndoAi)
        assertFalse(updatedEditor.state.isPreAiStateDirty)
    }

    @Test
    fun undoAiCorrection_restoresPreAiStateCompletely() {
        val originalItems = listOf(
            ReceiptItem(id = "1", name = "Orijinal Kalem", quantity = 1, totalPriceKurus = 10000L)
        )
        val initialEditor = ReceiptEditor(
            ReceiptEditorState(
                items = originalItems,
                merchantName = "Orijinal Mekan",
                detectedTotalKurus = 10000L
            )
        )

        val aiResult = AiCorrectionResult(
            merchantName = "AI Mekan",
            items = listOf(ReceiptItem(id = "ai-1", name = "AI Kalem", quantity = 1, totalPriceKurus = 12000L)),
            aiDetectedTotalKurus = 12000L
        )

        val withAi = initialEditor.applyAiCorrection(aiResult)
        assertEquals(1, withAi.state.items.size)
        assertEquals("AI Kalem", withAi.state.items[0].name)

        val undone = withAi.undoAiCorrection()
        assertEquals(1, undone.state.items.size)
        assertEquals("Orijinal Kalem", undone.state.items[0].name)
        assertEquals("Orijinal Mekan", undone.state.merchantName)
        assertFalse(undone.state.canUndoAi)
    }

    @Test
    fun independentUndo_applyAiThenDeleteItem_bothUndosWorkIndependently() {
        val originalItems = listOf(
            ReceiptItem(id = "orig-1", name = "Orijinal Çorba", quantity = 1, totalPriceKurus = 5000L)
        )
        val editor = ReceiptEditor(ReceiptEditorState(items = originalItems))

        val aiResult = AiCorrectionResult(
            items = listOf(
                ReceiptItem(id = "ai-1", name = "Kebap", quantity = 1, totalPriceKurus = 20000L),
                ReceiptItem(id = "ai-2", name = "Ayran", quantity = 1, totalPriceKurus = 3000L)
            )
        )

        // 1. AI Uygula
        val afterAi = editor.applyAiCorrection(aiResult)
        assertEquals(2, afterAi.state.items.size)
        assertTrue(afterAi.state.canUndoAi)

        // 2. Kullanıcı Ayran'ı sildi
        val afterDelete = afterAi.deleteItem("ai-2")
        assertEquals(1, afterDelete.state.items.size)
        assertEquals("Kebap", afterDelete.state.items[0].name)
        assertTrue(afterDelete.state.isPreAiStateDirty) // El ile değişiklik yapıldı!

        // 3. undoDelete() yalnızca Ayran'ı geri getirmeli
        val restoredItem = afterDelete.undoDelete()
        assertEquals(2, restoredItem.state.items.size)
        assertTrue(restoredItem.state.items.any { it.name == "Ayran" })

        // 4. undoAiCorrection() pre-AI orijinal durumunu geri getirmeli
        val restoredAi = restoredItem.undoAiCorrection()
        assertEquals(1, restoredAi.state.items.size)
        assertEquals("Orijinal Çorba", restoredAi.state.items[0].name)
        assertFalse(restoredAi.state.canUndoAi)
    }

    @Test
    fun manualEditsAfterAi_setsIsPreAiStateDirty() {
        val editor = ReceiptEditor(ReceiptEditorState(items = listOf(ReceiptItem(id = "1", name = "Test", totalPriceKurus = 100L))))
        val aiResult = AiCorrectionResult(
            items = listOf(ReceiptItem(id = "ai-1", name = "AI 1", totalPriceKurus = 500L))
        )

        val afterAi = editor.applyAiCorrection(aiResult)
        assertFalse(afterAi.state.isPreAiStateDirty)

        // updateItem
        val afterUpdate = afterAi.updateItem(afterAi.state.items[0].copy(name = "Manuel Değişim"))
        assertTrue(afterUpdate.state.isPreAiStateDirty)

        // addItem
        val afterAdd = afterAi.addItem("Yeni Ürün", 1, 300L)
        assertTrue(afterAdd.state.isPreAiStateDirty)
    }

    @Test
    fun repeatedAiApplications_preservesOriginalPreAiState() {
        val originalItems = listOf(ReceiptItem(id = "orig", name = "En Baştaki Ürün", totalPriceKurus = 1000L))
        val editor = ReceiptEditor(ReceiptEditorState(items = originalItems))

        val aiResult1 = AiCorrectionResult(items = listOf(ReceiptItem(id = "ai-1", name = "AI 1", totalPriceKurus = 2000L)))
        val aiResult2 = AiCorrectionResult(items = listOf(ReceiptItem(id = "ai-2", name = "AI 2", totalPriceKurus = 3000L)))

        val afterAi1 = editor.applyAiCorrection(aiResult1)
        val afterAi2 = afterAi1.applyAiCorrection(aiResult2)

        assertEquals("AI 2", afterAi2.state.items[0].name)

        // Geri alınınca ilk orijinal duruma dönmeli
        val reverted = afterAi2.undoAiCorrection()
        assertEquals("En Baştaki Ürün", reverted.state.items[0].name)
    }

    @Test
    fun applyAiCorrection_migrosFallback_adoptsTotalWhenNullAndPreservesWhenPresent() {
        val migrosAiItems = listOf(
            ReceiptItem(id = "ai-1", name = "CALVE IKILI SET", quantity = 1, totalPriceKurus = 14995L, confidenceWarning = false),
            ReceiptItem(id = "ai-2", name = "DUDOMI KORILI NOODLE", quantity = 1, totalPriceKurus = 8450L, confidenceWarning = false),
            ReceiptItem(id = "ai-3", name = "% 30 % INDIRIM", quantity = 1, totalPriceKurus = -2535L, confidenceWarning = false),
            ReceiptItem(id = "ai-4", name = "MIGROS PLASTIK POSET", quantity = 1, totalPriceKurus = 100L, confidenceWarning = false),
            ReceiptItem(id = "ai-5", name = "PARLIAMENT MIDNIGHT", quantity = 1, totalPriceKurus = 12500L, confidenceWarning = false)
        )
        val aiResult = AiCorrectionResult(
            merchantName = "MIGROS TICARET A.Ş.",
            items = migrosAiItems,
            aiDetectedTotalKurus = 33510L
        )

        // Durum 1: OCR toplamı okuyamadıysa (null) AI toplamı (33510L) benimsenir
        val editorNullTotal = ReceiptEditor(ReceiptEditorState(detectedTotalKurus = null))
            .applyAiCorrection(aiResult)
        assertEquals(33510L, editorNullTotal.state.detectedTotalKurus)
        assertEquals(33510L, editorNullTotal.state.calculatedTotalKurus)
        assertTrue(editorNullTotal.state.isTotalMatched)
        assertTrue(editorNullTotal.state.items.none { it.confidenceWarning })

        // Durum 2: OCR toplamı zaten 33510L okuduysa korunur ve eşleşir
        val editorWithTotal = ReceiptEditor(ReceiptEditorState(detectedTotalKurus = 33510L))
            .applyAiCorrection(aiResult)
        assertEquals(33510L, editorWithTotal.state.detectedTotalKurus)
        assertEquals(33510L, editorWithTotal.state.calculatedTotalKurus)
        assertTrue(editorWithTotal.state.isTotalMatched)
        assertTrue(editorWithTotal.state.items.none { it.confidenceWarning })
    }
}

