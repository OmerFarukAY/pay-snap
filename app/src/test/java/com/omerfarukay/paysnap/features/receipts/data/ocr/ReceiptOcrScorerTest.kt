package com.omerfarukay.paysnap.features.receipts.data.ocr

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrLine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptOcrScorerTest {

    @Test
    fun normalizeMlKitConfidence_treatsZeroAndNonFiniteAsUnavailable() {
        assertNull(ReceiptOcrScorer.normalizeMlKitConfidence(0f))
        assertNull(ReceiptOcrScorer.normalizeMlKitConfidence(-0.1f))
        assertNull(ReceiptOcrScorer.normalizeMlKitConfidence(Float.NaN))
        assertNull(ReceiptOcrScorer.normalizeMlKitConfidence(Float.POSITIVE_INFINITY))
        assertEquals(0.85f, ReceiptOcrScorer.normalizeMlKitConfidence(0.85f)!!, 0.0001f)
        assertEquals(1.0f, ReceiptOcrScorer.normalizeMlKitConfidence(1.2f)!!, 0.0001f)
    }

    @Test
    fun estimateSkewAngleDegrees_computesLengthWeightedMedianAndIgnoresVerticalOutliers() {
        val lines = listOf(
            OcrLine("CALVE IKILI SET", OcrBox(50, 100, 450, 130), angleDegrees = 12.0f),
            OcrLine("DUDOMI NOODLE", OcrBox(50, 150, 420, 180), angleDegrees = 12.5f),
            OcrLine("PARLIAMENT MIDNIGHT", OcrBox(50, 200, 480, 230), angleDegrees = 11.8f),
            // Dar dikey damga / barkod aykırı değeri
            OcrLine("123", OcrBox(10, 50, 35, 350), angleDegrees = 90.0f)
        )
        val skew = ReceiptOcrScorer.estimateSkewAngleDegrees(lines)
        assertEquals(12.0f, skew, 0.6f)

        // Tutarsız yüksek IQR açıları -> 0f
        val incoherent = listOf(
            OcrLine("LINE A", OcrBox(10, 10, 300, 30), angleDegrees = -25f),
            OcrLine("LINE B", OcrBox(10, 50, 300, 70), angleDegrees = 25f)
        )
        assertEquals(0f, ReceiptOcrScorer.estimateSkewAngleDegrees(incoherent), 0.001f)

        // Tek satır -> 0f
        assertEquals(0f, ReceiptOcrScorer.estimateSkewAngleDegrees(listOf(lines[0])), 0.001f)
    }

    @Test
    fun shouldRunEnhancedPass_falseOnCleanMatchedReceiptAndTrueOnDegradedOrTilted() {
        val cleanOcr = OcrResult(
            fullText = "CLEAN",
            blocks = emptyList(),
            lines = listOf(OcrLine("LAHMACUN 100,00", OcrBox(10, 10, 300, 40))),
            imageWidth = 1000,
            imageHeight = 2000,
            meanConfidence = 0.88f,
            skewAngleDegrees = 2.0f
        )
        val cleanParsed = ParsedReceipt(
            items = listOf(ReceiptItem(name = "LAHMACUN", quantity = 1, totalPriceKurus = 10000L, confidenceWarning = false)),
            detectedTotalKurus = 10000L
        )
        assertFalse(ReceiptOcrScorer.shouldRunEnhancedPass(cleanOcr, cleanParsed))
        // meanConfidence == null (Play Services 0f durumu) tek başına Pass 2 tetiklemez
        assertFalse(ReceiptOcrScorer.shouldRunEnhancedPass(cleanOcr.copy(meanConfidence = null), cleanParsed))

        // Bozuk/eğik senaryolar Pass 2 tetiklemeli
        assertTrue(ReceiptOcrScorer.shouldRunEnhancedPass(cleanOcr.copy(lines = emptyList()), cleanParsed))
        assertTrue(ReceiptOcrScorer.shouldRunEnhancedPass(cleanOcr, cleanParsed.copy(items = emptyList())))
        assertTrue(ReceiptOcrScorer.shouldRunEnhancedPass(cleanOcr, cleanParsed.copy(detectedTotalKurus = 99999L)))
        assertTrue(
            ReceiptOcrScorer.shouldRunEnhancedPass(
                cleanOcr,
                cleanParsed.copy(items = listOf(cleanParsed.items[0].copy(confidenceWarning = true)))
            )
        )
        assertTrue(ReceiptOcrScorer.shouldRunEnhancedPass(cleanOcr.copy(meanConfidence = 0.62f), cleanParsed))
        assertTrue(ReceiptOcrScorer.shouldRunEnhancedPass(cleanOcr.copy(skewAngleDegrees = -8.5f), cleanParsed))
    }

    @Test
    fun computeCoherenceScoreAndSelectBetterResult_picksMatchedHigherScoreAndBreaksTiesTowardPass1() {
        val baseLine = OcrLine("ITEM", OcrBox(10, 10, 200, 30))
        val pass1BadOcr = OcrResult("p1", emptyList(), listOf(baseLine), 1000, 2000, meanConfidence = 0.60f, skewAngleDegrees = 1.0f)
        val pass1BadParsed = ParsedReceipt(
            items = listOf(ReceiptItem(name = "CALVE", totalPriceKurus = 14995L)),
            detectedTotalKurus = 448L
        )

        val pass2GoodOcr = OcrResult("p2", emptyList(), listOf(baseLine), 1000, 2000, meanConfidence = 0.86f, skewAngleDegrees = 0.2f)
        val pass2GoodParsed = ParsedReceipt(
            items = listOf(ReceiptItem(name = "CALVE", totalPriceKurus = 33510L)),
            detectedTotalKurus = 33510L
        )

        val selected = ReceiptOcrScorer.selectBetterResult(pass1BadOcr, pass1BadParsed, pass2GoodOcr, pass2GoodParsed)
        assertSame(pass2GoodOcr, selected)

        // Eşit skor + küçük eğiklik (<= 5°) -> Pass 1 korunur (AsyncImage kutu hizası için)
        val pass1Good = pass1BadOcr.copy(meanConfidence = 0.85f, skewAngleDegrees = 2.0f)
        val pass2Same = pass2GoodOcr.copy(meanConfidence = 0.85f, skewAngleDegrees = 0.5f)
        val tieLowSkew = ReceiptOcrScorer.selectBetterResult(pass1Good, pass2GoodParsed, pass2Same, pass2GoodParsed)
        assertSame(pass1Good, tieLowSkew)

        // Eşit skor + belirgin eğiklik (> 5°) -> düzeltilmiş Pass 2 tercih edilir
        val pass1Tilted = pass1Good.copy(skewAngleDegrees = 8.0f)
        val tieHighSkew = ReceiptOcrScorer.selectBetterResult(pass1Tilted, pass2GoodParsed, pass2Same, pass2GoodParsed)
        assertSame(pass2Same, tieHighSkew)
    }
}
