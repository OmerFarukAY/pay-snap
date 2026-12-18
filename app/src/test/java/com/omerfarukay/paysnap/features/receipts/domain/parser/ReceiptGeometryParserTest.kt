package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrElement
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrLine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrPoint
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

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

    @Test
    fun parse_migrosFullReceipt_withDiscountAndPosFooter_extractsExact5ItemsAndTotal() {
        val rows = listOf(
            "MIGROS TICARET A.Ş.",
            "E-ARŞIV FATURA",
            "TARIH : 25/11/26 SAAT : 13:20",
            "Fatura/İrsaliye Seri Sıra No: 17620041180261125",
            "CALVE IKILI SET X1 *149,95",
            "DUDOMI KORILI NOODLE X1 *84,50",
            "% 30 % INDIRIM X1 *-25,35",
            "MIGROS PLASTIK POSET %20 *1,00",
            "PARLIAMENT MIDNIGHT %0 *125,00",
            "ARA TOPLAM *335,10",
            "TOPKDV *2,24",
            "TOPLAM *335,10",
            "ISLETME NO: 192707404",
            "KASÍYER : 015",
            "ORTAK POS 335. 10 TL",
            "MONEY ILE BU FIŞINIZDE 25,35TL INDIRIMLI ALIŞVERIŞ",
            "TOPLAM MAXIPUAN : 4,48 TL"
        )
        val lines = rows.mapIndexed { idx, text ->
            val top = 20 + idx * 40
            OcrLine(text = text, box = OcrBox(40, top, 760, top + 28))
        }

        val parsed = ReceiptGeometryParser.parse(
            OcrResult(
                fullText = rows.joinToString("\n"),
                blocks = emptyList(),
                lines = lines,
                imageWidth = 800,
                imageHeight = 900
            )
        )

        assertEquals("MIGROS TICARET A.Ş.", parsed.merchantName)
        assertEquals(5, parsed.items.size)
        assertEquals("CALVE IKILI SET", parsed.items[0].name)
        assertEquals(14995L, parsed.items[0].totalPriceKurus)
        assertEquals("DUDOMI KORILI NOODLE", parsed.items[1].name)
        assertEquals(8450L, parsed.items[1].totalPriceKurus)
        assertEquals("% 30 % INDIRIM", parsed.items[2].name)
        assertEquals(-2535L, parsed.items[2].totalPriceKurus)
        assertEquals("MIGROS PLASTIK POSET", parsed.items[3].name)
        assertEquals(100L, parsed.items[3].totalPriceKurus)
        assertEquals("PARLIAMENT MIDNIGHT", parsed.items[4].name)
        assertEquals(12500L, parsed.items[4].totalPriceKurus)

        assertEquals(33510L, parsed.detectedTotalKurus)
        assertEquals(33510L, parsed.calculatedTotalKurus)
        assertTrue(parsed.isTotalMatched)
        assertTrue("All 5 clean Migros items should have confidenceWarning = false", parsed.items.none { it.confidenceWarning })
    }

    @Test
    fun parse_splitDecimalWithAttachedCurrency_and5DigitSerialRejection() {
        val lines = listOf(
            OcrLine("TEST MARKET", OcrBox(40, 20, 400, 48)),
            OcrLine("SERI NO 17610041180261125", OcrBox(40, 70, 500, 98)),
            OcrLine("VERGI 192.707.404", OcrBox(40, 110, 500, 138)),
            OcrLine("CALVE IKILI SET 149, 95₺", OcrBox(40, 150, 500, 178)),
            OcrLine("PARLIAMENT MIDNIGHT 125. 00TL", OcrBox(40, 190, 500, 218)),
            OcrLine("TOPLAM 274. 95TL", OcrBox(40, 240, 500, 268))
        )

        val parsed = ReceiptGeometryParser.parse(OcrResult("", emptyList(), lines, 600, 400))
        assertEquals(2, parsed.items.size)
        assertEquals(14995L, parsed.items[0].totalPriceKurus)
        assertEquals(12500L, parsed.items[1].totalPriceKurus)
        assertEquals(27495L, parsed.detectedTotalKurus)
        assertTrue(parsed.isTotalMatched)
    }

    @Test
    fun parse_arithmeticScoredTotal_eliminatesSpoofedLoyaltyTotal() {
        val lines = listOf(
            OcrLine("MIGROS TICARET", OcrBox(40, 20, 400, 48)),
            OcrLine("CALVE IKILI SET *149,95", OcrBox(40, 80, 500, 108)),
            OcrLine("DUDOMI NOODLE *84,50", OcrBox(40, 120, 500, 148)),
            OcrLine("TOPLAM *234,45", OcrBox(40, 180, 500, 208)),
            OcrLine("KAZANILAN PUAN", OcrBox(40, 220, 500, 248)),
            // Puan kelimesi başka satırda kalsa bile aritmetik puanlama 234,45'i seçmeli ve üstteki TOPLAM'ı ürün yapmamalı
            OcrLine("TOPLAM 4,48", OcrBox(40, 260, 500, 288))
        )

        val parsed = ReceiptGeometryParser.parse(OcrResult("", emptyList(), lines, 600, 400))
        assertEquals(23445L, parsed.detectedTotalKurus)
        assertEquals(2, parsed.items.size)
        assertTrue(parsed.items.none { it.name.contains("TOPLAM", ignoreCase = true) })
        assertTrue(parsed.isTotalMatched)
    }

    private fun rotateRectLine(
        text: String,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        thetaDeg: Float,
        cx: Float,
        cy: Float,
        includeAngle: Boolean,
        includeCorners: Boolean
    ): OcrLine {
        val rad = Math.toRadians(thetaDeg.toDouble())
        val cosT = cos(rad).toFloat()
        val sinT = sin(rad).toFloat()

        fun rot(x: Int, y: Int): OcrPoint {
            val dx = x - cx
            val dy = y - cy
            return OcrPoint(
                x = (cx + dx * cosT - dy * sinT).roundToInt(),
                y = (cy + dx * sinT + dy * cosT).roundToInt()
            )
        }

        val corners = listOf(
            rot(left, top),
            rot(right, top),
            rot(right, bottom),
            rot(left, bottom)
        )
        val minL = corners.minOf { it.x }
        val minT = corners.minOf { it.y }
        val maxR = corners.maxOf { it.x }
        val maxB = corners.maxOf { it.y }

        return OcrLine(
            text = text,
            box = OcrBox(minL, minT, maxR, maxB),
            angleDegrees = if (includeAngle) thetaDeg else null,
            cornerPoints = if (includeCorners) corners else emptyList()
        )
    }

    @Test
    fun parse_skewedBoundingBoxes_10To25Degrees_clustersRowsAccurately() {
        val cx = 500f
        val cy = 500f

        for ((angle, useAngleField) in listOf(12.0f to true, 22.0f to false)) {
            val lines = listOf(
                rotateRectLine("KÖŞEBAŞI RESTORAN", 150, 120, 500, 150, angle, cx, cy, useAngleField, true),
                rotateRectLine("2 AD LAHMACUN", 80, 220, 320, 250, angle, cx, cy, useAngleField, true),
                rotateRectLine("*280,00", 720, 220, 880, 250, angle, cx, cy, useAngleField, true),
                rotateRectLine("2x AYRAN", 80, 290, 260, 320, angle, cx, cy, useAngleField, true),
                rotateRectLine("*40,00", 720, 290, 880, 320, angle, cx, cy, useAngleField, true),
                rotateRectLine("GENEL TOPLAM", 80, 380, 320, 412, angle, cx, cy, useAngleField, true),
                rotateRectLine("*320,00", 720, 380, 880, 412, angle, cx, cy, useAngleField, true)
            )

            val parsed = ReceiptGeometryParser.parse(OcrResult("", emptyList(), lines, 1000, 1000))
            assertEquals("Failed for skew angle $angle", 2, parsed.items.size)
            assertEquals("LAHMACUN", parsed.items[0].name)
            assertEquals(28000L, parsed.items[0].totalPriceKurus)
            assertEquals("AYRAN", parsed.items[1].name)
            assertEquals(4000L, parsed.items[1].totalPriceKurus)
            assertEquals(32000L, parsed.detectedTotalKurus)
            assertTrue("Expected total matched at skew $angle", parsed.isTotalMatched)
            assertTrue("Expected zero false warnings at skew $angle", parsed.items.none { it.confidenceWarning })
        }
    }

    @Test
    fun parse_ocrElementHorizontalGaps_separatesMiddleKdvColumn() {
        val rowElements = listOf(
            OcrElement("PARLIAMENT", OcrBox(50, 120, 190, 148)),
            OcrElement("MIDNIGHT", OcrBox(200, 120, 310, 148)),
            // Geniş yatay boşluk sonrası izole KDV sütunu
            OcrElement("20", OcrBox(410, 120, 442, 148)),
            // Geniş yatay boşluk sonrası fiyat sütunu
            OcrElement("*125,00", OcrBox(560, 120, 680, 148))
        )
        val lines = listOf(
            OcrLine("TEST MARKET", OcrBox(50, 30, 350, 60)),
            OcrLine("PARLIAMENT MIDNIGHT 20 *125,00", OcrBox(50, 120, 680, 148), elements = rowElements),
            OcrLine("TOPLAM *125,00", OcrBox(50, 200, 680, 228))
        )

        val parsed = ReceiptGeometryParser.parse(OcrResult("", emptyList(), lines, 750, 300))
        assertEquals(1, parsed.items.size)
        assertEquals("PARLIAMENT MIDNIGHT", parsed.items[0].name)
        assertEquals(12500L, parsed.items[0].totalPriceKurus)
        assertFalse(parsed.items[0].confidenceWarning)
    }

    @Test
    fun parse_genuineUncertainty_flagsOnlyUncertainLine() {
        val lines = listOf(
            OcrLine("TEST KAFE", OcrBox(40, 20, 300, 48)),
            // 0f ML Kit güveni "mevcut değil" demektir -> uyarı tetiklememeli
            OcrLine("TEMIZ KAHVE 50,00", OcrBox(40, 80, 450, 108), confidence = 0f),
            // Geçerli negatif indirim -> uyarı tetiklememeli
            OcrLine("% 30 % INDIRIM *-15,00", OcrBox(40, 120, 450, 148), confidence = 0.90f),
            // Harf->rakam OCR düzeltmeli fiyat -> uyarı tetiklemeli
            OcrLine("SU 1O,OO", OcrBox(40, 160, 450, 188), confidence = 0.92f),
            // Düşük ML Kit güven skoru (< 0.55f) -> uyarı tetiklemeli
            OcrLine("PASTA 80,00", OcrBox(40, 200, 450, 228), confidence = 0.35f),
            // İndirim anahtar kelimesi olmadan açıklanamayan negatif fiyat -> uyarı tetiklemeli
            OcrLine("GARIP URUN -20,00", OcrBox(40, 240, 450, 268), confidence = 0.95f),
            OcrLine("TOPLAM 105,00", OcrBox(40, 300, 450, 328))
        )

        val parsed = ReceiptGeometryParser.parse(OcrResult("", emptyList(), lines, 500, 400))
        assertEquals(5, parsed.items.size)
        assertFalse("confidence=0f clean item should not warn", parsed.items[0].confidenceWarning)
        assertFalse("valid negative discount should not warn", parsed.items[1].confidenceWarning)
        assertTrue("OCR letter-corrected price should warn", parsed.items[2].confidenceWarning)
        assertTrue("low ML Kit confidence (0.35f) should warn", parsed.items[3].confidenceWarning)
        assertTrue("unexplained negative price should warn", parsed.items[4].confidenceWarning)
    }

    @Test
    fun parse_multiLineItemWithEmbeddedNumber_doesNotMisparsedAsPrice() {
        val lines = listOf(
            OcrLine("TEST MARKET", OcrBox(40, 20, 300, 48)),
            OcrLine("500 ML SU", OcrBox(40, 80, 260, 108)),
            OcrLine("1 ADET 15,00", OcrBox(40, 118, 450, 146)),
            OcrLine("TOPLAM 15,00", OcrBox(40, 180, 450, 208))
        )

        val parsed = ReceiptGeometryParser.parse(OcrResult("", emptyList(), lines, 500, 300))
        assertEquals(1, parsed.items.size)
        assertEquals("500 ML SU", parsed.items[0].name)
        assertEquals(1500L, parsed.items[0].totalPriceKurus)
        assertTrue(parsed.isTotalMatched)
    }

    @Test
    fun parse_trailingSpaceMinusDiscountAndZeroQty_handledSafely() {
        val lines = listOf(
            OcrLine("TEST MARKET", OcrBox(40, 20, 300, 48)),
            OcrLine("0 AD LAHMACUN 100,00", OcrBox(40, 80, 450, 108)),
            OcrLine("% 30 % INDIRIM 25,35 -", OcrBox(40, 120, 450, 148)),
            OcrLine("TOPLAM 74,65", OcrBox(40, 180, 450, 208))
        )

        val parsed = ReceiptGeometryParser.parse(OcrResult("", emptyList(), lines, 500, 300))
        assertEquals(2, parsed.items.size)
        assertEquals(1, parsed.items[0].quantity)
        assertEquals(-2535L, parsed.items[1].totalPriceKurus)
        assertTrue(parsed.isTotalMatched)
    }

    @Test
    fun parse_foodKeywordWithMetadataOrGarbledPosFooter_excluded() {
        val lines = listOf(
            OcrLine("KAHVE DUNYASI 25/11/2026", OcrBox(40, 20, 450, 48)),
            OcrLine("ET KEBAP VERGI DAIRESI 123", OcrBox(40, 60, 450, 88)),
            OcrLine("LATTE 90,00", OcrBox(40, 110, 450, 138)),
            OcrLine("TOPLAM 90,00", OcrBox(40, 160, 450, 188)),
            OcrLine("0NAY K0DU 135794", OcrBox(40, 210, 450, 238)),
            OcrLine("M0NEY 1LE 15,00", OcrBox(40, 250, 450, 278))
        )

        val parsed = ReceiptGeometryParser.parse(OcrResult("", emptyList(), lines, 500, 340))
        assertEquals(1, parsed.items.size)
        assertEquals("LATTE", parsed.items[0].name)
        assertEquals(9000L, parsed.detectedTotalKurus)
        assertTrue(parsed.isTotalMatched)
    }

    @Test
    fun parse_stripsThermalMisreadKdvTokensInMiddleColumn() {
        val lines = listOf(
            OcrLine("Truffle", OcrBox(40, 60, 200, 90)),
            OcrLine("$10", OcrBox(500, 60, 560, 90)),
            OcrLine("*615,00", OcrBox(700, 60, 900, 90)),
            OcrLine("Sorrel", OcrBox(40, 110, 200, 140)),
            OcrLine("§10", OcrBox(500, 110, 560, 140)),
            OcrLine("*615,00", OcrBox(700, 110, 900, 140)),
            OcrLine("TOPLAM", OcrBox(40, 180, 200, 210)),
            OcrLine("*1.230,00", OcrBox(700, 180, 900, 210)),
        )

        val parsed = ReceiptGeometryParser.parse(OcrResult("", emptyList(), lines, 1000, 260))
        assertEquals(2, parsed.items.size)
        assertEquals("Truffle", parsed.items[0].name)
        assertEquals(61500L, parsed.items[0].totalPriceKurus)
        assertEquals("Sorrel", parsed.items[1].name)
        assertEquals(61500L, parsed.items[1].totalPriceKurus)
        assertEquals(123000L, parsed.detectedTotalKurus)
        assertTrue(parsed.isTotalMatched)
    }
}

