package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrElement
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrLine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptPrintedRelationshipsTest {
    @Test
    fun connectsPrintedIntegerQuantityWithoutCountingUnitPriceAsAnotherProduct() {
        val parsed = parse(
            "URUN" to "TUTAR",
            "2,000Adt X 47,50" to "",
            "MAKARNA" to "*95,00",
            "TOPLAM" to "*95,00",
        )

        val item = parsed.items.single()
        assertEquals("MAKARNA", item.name)
        assertEquals(2, item.quantity)
        assertEquals(9_500L, item.totalPriceKurus)
        assertTrue(parsed.isTotalMatched)
    }

    @Test
    fun reviewsDisagreementWithPrintedUnitPriceWithoutChangingProductQuantity() {
        val parsed = parse(
            "URUN" to "TUTAR",
            "2,000Adt X 47,50" to "",
            "MAKARNA" to "*96,00",
            "TOPLAM" to "*96,00",
        )

        val item = parsed.items.single { it.name == "MAKARNA" }
        assertEquals(1, item.quantity)
        assertEquals(9_600L, item.totalPriceKurus)
        assertTrue(item.confidenceWarning)
    }

    @Test
    fun keepsEqualPricedRowsSeparateWhenOnlyOneHasPrintedQuantity() {
        val parsed = parse(
            "URUN" to "TUTAR",
            "2 ADET x 47,50" to "",
            "MAKARNA" to "*95,00",
            "MAKARNA" to "*95,00",
            "TOPLAM" to "*190,00",
        )

        assertEquals(listOf(2, 1), parsed.items.map { it.quantity })
        assertEquals(listOf(9_500L, 9_500L), parsed.items.map { it.totalPriceKurus })
        assertTrue(parsed.isTotalMatched)
    }

    @Test
    fun recognizesSignedItemDiscountFromNamedSectionWithoutInventingNewAmount() {
        val parsed = parse(
            "URUN" to "TUTAR",
            "KAHVE" to "*75,00",
            "ARA TOP." to "*75,00",
            "Ürün İndirimleri:" to "",
            "KAHVE" to "*15,00-D",
            "TOPLAM" to "*60,00",
        )

        assertEquals(listOf(7_500L, -1_500L), parsed.items.map { it.totalPriceKurus })
        assertTrue(parsed.isTotalMatched)
        assertTrue(parsed.requiresOcrReview)
    }

    @Test
    fun reviewsAnUnboundDiscountWithoutUsingGrandTotalDifference() {
        val parsed = parse(
            "URUN" to "TUTAR",
            "KAHVE" to "*75,00",
            "ARA TOP" to "*75,00",
            "Ürün İndirimleri:" to "",
            "BİLİNMEYEN" to "*15,00-D",
            "TOPLAM" to "*60,00",
        )

        assertEquals(listOf(7_500L), parsed.items.map { it.totalPriceKurus })
        assertFalse(parsed.isTotalMatched)
        assertTrue(parsed.requiresOcrReview)
    }

    private fun parse(vararg rows: Pair<String, String>) = ReceiptGeometryParser.parse(
        OcrResult(
            fullText = rows.joinToString("\n") { (left, right) -> "$left $right".trimEnd() },
            blocks = emptyList(),
            lines = rows.flatMapIndexed { index, (left, right) ->
                val y = 40 + index * 21
                listOfNotNull(
                    line(left, 30, y),
                    right.takeIf(String::isNotEmpty)?.let { line(it, 290, y) },
                )
            },
            imageWidth = 400,
            imageHeight = 300,
        ),
    )

    private fun line(text: String, x: Int, y: Int): OcrLine {
        var left = x
        val elements = text.split(" ").map { token ->
            OcrElement(token, OcrBox(left, y, left + token.length * 7, y + 15)).also {
                left += token.length * 7 + 6
            }
        }
        return OcrLine(text, OcrBox(x, y, left, y + 15), elements = elements)
    }
}
