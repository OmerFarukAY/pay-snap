package com.omerfarukay.paysnap.features.receipts.data.ocr

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBlock
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrLine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrPoint
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class VerticalTile(
    val index: Int,
    val box: OcrBox,
    val overlapTopPx: Int,
    val overlapBottomPx: Int,
)

data class TileOcrSlice(
    val tile: VerticalTile,
    val ocr: OcrResult,
)

/**
 * Pure-Kotlin planner and coordinate merger for vertical tiling of tall thermal receipts.
 * Splits tall images into overlapping horizontal strips so ML Kit keeps crisp glyph heights,
 * then remaps and deduplicates overlapping lines back into full-image coordinates.
 */
object ReceiptVerticalTiler {

    const val MIN_TILING_ASPECT_RATIO = 2.1f
    const val MIN_TILING_HEIGHT_PX = 1800

    fun shouldTile(imageWidth: Int, imageHeight: Int): Boolean {
        if (imageWidth <= 0 || imageHeight < MIN_TILING_HEIGHT_PX) return false
        return imageHeight.toFloat() / imageWidth.toFloat() >= MIN_TILING_ASPECT_RATIO
    }

    fun planTiles(
        imageWidth: Int,
        imageHeight: Int,
        maxTiles: Int = 6,
    ): List<VerticalTile> {
        if (imageWidth <= 0 || imageHeight <= 0) return emptyList()
        val safeMaxTiles = maxTiles.coerceAtLeast(1)
        if (!shouldTile(imageWidth, imageHeight) || safeMaxTiles == 1) {
            return listOf(
                VerticalTile(
                    index = 0,
                    box = OcrBox(0, 0, imageWidth, imageHeight),
                    overlapTopPx = 0,
                    overlapBottomPx = 0,
                )
            )
        }

        val initialTileHeight = (imageWidth * 1.55f).roundToInt().coerceIn(900, 1800)
        val initialOverlap = (initialTileHeight * 0.18f).roundToInt().coerceIn(140, 320)
        val initialStep = (initialTileHeight - initialOverlap).coerceAtLeast(1)

        val estimatedCount = 1 + ceil(max(0, imageHeight - initialTileHeight).toDouble() / initialStep).toInt()
        val (tileHeight, overlapPx) = if (estimatedCount > safeMaxTiles) {
            val overlapRatio = 0.18f
            val denom = safeMaxTiles - (safeMaxTiles - 1) * overlapRatio
            val widened = ceil(imageHeight / denom).toInt().coerceAtLeast(1)
            val overlap = (widened * overlapRatio).roundToInt().coerceIn(120, widened / 3)
            widened to overlap
        } else {
            initialTileHeight to initialOverlap
        }

        val step = (tileHeight - overlapPx).coerceAtLeast(1)
        val tiles = mutableListOf<VerticalTile>()
        var y = 0
        var idx = 0

        while (y < imageHeight && idx < safeMaxTiles) {
            val isLastAllowed = idx == safeMaxTiles - 1
            val bottom = if (isLastAllowed) imageHeight else min(imageHeight, y + tileHeight)
            val top = if (bottom == imageHeight && idx > 0) {
                max(0, imageHeight - tileHeight)
            } else {
                y
            }
            val overlapTop = if (idx == 0) 0 else max(0, tiles.last().box.bottom - top)
            tiles.add(
                VerticalTile(
                    index = idx,
                    box = OcrBox(left = 0, top = top, right = imageWidth, bottom = bottom),
                    overlapTopPx = overlapTop,
                    overlapBottomPx = 0,
                )
            )
            if (bottom >= imageHeight) break
            y = top + step
            idx++
        }

        return tiles.mapIndexed { i, tile ->
            val overlapBottom = if (i < tiles.lastIndex) tiles[i + 1].overlapTopPx else 0
            tile.copy(overlapBottomPx = overlapBottom)
        }
    }

