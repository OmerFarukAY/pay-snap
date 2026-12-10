package com.omerfarukay.paysnap.features.receipts

import com.omerfarukay.paysnap.features.receipts.data.local.ArchivedReceiptItem
import com.omerfarukay.paysnap.features.receipts.data.local.ArchivedReceiptRecord
import com.omerfarukay.paysnap.features.receipts.data.local.ReceiptArchiveMapper
import com.omerfarukay.paysnap.features.receipts.data.local.ScannedReceiptWithItems
import com.omerfarukay.paysnap.features.receipts.data.ocr.ReceiptOcrService
import com.omerfarukay.paysnap.features.receipts.domain.ai.AiResultParser
import com.omerfarukay.paysnap.features.receipts.domain.ai.model.AiCorrectionResult
import com.omerfarukay.paysnap.features.receipts.domain.editor.ReceiptEditor
import com.omerfarukay.paysnap.features.receipts.domain.editor.ReceiptEditorState
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrLine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrPoint
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import com.omerfarukay.paysnap.features.receipts.domain.parser.ReceiptGeometryParser
import com.omerfarukay.paysnap.features.receipts.domain.parser.ReceiptTextTokenizer
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ConfirmedReceiptSplitAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3ReceiptPipelineTest {

    // --- Y16 & O4: AiResultParser ---

    @Test
    fun aiResultParser_treatsJsonNullAsNullNotLiteralNullString() {
        val json = """
            {
              "merchantName": null,
              "detectedTotalText": null,
              "items": [
                {"name": null, "quantity": 1, "priceText": "10,00"},
                {"name": "Latte", "quantity": 1, "priceText": "85,00"}
              ]
            }
        """.trimIndent()

        val result = AiResultParser.parse(json).getOrThrow()
        assertNull(result.merchantName)
        assertNull(result.aiDetectedTotalKurus)
        assertEquals(1, result.items.size)
        assertEquals("Latte", result.items.first().name)
    }

    @Test
    fun aiResultParser_rejectsFractionalQuantityAndNegativeOrHugeDetectedTotal() {
        val json = """
            {
              "merchantName": "Bistro",
              "detectedTotalText": "-50,00",
              "items": [
                {"name": "Fractional Item", "quantity": 1.5, "priceText": "30,00"},
                {"name": "Valid Burger", "quantity": 2, "priceText": "200,00"}
              ]
            }
        """.trimIndent()

        val result = AiResultParser.parse(json).getOrThrow()
        assertNull(result.aiDetectedTotalKurus)
        assertEquals(1, result.items.size)
        assertEquals("Valid Burger", result.items.first().name)
        assertEquals(2, result.items.first().quantity)
    }

    // --- O1: ReceiptTextTokenizer & ReceiptGeometryParser ---

    @Test
    fun tokenizer_doesNotInflateTrailingOcrCurrencyMisreadsBy1000x() {
        assertEquals(5000L, ReceiptTextTokenizer.parsePriceKurus("50,00 I")?.kurus)
        assertEquals(5000L, ReceiptTextTokenizer.parsePriceKurus("50,00 S")?.kurus)
        assertEquals(1250L, ReceiptTextTokenizer.parsePriceKurus("$12.50")?.kurus)
        assertEquals(890L, ReceiptTextTokenizer.parsePriceKurus("€8,90")?.kurus)
    }

    @Test
    fun tokenizer_recognizesInternationalTotalAndSubtotalsAndProtectsTelKadayif() {
        assertFalse(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("TEL KADAYIF"))
        assertTrue(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("TEL: 0212 555 1234"))
        assertTrue(ReceiptTextTokenizer.isTotalLine("TOTAL $24.50"))
        assertTrue(ReceiptTextTokenizer.isTotalLine("GRAND TOTAL 99.00"))
        assertFalse(ReceiptTextTokenizer.isTotalLine("SUBTOTAL $20.00"))
        assertFalse(ReceiptTextTokenizer.isTotalLine("TOTAL TAX $2.00"))
    }

    @Test
    fun geometryParser_preservesItemNameAfterMultiplicationPriceAndMultilineQty() {
        val ocr = OcrResult(
            fullText = "",
            blocks = emptyList(),
            lines = listOf(
                OcrLine(text = "TEST RESTORAN", box = OcrBox(200, 30, 500, 60)),
                OcrLine(text = "2 x 140,00 = 280,00 KEBAP", box = OcrBox(20, 100, 600, 130)),
                OcrLine(text = "2 AD LAHMACUN", box = OcrBox(20, 160, 400, 190)),
                OcrLine(text = "160,00", box = OcrBox(480, 210, 600, 240)),
                OcrLine(text = "TEL KADAYIF 120,00", box = OcrBox(20, 280, 600, 310)),
                OcrLine(text = "TOTAL $560.00", box = OcrBox(20, 350, 600, 380)),
            ),
            imageWidth = 700,
            imageHeight = 500,
        )

        val parsed = ReceiptGeometryParser.parse(ocr)
        assertEquals(56000L, parsed.detectedTotalKurus)
        val kebap = parsed.items.firstOrNull { it.name.contains("KEBAP", ignoreCase = true) }
        assertNotNull(kebap)
        assertEquals(2, kebap!!.quantity)
        assertEquals(28000L, kebap.totalPriceKurus)

        val lahmacun = parsed.items.firstOrNull { it.name.contains("LAHMACUN", ignoreCase = true) }
        assertNotNull(lahmacun)
        assertEquals(2, lahmacun!!.quantity)
        assertEquals(16000L, lahmacun.totalPriceKurus)

        val kadayif = parsed.items.firstOrNull { it.name.contains("KADAYIF", ignoreCase = true) }
        assertNotNull(kadayif)
        assertEquals(12000L, kadayif!!.totalPriceKurus)
    }

    // --- O2: Deskew + Downscale Inverse Coordinate Mapping ---

    @Test
    fun mapDeskewedOcrBackToNaturalSpace_compensatesDownscaleFactor() {
        // Natural 2000x4000, downscaled 0.5x to 1000x2000 with 0 skew
        val deskewed = OcrResult(
            fullText = "ITEM",
            blocks = emptyList(),
            lines = listOf(
                OcrLine(
                    text = "ITEM",
                    box = OcrBox(100, 200, 300, 400),
                    cornerPoints = listOf(
                        OcrPoint(100, 200),
                        OcrPoint(300, 200),
                        OcrPoint(300, 400),
                        OcrPoint(100, 400),
                    ),
                )
            ),
            imageWidth = 1000,
            imageHeight = 2000,
        )

        val mapped = ReceiptOcrService.mapDeskewedOcrBackToNaturalSpace(
            deskewedOcr = deskewed,
            appliedDeskewDegrees = 0f,
            naturalWidth = 2000,
            naturalHeight = 4000,
            originalSkewDegrees = 0f,
        )

        val box = mapped.lines.first().box!!
        assertEquals(200, box.left)
        assertEquals(400, box.top)
        assertEquals(600, box.right)
        assertEquals(800, box.bottom)
    }

    // --- O6 & Y18: ReceiptEditor Undo Isolation & Split Contract ---

    @Test
    fun receiptEditor_undoAiClearsPostAiLastDeletedItem() {
        val preItem = ReceiptItem(id = "pre-1", name = "Tea", quantity = 1, totalPriceKurus = 2500L)
        val aiItem1 = ReceiptItem(id = "ai-1", name = "Coffee", quantity = 1, totalPriceKurus = 9000L)
        val aiItem2 = ReceiptItem(id = "ai-2", name = "Cake", quantity = 1, totalPriceKurus = 12000L)

        var editor = ReceiptEditor(ReceiptEditorState(items = listOf(preItem)))
        editor = editor.applyAiCorrection(AiCorrectionResult(merchantName = "Cafe", items = listOf(aiItem1, aiItem2), aiDetectedTotalKurus = 21000L))
        editor = editor.deleteItem("ai-2")
        assertNotNull(editor.state.lastDeletedItem)

        editor = editor.undoAiCorrection()
        assertNull(editor.state.lastDeletedItem)
        // Calling undoDelete must NOT re-insert post-AI item into pre-AI list
        val afterUndoDelete = editor.undoDelete()
        assertEquals(listOf(preItem), afterUndoDelete.state.items)
    }

    @Test
    fun receiptEditor_capsLongNameTo160CharsForSplitContract() {
        val longName = "A".repeat(220)
        val editor = ReceiptEditor(ReceiptEditorState()).addItem(longName, 1, 5000L)
        val confirmed = editor.toConfirmedReceipt()
        assertEquals(160, confirmed.items.first().name.length)
        // Must not throw IllegalArgumentException in ConfirmedReceiptSplitAdapter
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(confirmed)
        assertEquals(5000L, snapshot.totalKurus)
    }

    // --- O5: Room Archive Mapper Idempotent IDs & Delimiter Sanitization ---

    @Test
    fun receiptArchiveMapper_doesNotGrowItemIdRecursivelyAndSanitizesDelimiter() {
        val record = ArchivedReceiptRecord(
            expenseId = "exp-42",
            groupId = "grp-1",
            merchantName = "Market",
            currencyCode = "TRY",
            grossTotalMinor = 5000L,
            discountMinor = 0L,
            discountLabel = null,
            adjustmentMinor = 0L,
            adjustmentLabel = null,
            finalTotalMinor = 5000L,
            detectedTotalMinor = 5000L,
            imagePath = null,
            aiInsightNote = null,
            createdAtEpochMs = 1000L,
            items = listOf(
                ArchivedReceiptItem(
                    id = "item1",
                    name = "Bread",
                    quantity = 1,
                    totalMinor = 5000L,
                    assignedMemberIds = listOf("u1", "u2"),
                    assignedMemberNames = listOf("Ali\u001FVeli", "Ayse"),
                )
            ),
        )

        val (h1, items1) = ReceiptArchiveMapper.toEntities(record)
        val roundTrip = ReceiptArchiveMapper.toDomain(ScannedReceiptWithItems(h1, items1))
        val (_, items2) = ReceiptArchiveMapper.toEntities(roundTrip)

        assertEquals(items1.first().id, items2.first().id)
        assertEquals(listOf("Ali Veli", "Ayse"), roundTrip.items.first().assignedMemberNames)
    }
}
