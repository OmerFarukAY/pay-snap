package com.example.paysnap.domain.parser

import com.example.paysnap.domain.model.OcrBox
import com.example.paysnap.domain.model.OcrLine
import com.example.paysnap.domain.model.OcrResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptGeometryParserTest {

    @Test
    fun parse_twoColumnReceipt_clustersCorrectlyAndMatchesTotal() {
        // İki sütunlu fiş senaryosu:
        // Sol sütun (ürün isimleri): Y=100 (Lahmacun), Y=150 (Ayran), Y=250 (Toplam)
        // Sağ sütun (fiyatlar): Y=102 (*280,00), Y=148 (*40,00), Y=252 (*320,00)
        val lines = listOf(
            OcrLine("MEŞHUR KEBAPÇI", OcrBox(left = 100, top = 20, right = 400, bottom = 50)),
            OcrLine("2 AD LAHMACUN", OcrBox(left = 50, top = 100, right = 250, bottom = 130)),
            OcrLine("*280,00", OcrBox(left = 350, top = 102, right = 480, bottom = 132)),
            OcrLine("2x AYRAN", OcrBox(left = 50, top = 150, right = 200, bottom = 180)),
            OcrLine("*40,00", OcrBox(left = 350, top = 148, right = 480, bottom = 178)),
            OcrLine("KDV %10", OcrBox(left = 50, top = 200, right = 150, bottom = 220)),
            OcrLine("GENEL TOPLAM", OcrBox(left = 50, top = 250, right = 250, bottom = 285)),
            OcrLine("*320,00", OcrBox(left = 350, top = 252, right = 480, bottom = 287))
        )

        val ocrResult = OcrResult(
            fullText = "Dummy",
            blocks = emptyList(),
            lines = lines,
            imageWidth = 500,
            imageHeight = 1000
        )

        val parsed = ReceiptGeometryParser.parse(ocrResult)

        assertEquals("MEŞHUR KEBAPÇI", parsed.merchantName)
        assertEquals(2, parsed.items.size)

        // 1. Ürün: Lahmacun (2 adet, 280 TL = 28000 kuruş)
        assertEquals("LAHMACUN", parsed.items[0].name)
        assertEquals(2, parsed.items[0].quantity)
        assertEquals(28000L, parsed.items[0].totalPriceKurus)
        assertEquals(14000L, parsed.items[0].unitPriceKurus)

        // 2. Ürün: Ayran (2 adet, 40 TL = 4000 kuruş)
        assertEquals("AYRAN", parsed.items[1].name)
        assertEquals(2, parsed.items[1].quantity)
        assertEquals(4000L, parsed.items[1].totalPriceKurus)

        // Resmi toplam ve matematiksel sağlama kontrolü
        assertEquals(32000L, parsed.detectedTotalKurus)
        assertEquals(32000L, parsed.calculatedTotalKurus)
        assertTrue(parsed.isTotalMatched)
    }

    @Test
    fun parse_spacedTotalAndAraToplam_picksLowestTotal() {
        val lines = listOf(
            OcrLine("ARA TOPLAM 100,00", OcrBox(50, 100, 300, 130)),
            OcrLine("T O P L A M 150,00", OcrBox(50, 200, 300, 230))
        )

        val result = ReceiptGeometryParser.parse(
            OcrResult("", emptyList(), lines, 400, 600)
        )

        assertEquals(15000L, result.detectedTotalKurus)
    }

    @Test
    fun parse_blacklistWords_doesNotDropPosetOrNakitCorba() {
        val lines = listOf(
            OcrLine("POSET 0,25", OcrBox(50, 100, 300, 130)),
            OcrLine("NAKİT ÇORBA 80,00", OcrBox(50, 150, 300, 180)),
            OcrLine("TOPLAM 80,25", OcrBox(50, 250, 300, 280))
        )

        val result = ReceiptGeometryParser.parse(
            OcrResult("", emptyList(), lines, 400, 600)
        )

        assertEquals(2, result.items.size)
        assertTrue(result.items.any { it.name.contains("POSET") })
        assertTrue(result.items.any { it.name.contains("NAKİT ÇORBA") })
    }

    @Test
    fun parse_multiLineItem_mergesIntoSingleItem() {
        // Line 1: Sadece ürün adı (fiyat yok)
        // Line 2: Adet ve fiyat
        val lines = listOf(
            OcrLine("MERCIMEK CORBASI", OcrBox(50, 100, 300, 130)),
            OcrLine("1 ADET 75,00", OcrBox(50, 140, 300, 170)),
            OcrLine("TOPLAM 75,00", OcrBox(50, 220, 300, 250))
        )

        val result = ReceiptGeometryParser.parse(
            OcrResult("", emptyList(), lines, 400, 600)
        )

        assertEquals(1, result.items.size)
        assertEquals("MERCIMEK CORBASI", result.items[0].name)
        assertEquals(7500L, result.items[0].totalPriceKurus)
        assertTrue(result.items[0].confidenceWarning) // Multi-line birleştirme uyarısı
    }

    @Test
    fun parse_emptyOrGarbageInput_doesNotCrash() {
        val emptyResult = ReceiptGeometryParser.parse(
            OcrResult("", emptyList(), emptyList(), 0, 0)
        )
        assertTrue(emptyResult.items.isEmpty())
        assertFalse(emptyResult.isTotalMatched)
    }
}

