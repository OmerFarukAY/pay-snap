package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrLine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptParsingFixturesTest {
    @Test fun turkishGrouped() = price("1.250,50 TL", 125050L)
    @Test fun turkishSymbol() = price("1.250,50 ₺", 125050L)
    @Test fun turkishPlain() = price("1250,50", 125050L)
    @Test fun englishGrouped() = price("\$1,250.50", 125050L)
    @Test fun exactZero() = price("0,00", 0L)
    @Test fun oneDecimal() = price("35,9", 3590L)
    @Test fun leadingDecimal() = price(",50", 50L)
    @Test fun negativeCoupon() = price("*-5,00", -500L)
    @Test fun trailingMinus() = price("5,00- TL", -500L)
    @Test fun integers() = price("280", 28000L)
    @Test fun groupedInteger() = price("1.250", 125000L)
    @Test fun ocrO() = price("1O,50", 1050L)
    @Test fun ocrI() = price("I2,50", 1250L)
    @Test fun ocrS() = price("S2,50", 5250L)
    @Test fun ocrB() = price("B2,50", 8250L)
    @Test fun ambiguousUngrouped() = price("1234,567", null)
    @Test fun ambiguousMalformed() = price("1,,25", null)
    @Test fun malformedThousands() = price("1,25,50", null)
    @Test fun malformedMix() = price("12.34,50", null)
    @Test fun trailingSeparator() = price("12,", null)
    @Test fun empty() = price(" ", null)
    @Test fun alphabetic() = price("SOS", null)
    @Test fun code() = price("AB12", null)
    @Test fun longMax() = price("92233720368547758,07", 9223372036854775807L)
    @Test fun overflows() = price("92233720368547758,08", null)

    @Test fun freeReceipt() = check(listOf("POŞET 0,00", "TOPLAM 0,00"), listOf(0L), 0L)
    @Test fun marketReceipt() = check(listOf("EKMEK 12,50", "SÜT 35,90", "TOPLAM 48,40"), listOf(1250L, 3590L), 4840)
    @Test fun restaurantReceipt() = check(listOf("2 AD LAHMACUN 70,00", "AYRAN 15,00", "TOPLAM 85,00"), listOf(7000L, 1500L), 8500)
    @Test fun cafeReceipt() = check(listOf("KAHVE 75,00", "SÜT 15,00", "GENEL TOPLAM 90,00"), listOf(7500L, 1500L), 9000)
    @Test fun fuelRow() = check(listOf("MOTORİN 1.250,50", "ÖDENECEK TUTAR 1.250,50"), listOf(125050L), 125050)
    @Test fun longShoppingReceipt() = check(List(65) { "ÜRÜN EKMEK 12,50" } + "TOPLAM 812,50", List(65) { 1250L }, 81250)
    @Test fun productLevelDiscount() = check(listOf("EKMEK 10,00", "ÜRÜN İNDİRİMİ -2,00", "TOPLAM 8,00"), listOf(1000L, -200L), 800)
    @Test fun vatAndPaymentAreNotProducts() = check(listOf("EKMEK 10,00", "TOPKDV 0,91", "TOPLAM 10,00", "KREDİ KARTI 10,00", "PARA ÜSTÜ 0,00"), listOf(1000L), 1000)
    @Test fun priceSuffixIsNotItemCount() = check(listOf("EKMEK 10,00", "TOPLAM ADET 1", "TOPLAM 10,00"), listOf(1000L), 1000)
    @Test fun validQuantityDoesNotMultiplyPrintedTotal() {
        val receipt = parse(listOf("3 ADET EKMEK 1,00", "TOPLAM 1,00"))
        assertEquals(3, receipt.items.single().quantity)
        assertEquals(100L, receipt.items.single().totalPriceKurus)
    }
    @Test fun weightKeepsDescriptionAndPrintedTotal() {
        val receipt = parse(listOf("0,750 KG X 120,00 ELMA 90,00", "TOPLAM 90,00"))
        assertEquals(1, receipt.items.single().quantity)
        assertEquals(9000L, receipt.items.single().totalPriceKurus)
        assertTrue(receipt.items.single().name.contains("ELMA"))
    }
    @Test fun printedMismatchIsPreserved() = check(listOf("EKMEK 10,00", "TOPLAM 15,00"), listOf(1000L), 1500, false)
    @Test fun sameProductsOnDifferentRowsArePreserved() = check(listOf("EKMEK 10,00", "EKMEK 10,00", "TOPLAM 20,00"), listOf(1000L, 1000L), 2000)
    @Test fun continuationWithPriceOnly() = check(listOf("TAM BUĞDAY EKMEK", "12,50", "TOPLAM 12,50"), listOf(1250L), 1250)
    @Test fun unknownPriceIsNotInvented() = check(listOf("EKMEK ???", "TOPLAM 12,50"), emptyList(), 1250, false)
    @Test fun fullReceiptDiscountIsNotASecondItem() {
        val receipt = parse(listOf("EKMEK 10,00", "ARA TOPLAM 10,00", "TOPLAM İNDİRİM 2,00", "TOPLAM 8,00"))
        assertEquals(listOf(1000L), receipt.items.filter { it.totalPriceKurus >= 0 }.map { it.totalPriceKurus })
        assertEquals(listOf(-200L), receipt.items.filter { it.totalPriceKurus < 0 }.map { it.totalPriceKurus })
        assertEquals(800L, receipt.detectedTotalKurus)
        assertEquals(800L, receipt.calculatedTotalKurus)
        assertTrue(receipt.isTotalMatched)
    }

    private fun price(raw: String, expected: Long?) {
        assertEquals(expected, ReceiptTextTokenizer.parsePriceKurus(raw)?.kurus)
    }

    private fun check(rows: List<String>, prices: List<Long>, total: Long?, matched: Boolean = true) {
        val receipt = parse(rows)
        assertEquals(prices, receipt.items.map { it.totalPriceKurus })
        assertEquals(total, receipt.detectedTotalKurus)
        assertEquals(matched, receipt.isTotalMatched)
    }

    private fun parse(rows: List<String>): ParsedReceipt {
        val lines = (listOf("DENK TEST MARKET") + rows).mapIndexed { index, row ->
            val top = 20 + index * 35
            OcrLine(row, OcrBox(left = 20, top = top, right = 480, bottom = top + 22))
        }
        return ReceiptGeometryParser.parse(
            OcrResult(rows.joinToString("\n"), emptyList(), lines, 500, lines.size * 35 + 50),
        )
    }
}
