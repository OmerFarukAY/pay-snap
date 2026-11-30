package com.omerfarukay.paysnap.features.receipts.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ReceiptBitmapPreprocessorTest {

    private fun argb(r: Int, g: Int, b: Int, a: Int = 255): Int {
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    @Test
    fun extractLuma_computesRec601GrayscaleAndHandlesEmptyOrShortArray() {
        val pixels = intArrayOf(
            argb(255, 0, 0),
            argb(0, 255, 0),
            argb(0, 0, 255),
            argb(255, 255, 255)
        )
        val luma = ReceiptBitmapPreprocessor.extractLuma(pixels, 2, 2)
        assertEquals(4, luma.size)
        assertEquals(76, luma[0]) // (299*255)/1000 = 76
        assertEquals(149, luma[1]) // (587*255)/1000 = 149
        assertEquals(29, luma[2]) // (114*255)/1000 = 29
        assertEquals(255, luma[3])

        assertEquals(0, ReceiptBitmapPreprocessor.extractLuma(IntArray(0), 0, 0).size)
        assertEquals(0, ReceiptBitmapPreprocessor.extractLuma(pixels, 4, 4).size)
    }

    @Test
    fun boxBlurSeparable_uniformInputRemainsExactAndSmallDimsDoNotCrash() {
        for (dim in listOf(1, 3, 16)) {
            val uniform = IntArray(dim * dim) { 180 }
            val blurred = ReceiptBitmapPreprocessor.boxBlurSeparable(uniform, dim, dim, radius = 5, passes = 2)
            assertEquals(dim * dim, blurred.size)
            assertTrue(blurred.all { it == 180 })
        }

        assertEquals(0, ReceiptBitmapPreprocessor.boxBlurSeparable(IntArray(4), 0, 2, radius = 2).size)
        assertEquals(0, ReceiptBitmapPreprocessor.boxBlurSeparable(IntArray(2), 4, 4, radius = 2).size)
    }

    @Test
    fun normalizeIlluminationBoxBlur_flattensShadowGradientWhilePreservingStrokeContrast() {
        val w = 256
        val h = 256
        val luma = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val isLeftShadow = x < w / 2
                val bg = if (isLeftShadow) 80 else 200
                val stroke = if (isLeftShadow) 30 else 75
                val isStroke = (x in 46..52 || x in 196..202) && y in 64..192
                luma[y * w + x] = if (isStroke) stroke else bg
            }
        }

        val normalized = ReceiptBitmapPreprocessor.normalizeIlluminationBoxBlur(luma, w, h, targetBackground = 235)
        assertEquals(w * h, normalized.size)

        val leftBg = normalized[128 * w + 20]
        val rightBg = normalized[128 * w + 236]
        val leftStroke = normalized[128 * w + 49]
        val rightStroke = normalized[128 * w + 199]

        assertTrue("Left shadow bg ($leftBg) should equalize near 235", abs(leftBg - 235) <= 25)
        assertTrue("Right lit bg ($rightBg) should equalize near 235", abs(rightBg - 235) <= 25)
        assertTrue("Left stroke ($leftStroke) should remain clearly dark below bg ($leftBg)", leftBg - leftStroke >= 80)
        assertTrue("Right stroke ($rightStroke) should remain clearly dark below bg ($rightBg)", rightBg - rightStroke >= 80)
    }

    @Test
    fun normalizeIlluminationBoxBlur_allZeroBlackImageDoesNotDivideByZero() {
        val black = IntArray(16 * 16) { 0 }
        val result = ReceiptBitmapPreprocessor.normalizeIlluminationBoxBlur(black, 16, 16)
        assertEquals(16 * 16, result.size)
        assertTrue(result.all { it == 0 })
    }

    @Test
    fun applyClahe8x8_enhancesFadedContrastAndRespectsBounds() {
        val w = 256
        val h = 256
        val faded = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            val jitter = (x * 7 + y * 13) % 16
            if ((x % 16 < 6) && (y % 16 < 6)) 178 + jitter else 204 + jitter
        }

        val enhanced = ReceiptBitmapPreprocessor.applyClahe8x8(faded, w, h, clipLimit = 2.2f)
        assertEquals(w * h, enhanced.size)
        assertTrue(enhanced.all { it in 0..255 })

        val inputRange = faded.maxOrNull()!! - faded.minOrNull()!!
        val minVal = enhanced.minOrNull()!!
        val maxVal = enhanced.maxOrNull()!!
        assertTrue("CLAHE should expand faded contrast range (was $inputRange, got ${maxVal - minVal})", (maxVal - minVal) > inputRange * 2)
    }

    @Test
    fun applyClahe8x8_handlesSub8x8DimensionsAndZeroVarianceTiles() {
        val small4x4 = IntArray(16) { idx -> 100 + idx * 5 }
        val resSmall = ReceiptBitmapPreprocessor.applyClahe8x8(small4x4, 4, 4)
        assertEquals(16, resSmall.size)
        assertTrue(resSmall.all { it in 0..255 })

        val flat32x32 = IntArray(32 * 32) { 150 }
        val resFlat = ReceiptBitmapPreprocessor.applyClahe8x8(flat32x32, 32, 32)
        assertEquals(32 * 32, resFlat.size)
        assertTrue(resFlat.all { it in 0..255 })
    }

    @Test
    fun computeLaplacianVariance_sharpImageScoresHigherThanBlurredImage() {
        val w = 64
        val h = 64
        val sharp = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if ((x / 4 + y / 4) % 2 == 0) 240 else 20
        }
        val blurred = ReceiptBitmapPreprocessor.boxBlurSeparable(sharp, w, h, radius = 2, passes = 2)

        val sharpVar = ReceiptBitmapPreprocessor.computeLaplacianVariance(sharp, w, h)
        val blurredVar = ReceiptBitmapPreprocessor.computeLaplacianVariance(blurred, w, h)

        assertTrue("Sharp variance ($sharpVar) should exceed 2x blurred ($blurredVar)", sharpVar > blurredVar * 2.0)

        val flat = IntArray(w * h) { 128 }
        assertEquals(0.0, ReceiptBitmapPreprocessor.computeLaplacianVariance(flat, w, h), 0.0001)
        assertEquals(0.0, ReceiptBitmapPreprocessor.computeLaplacianVariance(IntArray(4), 2, 2), 0.0001)
    }

    @Test
    fun applyUnsharpMask_preservesFlatRegionsAndBoostsEdgeContrast() {
        val w = 16
        val h = 16
        val luma = IntArray(w * h) { idx ->
            val x = idx % w
            if (x < 8) 80 else 180
        }

        val sharpened = ReceiptBitmapPreprocessor.applyUnsharpMask(luma, w, h, alpha = 0.85f)
        assertEquals(w * h, sharpened.size)
        assertTrue(sharpened.all { it in 0..255 })

        // Düz bölgeler korunmalı
        assertEquals(80, sharpened[8 * w + 1])
        assertEquals(180, sharpened[8 * w + 14])
        // Kenarda kontrast artışı (overshoot/undershoot)
        assertTrue(sharpened[8 * w + 7] < 80)
        assertTrue(sharpened[8 * w + 8] > 180)
    }

    @Test
    fun enhanceForOcr_endToEndPipelineOnShadowedFadedSyntheticReceipt() {
        val w = 256
        val h = 256
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val shadowBg = 90 + (x * 110) / w + ((x * 3 + y * 5) % 8)
                val isTextBar = (y in 80..86 || y in 140..146) && x in 40..216
                val v = if (isTextBar) shadowBg - 45 else shadowBg
                pixels[y * w + x] = argb(v, (v - 4).coerceAtLeast(0), (v + 2).coerceAtMost(255))
            }
        }

        val out = ReceiptBitmapPreprocessor.enhanceForOcr(pixels, w, h)
        assertEquals(w * h, out.size)

        for (p in out) {
            val a = (p ushr 24) and 0xFF
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            assertEquals(255, a)
            assertEquals(r, g)
            assertEquals(g, b)
        }

        val bgSample = out[40 * w + 80] and 0xFF
        val strokeSample = out[83 * w + 80] and 0xFF
        assertTrue("Enhanced stroke ($strokeSample) should have strong contrast against bg ($bgSample)", bgSample - strokeSample > 50)
    }

    @Test
    fun resolveAppliedDeskewDegrees_clampsSmallAndExtremeAngles() {
        assertEquals(0f, ReceiptBitmapPreprocessor.resolveAppliedDeskewDegrees(2.5f))
        assertEquals(12f, ReceiptBitmapPreprocessor.resolveAppliedDeskewDegrees(12f))
        assertEquals(-18f, ReceiptBitmapPreprocessor.resolveAppliedDeskewDegrees(-18f))
        assertEquals(0f, ReceiptBitmapPreprocessor.resolveAppliedDeskewDegrees(45f))
        assertEquals(0f, ReceiptBitmapPreprocessor.resolveAppliedDeskewDegrees(Float.NaN))
    }
}
