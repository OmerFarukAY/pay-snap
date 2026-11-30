package com.omerfarukay.paysnap.features.receipts.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrModelTest {

    @Test
    fun ocrModel_legacyConstructorsRemainCompatibleWithDefaults() {
        val box = OcrBox(10, 20, 110, 50)
        val positionalLine = OcrLine("LAHMACUN 140,00", box)
        val namedLine = OcrLine(text = "AYRAN 20,00", box = box)
        val block = OcrBlock("LAHMACUN 140,00", listOf(positionalLine), box)
        val result = OcrResult("full", listOf(block), listOf(positionalLine, namedLine), 800, 1200)

        assertNull(positionalLine.angleDegrees)
        assertNull(positionalLine.confidence)
        assertTrue(positionalLine.cornerPoints.isEmpty())
        assertTrue(positionalLine.elements.isEmpty())
        assertTrue(block.cornerPoints.isEmpty())
        assertNull(result.meanConfidence)
        assertEquals(0f, result.skewAngleDegrees, 0.001f)
    }

    @Test
    fun ocrModel_newMetadataFieldsHoldElementsAndCorners() {
        val corners = listOf(
            OcrPoint(10, 20),
            OcrPoint(210, 30),
            OcrPoint(208, 60),
            OcrPoint(8, 50)
        )
        val element = OcrElement(
            text = "LAHMACUN",
            box = OcrBox(10, 20, 120, 55),
            angleDegrees = 2.8f,
            confidence = 0.94f,
            cornerPoints = corners
        )
        val line = OcrLine(
            text = "LAHMACUN 140,00",
            box = OcrBox(10, 20, 210, 60),
            angleDegrees = 2.8f,
            confidence = 0.91f,
            cornerPoints = corners,
            elements = listOf(element)
        )
        val result = OcrResult(
            fullText = line.text,
            blocks = listOf(OcrBlock(line.text, listOf(line), line.box, corners)),
            lines = listOf(line),
            imageWidth = 1000,
            imageHeight = 2000,
            meanConfidence = 0.91f,
            skewAngleDegrees = 2.8f
        )

        assertEquals(1, result.lines[0].elements.size)
        assertEquals("LAHMACUN", result.lines[0].elements[0].text)
        assertEquals(4, result.lines[0].cornerPoints.size)
        assertEquals(0.91f, result.meanConfidence!!, 0.001f)
        assertEquals(2.8f, result.skewAngleDegrees, 0.001f)
    }
}
