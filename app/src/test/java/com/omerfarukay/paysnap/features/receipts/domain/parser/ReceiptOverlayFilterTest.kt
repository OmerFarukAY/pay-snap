package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrLine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptOverlayFilterTest {

    @Test
    fun `selectHighlightBoxes returns only matched products and total excluding headers and kdv`() {
        val headerBox = OcrBox(10, 10, 200, 30)
        val milkBox = OcrBox(10, 50, 200, 70)
        val breadBox = OcrBox(10, 80, 200, 100)
        val kdvBox = OcrBox(10, 110, 200, 130)
        val totalBox = OcrBox(10, 140, 200, 165)
        val footerBox = OcrBox(10, 180, 200, 200)

        val ocrResult = OcrResult(
            fullText = "",
            blocks = emptyList(),
            lines = listOf(
                OcrLine("MIGROS TICARET A.S.", headerBox),
                OcrLine("SUT 1L 35,00", milkBox),
                OcrLine("EKMEK 15,00", breadBox),
                OcrLine("TOPKDV 4,50", kdvBox),
                OcrLine("TOPLAM 50,00", totalBox),
                OcrLine("TESEKKUR EDERIZ", footerBox),
            ),
            imageWidth = 300,
            imageHeight = 300,
        )

        val parsedReceipt = ParsedReceipt(
            merchantName = "MIGROS",
            receiptDate = null,
            items = listOf(
                ReceiptItem(name = "SÜT 1L", totalPriceKurus = 3500L),
                ReceiptItem(name = "EKMEK", totalPriceKurus = 1500L),
            ),
            detectedTotalKurus = 5000L,
        )

        val highlights = ReceiptOverlayFilter.selectHighlightBoxes(ocrResult, parsedReceipt)

        assertEquals(3, highlights.size)
        assertTrue(highlights.contains(HighlightedOcrBox(totalBox, OverlayBoxKind.TOTAL)))
        assertTrue(highlights.contains(HighlightedOcrBox(milkBox, OverlayBoxKind.PRODUCT)))
        assertTrue(highlights.contains(HighlightedOcrBox(breadBox, OverlayBoxKind.PRODUCT)))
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
