package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrLine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptOverlayFilterTest {

    @Test
    fun `selectHighlightBoxes highlights multi-column names and prices including thousands and duplicate prices`() {
        val cheeseName = OcrBox(40, 60, 320, 90)
        val cheeseKdv = OcrBox(520, 60, 580, 90)
        val cheesePrice = OcrBox(700, 60, 920, 90)

        val truffleName = OcrBox(40, 110, 220, 140)
        val trufflePrice = OcrBox(520, 110, 920, 140) // "$10 *615,00"

        val sorrelName = OcrBox(40, 160, 200, 190)
        val sorrelKdv = OcrBox(520, 160, 580, 190) // "%10"
        val sorrelPrice = OcrBox(700, 160, 920, 190) // "*615,00"

        val totalLabel = OcrBox(40, 240, 220, 275)
        val totalPrice = OcrBox(680, 240, 920, 275)

        val ocrResult = OcrResult(
            fullText = "",
            blocks = emptyList(),
            lines = listOf(
                OcrLine("Cheeseburger", cheeseName),
                OcrLine("%10", cheeseKdv),
                OcrLine("*1.160,00", cheesePrice),
                OcrLine("Iruffle", truffleName),
                OcrLine("$10 *615,00", trufflePrice),
                OcrLine("Sorrel", sorrelName),
                OcrLine("%10", sorrelKdv),
                OcrLine("*615,00", sorrelPrice),
                OcrLine("TOPLAM", totalLabel),
                OcrLine("*3.135,00", totalPrice),
            ),
            imageWidth = 1000,
            imageHeight = 320,
        )

        val parsedReceipt = ParsedReceipt(
            merchantName = null,
            receiptDate = null,
            items = listOf(
                ReceiptItem(name = "Cheeseburger", totalPriceKurus = 116000L),
                ReceiptItem(name = "Truffle", totalPriceKurus = 61500L),
                ReceiptItem(name = "Sorrel", totalPriceKurus = 61500L),
            ),
            detectedTotalKurus = 313500L,
        )

        val highlights = ReceiptOverlayFilter.selectHighlightBoxes(ocrResult, parsedReceipt)

        assertTrue(highlights.contains(HighlightedOcrBox(totalLabel, OverlayBoxKind.TOTAL)))
        assertTrue(highlights.contains(HighlightedOcrBox(totalPrice, OverlayBoxKind.TOTAL)))
        assertTrue(highlights.contains(HighlightedOcrBox(cheeseName, OverlayBoxKind.PRODUCT)))
        assertTrue(highlights.contains(HighlightedOcrBox(cheesePrice, OverlayBoxKind.PRODUCT)))
        assertTrue(highlights.contains(HighlightedOcrBox(truffleName, OverlayBoxKind.PRODUCT)))
        assertTrue(highlights.contains(HighlightedOcrBox(trufflePrice, OverlayBoxKind.PRODUCT)))
        assertTrue(highlights.contains(HighlightedOcrBox(sorrelName, OverlayBoxKind.PRODUCT)))
        assertTrue(highlights.contains(HighlightedOcrBox(sorrelPrice, OverlayBoxKind.PRODUCT)))
        assertFalse(highlights.any { it.box == cheeseKdv || it.box == sorrelKdv })
        assertEquals(8, highlights.size)
    }

    @Test
    fun `selectHighlightBoxes returns empty list when parsedReceipt is null`() {
        val ocrResult = OcrResult(
            fullText = "",
            blocks = emptyList(),
            lines = listOf(OcrLine("SUT 35,00", OcrBox(0, 0, 100, 20))),
            imageWidth = 200,
            imageHeight = 200,
        )

        assertTrue(ReceiptOverlayFilter.selectHighlightBoxes(ocrResult, null).isEmpty())
    }
}
