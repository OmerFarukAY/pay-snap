package com.omerfarukay.paysnap.features.receipts.domain.editor

import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptEditorTest {

    private val sampleItem1 = ReceiptItem(
        id = "item-1",
        name = "Lahmacun",
        quantity = 2,
        totalPriceKurus = 28000L,
        confidenceWarning = true
    )

    private val sampleItem2 = ReceiptItem(
        id = "item-2",
        name = "Ayran",
        quantity = 1,
        totalPriceKurus = 2000L,
        confidenceWarning = false
    )

    @Test
    fun updateItem_preservesIdAndClampsQuantityAndClearsWarning() {
        var editor = ReceiptEditor(
            ReceiptEditorState(items = listOf(sampleItem1, sampleItem2))
        )

        val updated = sampleItem1.copy(
            name = "Acılı Lahmacun",
            quantity = 150, // 99'a kırpılmalı
            totalPriceKurus = 30000L
        )

        editor = editor.updateItem(updated)

        val item = editor.state.items.first { it.id == "item-1" }
        assertEquals("Acılı Lahmacun", item.name)
        assertEquals(99, item.quantity)
        assertEquals(30000L, item.totalPriceKurus)
        assertFalse(item.confidenceWarning) // Düzenleme yapıldığı için uyarı temizlenmeli
    }

    @Test
    fun deleteItem_andUndoDelete_restoresItemAtOriginalPosition() {
        val editor = ReceiptEditor(
            ReceiptEditorState(items = listOf(sampleItem1, sampleItem2))
        )

        // 1. item silinir
        val afterDelete = editor.deleteItem("item-1")
        assertEquals(1, afterDelete.state.items.size)
        assertEquals("item-2", afterDelete.state.items[0].id)
        assertNotNull(afterDelete.state.lastDeletedItem)

        // Geri al
        val afterUndo = afterDelete.undoDelete()
        assertEquals(2, afterUndo.state.items.size)
        assertEquals("item-1", afterUndo.state.items[0].id)
        assertEquals("item-2", afterUndo.state.items[1].id)
        assertNull(afterUndo.state.lastDeletedItem)
    }

    @Test
    fun addItem_usesInjectedIdProviderAndAppendsToEnd() {
        val editor = ReceiptEditor(
            state = ReceiptEditorState(items = listOf(sampleItem1)),
            idProvider = { "custom-id-999" }
        )

        val updated = editor.addItem(name = "Künefe", quantity = 1, priceKurus = 12000L)

        assertEquals(2, updated.state.items.size)
        val newItem = updated.state.items[1]
        assertEquals("custom-id-999", newItem.id)
        assertEquals("Künefe", newItem.name)
        assertEquals(12000L, newItem.totalPriceKurus)
    }

    @Test
    fun calculatedTotalAndIsTotalMatched_updatesLive() {
        var editor = ReceiptEditor.fromParsedReceipt(
            ParsedReceipt(
                items = listOf(sampleItem1, sampleItem2),
                detectedTotalKurus = 30000L // 280 + 20 = 300 TL
            )
        )

        // Başlangıçta eşleşmeli
        assertEquals(30000L, editor.state.calculatedTotalKurus)
        assertTrue(editor.state.isTotalMatched)
        assertEquals(0L, editor.state.differenceKurus)

        // Ayran fiyatı 30 TL'ye (3000 kuruş) çıkar
        editor = editor.updateItem(sampleItem2.copy(totalPriceKurus = 3000L))

        assertEquals(31000L, editor.state.calculatedTotalKurus)
        assertFalse(editor.state.isTotalMatched)
        assertEquals(1000L, editor.state.differenceKurus) // +10.00 TL fark
        assertEquals("+10.00 ₺", editor.state.formattedDifference)

        // Resmi toplamı 310 TL'ye güncelle
        editor = editor.setDetectedTotal(31000L)
        assertTrue(editor.state.isTotalMatched)
    }

    @Test
    fun toConfirmedReceipt_mapsCorrectlyForDeveloperB() {
        val editor = ReceiptEditor.fromParsedReceipt(
            ParsedReceipt(
                merchantName = "Gaziantep Kebapçısı",
                items = listOf(sampleItem1),
                detectedTotalKurus = 28000L
            )
        )

        val confirmed = editor.toConfirmedReceipt()

        assertEquals("Gaziantep Kebapçısı", confirmed.merchantName)
        assertEquals(1, confirmed.items.size)
        assertEquals(28000L, confirmed.calculatedTotalKurus)
        assertEquals(28000L, confirmed.detectedTotalKurus)
        assertTrue(confirmed.isTotalMatched)
        assertNull(confirmed.aiInsightNote)
    }

    @Test
    fun priceInputValidator_validAndInvalidCases() {
        // Geçerli formatlar
        val v1 = PriceInputValidator.validate("140,50")
        assertTrue(v1.isValid)
        assertEquals(14050L, v1.kurus)

        val v2 = PriceInputValidator.validate("280")
        assertTrue(v2.isValid)
        assertEquals(28000L, v2.kurus)

        val v3 = PriceInputValidator.validate("-15,00")
        assertTrue(v3.isValid)
        assertEquals(-1500L, v3.kurus)

        // Invalid formats
        val invalid1 = PriceInputValidator.validate("")
        assertFalse(invalid1.isValid)
        assertEquals(PriceValidationError.EMPTY, invalid1.error)

        val invalid2 = PriceInputValidator.validate("abc")
        assertFalse(invalid2.isValid)
        assertEquals(PriceValidationError.INVALID_FORMAT, invalid2.error)

        val invalid3 = PriceInputValidator.validate("-10", allowNegative = false)
        assertFalse(invalid3.isValid)
        assertEquals(PriceValidationError.NEGATIVE_NOT_ALLOWED, invalid3.error)

        val invalid4 = PriceInputValidator.validate("9999999999")
        assertFalse(invalid4.isValid)
        assertEquals(PriceValidationError.INVALID_FORMAT, invalid4.error)

        val invalid5 = PriceInputValidator.validate("100000000.01")
        assertFalse(invalid5.isValid)
        assertEquals(PriceValidationError.EXCEEDS_MAX, invalid5.error)
    }
}