    fun mapTileToNaturalSpace(tile: VerticalTile, tileOcr: OcrResult): List<OcrLine> {
        if (tileOcr.imageWidth <= 0 || tileOcr.imageHeight <= 0) return emptyList()
        val srcW = tileOcr.imageWidth.toDouble()
        val srcH = tileOcr.imageHeight.toDouble()

        fun mapPoint(x: Int, y: Int): OcrPoint = OcrPoint(
            x = (tile.box.left + (x.toLong() * tile.box.width / srcW)).roundToInt()
                .coerceIn(tile.box.left, tile.box.right),
            y = (tile.box.top + (y.toLong() * tile.box.height / srcH)).roundToInt()
                .coerceIn(tile.box.top, tile.box.bottom),
        )

        fun mapBox(box: OcrBox?): OcrBox? = box?.let {
            val tl = mapPoint(it.left, it.top)
            val br = mapPoint(it.right, it.bottom)
            OcrBox(
                left = min(tl.x, br.x),
                top = min(tl.y, br.y),
                right = max(tl.x, br.x),
                bottom = max(tl.y, br.y),
            )
        }

        fun mapPoints(points: List<OcrPoint>): List<OcrPoint> =
            points.map { mapPoint(it.x, it.y) }

        return tileOcr.lines.map { line ->
            line.copy(
                box = mapBox(line.box),
                cornerPoints = mapPoints(line.cornerPoints),
                elements = line.elements.map { el ->
                    el.copy(
                        box = mapBox(el.box),
                        cornerPoints = mapPoints(el.cornerPoints),
                        symbols = el.symbols.map { sym ->
                            sym.copy(
                                box = mapBox(sym.box),
                                cornerPoints = mapPoints(sym.cornerPoints),
                            )
                        },
                    )
                },
            )
        }
    }

    private data class KeptSliceLine(
        val line: OcrLine,
        val tileIndex: Int,
        val isClipped: Boolean,
    )

    fun mergeTileSlices(
        slices: List<TileOcrSlice>,
        fullWidth: Int,
        fullHeight: Int,
    ): OcrResult {
        if (slices.isEmpty()) {
            return OcrResult(
                fullText = "",
                blocks = emptyList(),
                lines = emptyList(),
                imageWidth = fullWidth,
                imageHeight = fullHeight,
            )
        }

        val sortedSlices = slices.sortedBy { it.tile.index }
        val lastTileIndex = sortedSlices.last().tile.index
        val kept = mutableListOf<KeptSliceLine>()

        for (slice in sortedSlices) {
            val tile = slice.tile
            val mappedLines = mapTileToNaturalSpace(tile, slice.ocr)
            for (line in mappedLines) {
                val box = line.box
                val clippedTop = tile.index > 0 && box != null && box.top <= tile.box.top + 4
                val clippedBottom = tile.index < lastTileIndex && box != null && box.bottom >= tile.box.bottom - 4
                val isClipped = clippedTop || clippedBottom

                if (box == null) {
                    kept.add(KeptSliceLine(line, tile.index, isClipped))
                    continue
                }

                val dupIndex = kept.indexOfFirst { existing ->
                    existing.tileIndex != tile.index &&
                        existing.line.box != null &&
                        areOverlappingDuplicateBoxes(existing.line.box, box)
                }

                if (dupIndex == -1) {
                    kept.add(KeptSliceLine(line, tile.index, isClipped))
                } else {
                    val existing = kept[dupIndex]
                    if (shouldReplaceDuplicate(existing, line, isClipped)) {
                        kept[dupIndex] = KeptSliceLine(line, tile.index, isClipped)
                    }
                }
            }
        }

        val mergedLines = kept.map { it.line }
            .sortedWith(compareBy<OcrLine> { it.box?.top ?: Int.MAX_VALUE }.thenBy { it.box?.left ?: Int.MAX_VALUE })
        val blocks = mergedLines.map { line ->
            OcrBlock(
                text = line.text,
                lines = listOf(line),
                box = line.box,
                cornerPoints = line.cornerPoints,
            )
        }
        val confidences = mergedLines.mapNotNull { it.confidence }
        val meanConfidence = if (confidences.isNotEmpty()) confidences.average().toFloat() else null
        val skew = ReceiptOcrScorer.estimateSkewAngleDegrees(mergedLines)

        return OcrResult(
            fullText = mergedLines.joinToString("\n") { it.text },
            blocks = blocks,
            lines = mergedLines,
            imageWidth = fullWidth,
            imageHeight = fullHeight,
            meanConfidence = meanConfidence,
            skewAngleDegrees = skew,
        )
    }

    private fun areOverlappingDuplicateBoxes(a: OcrBox, b: OcrBox): Boolean {
        val minHeight = min(a.height, b.height).coerceAtLeast(10)
        if (abs(a.centerY - b.centerY) > minHeight * 0.65f) return false

        val minWidth = min(a.width, b.width).coerceAtLeast(1)
        val horizOverlap = max(0, min(a.right, b.right) - max(a.left, b.left))
        return horizOverlap >= minWidth * 0.40f
    }

    private fun shouldReplaceDuplicate(
        existing: KeptSliceLine,
        candidateLine: OcrLine,
        candidateClipped: Boolean,
    ): Boolean {
        if (existing.isClipped != candidateClipped) {
            return !candidateClipped
        }
        val existingConf = existing.line.confidence ?: 0f
        val candidateConf = candidateLine.confidence ?: 0f
        if (abs(candidateConf - existingConf) > 0.03f) {
            return candidateConf > existingConf
        }
        return candidateLine.text.trim().length > existing.line.text.trim().length
    }
}
