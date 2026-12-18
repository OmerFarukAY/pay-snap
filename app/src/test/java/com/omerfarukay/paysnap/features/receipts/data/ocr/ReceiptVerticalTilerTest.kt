package com.omerfarukay.paysnap.features.receipts.data.ocr

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrLine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptVerticalTilerTest {

    @Test
    fun `shouldTile returns false for normal receipts and true for tall receipts`() {
        assertFalse(ReceiptVerticalTiler.shouldTile(1000, 1400))
        assertFalse(ReceiptVerticalTiler.shouldTile(1000, 1799))
        assertTrue(ReceiptVerticalTiler.shouldTile(1000, 3000))
    }

    @Test
    fun `planTiles covers full height with overlaps and respects maxTiles`() {
        val tiles = ReceiptVerticalTiler.planTiles(imageWidth = 1000, imageHeight = 4200, maxTiles = 6)

        assertTrue(tiles.size in 2..6)
        assertEquals(0, tiles.first().box.top)
        assertEquals(4200, tiles.last().box.bottom)

        for (i in 1 until tiles.size) {
            assertTrue(
                "Expected tile $i to overlap tile ${i - 1}",
                tiles[i].box.top < tiles[i - 1].box.bottom,
            )
            assertTrue(tiles[i].overlapTopPx > 0)
        }
    }

    @Test
    fun `mergeTileSlices remaps coordinates and deduplicates overlap preferring non-clipped line`() {
        val tiles = ReceiptVerticalTiler.planTiles(imageWidth = 1000, imageHeight = 3200, maxTiles = 4)
        assertTrue(tiles.size >= 2)
        val tile0 = tiles[0]
        val tile1 = tiles[1]

        // Place a line near the bottom of tile0 (clipped against internal boundary) and
        // the same line well inside tile1 (unclipped)
        val overlapCenterY = (tile1.box.top + tile0.box.bottom) / 2
        val tile0LineY = overlapCenterY - tile0.box.top
        val tile1LineY = overlapCenterY - tile1.box.top

        val slice0 = TileOcrSlice(
            tile = tile0,
            ocr = OcrResult(
                fullText = "CHEESEBURGER 1160,00\nCLIPPED",
                blocks = emptyList(),
                lines = listOf(
                    OcrLine(
                        text = "CHEESEBURGER 1160,00",
                        box = OcrBox(40, 100, 900, 140),
                        confidence = 0.90f,
                    ),
                    OcrLine(
                        text = "TRUF",
                        box = OcrBox(40, tile0.box.height - 22, 200, tile0.box.height - 1),
                        confidence = 0.95f,
                    ),
                    OcrLine(
                        text = "OVERLAP ITEM 95,00",
                        box = OcrBox(40, tile0LineY - 15, 880, tile0LineY + 15),
                        confidence = 0.70f,
                    ),
                ),
                imageWidth = tile0.box.width,
                imageHeight = tile0.box.height,
            ),
        )

        val slice1 = TileOcrSlice(
            tile = tile1,
            ocr = OcrResult(
                fullText = "OVERLAP ITEM 95,00\nTOPLAM 1255,00",
                blocks = emptyList(),
                lines = listOf(
                    OcrLine(
                        text = "OVERLAP ITEM 95,00",
                        box = OcrBox(40, tile1LineY - 15, 880, tile1LineY + 15),
                        confidence = 0.92f,
                    ),
                    OcrLine(
                        text = "TOPLAM 1255,00",
                        box = OcrBox(40, tile1.box.height - 120, 900, tile1.box.height - 80),
                        confidence = 0.95f,
                    ),
                ),
                imageWidth = tile1.box.width,
                imageHeight = tile1.box.height,
            ),
        )

        val merged = ReceiptVerticalTiler.mergeTileSlices(
            slices = listOf(slice0, slice1),
            fullWidth = 1000,
            fullHeight = 3200,
        )

        val overlapLines = merged.lines.filter { it.text == "OVERLAP ITEM 95,00" }
        assertEquals(1, overlapLines.size)
        assertEquals(0.92f, overlapLines.single().confidence!!, 0.001f)
        assertTrue(merged.lines.any { it.text == "TOPLAM 1255,00" && it.box!!.top > tile1.box.top })
    }
}
