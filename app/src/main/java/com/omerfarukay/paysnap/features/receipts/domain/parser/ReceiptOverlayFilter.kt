package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import java.util.Locale
import kotlin.math.abs

enum class OverlayBoxKind {
    PRODUCT,
    TOTAL,
}

data class HighlightedOcrBox(
    val box: OcrBox,
    val kind: OverlayBoxKind,
)

/**
 * Filters raw OCR lines into row-aligned product and total bounding boxes so multi-column
 * receipts highlight both item names and right-side prices without KDV/header clutter.
 */
object ReceiptOverlayFilter {

    private val standaloneKdvRegex = Regex(
        """^[%$§&sSxX]\s*(?:0|1|8|10|18|20)$"""
    )

    fun selectHighlightBoxes(
        ocrResult: OcrResult,
        parsedReceipt: ParsedReceipt?,
    ): List<HighlightedOcrBox> {
        if (parsedReceipt == null) return emptyList()
        val linesWithBox = ocrResult.lines.filter { it.box != null && it.text.isNotBlank() }
        if (linesWithBox.isEmpty()) return emptyList()

        val clusteredRows = ReceiptGeometryParser.clusterLinesIntoRows(
            lines = linesWithBox,
            imageWidth = ocrResult.imageWidth.coerceAtLeast(1),
            imageHeight = ocrResult.imageHeight.coerceAtLeast(1),
        )
        if (clusteredRows.isEmpty()) return emptyList()

        val result = mutableListOf<HighlightedOcrBox>()
        val emittedBoxes = HashSet<OcrBox>()
        val usedRowIndices = HashSet<Int>()

        fun emitBox(box: OcrBox, kind: OverlayBoxKind) {
            if (emittedBoxes.add(box)) {
                result.add(HighlightedOcrBox(box = box, kind = kind))
            }
        }

        val totalRowIndex = findTotalRowIndex(clusteredRows, parsedReceipt.detectedTotalKurus)
        if (totalRowIndex != null) {
            usedRowIndices.add(totalRowIndex)
            for (line in clusteredRows[totalRowIndex].boxes) {
                val box = line.box ?: continue
                emitBox(box, OverlayBoxKind.TOTAL)
            }
        }

        for (item in parsedReceipt.items) {
            val matchIndex = findBestProductRowIndex(clusteredRows, item, usedRowIndices)
            if (matchIndex != null) {
                usedRowIndices.add(matchIndex)
                for (line in clusteredRows[matchIndex].boxes) {
                    val box = line.box ?: continue
                    if (standaloneKdvRegex.matches(line.text.trim())) continue
                    emitBox(box, OverlayBoxKind.PRODUCT)
                }
            }
        }

        return result
    }

    private fun findTotalRowIndex(
        rows: List<ClusteredRow>,
        detectedTotalKurus: Long?,
    ): Int? {
        var bestIndex: Int? = null
        var bestScore = 0

        for (i in rows.indices.reversed()) {
            val rowText = rows[i].rowText
            if (rowText.isBlank()) continue

            val isTotalKeyword = ReceiptTextTokenizer.isTotalLine(rowText)
            val isExcluded = ReceiptRowLabels.isTax(rowText) || ReceiptRowLabels.isSubtotal(rowText)
            val hasMatchingPrice = detectedTotalKurus != null && rowContainsKurus(rowText, detectedTotalKurus)

            val score = when {
                isTotalKeyword && hasMatchingPrice -> 4
                isTotalKeyword -> 2
                hasMatchingPrice && !isExcluded -> 1
                else -> 0
            }

            if (score > bestScore) {
                bestScore = score
                bestIndex = i
            }
        }
        return bestIndex
    }

    private fun findBestProductRowIndex(
        rows: List<ClusteredRow>,
        item: ReceiptItem,
        usedRowIndices: Set<Int>,
    ): Int? {
        val normName = normalize(item.name)
        val nameTokens = normName.split(' ').filter { it.length >= 2 }
        if (nameTokens.isEmpty() && item.totalPriceKurus <= 0L) return null

        var bestIndex: Int? = null
        var bestScore = 0

        for (i in rows.indices) {
            if (i in usedRowIndices) continue
            val rowText = rows[i].rowText
            val normRow = normalize(rowText)
            if (normRow.isBlank()) continue

            val rowTokens = normRow.split(' ').filter { it.isNotBlank() }

            var score = 0
            if (normName.isNotBlank() && normRow.contains(normName)) {
                score += 5
            } else if (nameTokens.isNotEmpty()) {
                val matchedTokens = nameTokens.count { itemToken ->
                    rowTokens.any { rowToken -> tokensMatch(itemToken, rowToken) }
                }
                if (matchedTokens == nameTokens.size) {
                    score += 4
                } else if (matchedTokens > 0 && matchedTokens * 2 >= nameTokens.size) {
                    score += 3
                }
            }

            if (item.totalPriceKurus != 0L && rowContainsKurus(rowText, item.totalPriceKurus)) {
                score += 3
            }

            if (score > bestScore && score >= 3) {
                bestScore = score
                bestIndex = i
            }
        }
        return bestIndex
    }

    private fun tokensMatch(expected: String, candidate: String): Boolean {
        if (expected == candidate) return true
        if (candidate.contains(expected) && expected.length >= 3) return true
        if (expected.length >= 4 && abs(expected.length - candidate.length) <= 1) {
            return editDistanceAtMostOne(expected, candidate)
        }
        return false
    }

    private fun editDistanceAtMostOne(a: String, b: String): Boolean {
        if (a == b) return true
        if (abs(a.length - b.length) > 1) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) {
                i++
                j++
            } else {
                edits++
                if (edits > 1) return false
                if (a.length > b.length) {
                    i++
                } else if (b.length > a.length) {
                    j++
                } else {
                    i++
                    j++
                }
            }
        }
        if (i < a.length || j < b.length) edits++
        return edits <= 1
    }

    private fun rowContainsKurus(text: String, targetKurus: Long): Boolean {
        if (targetKurus == 0L) return false
        val tokens = text.split(Regex("""\s+""")).filter { it.isNotBlank() }
        for (token in tokens) {
            if (!token.contains(',') && !token.contains('.')) continue
            val parsed = ReceiptTextTokenizer.parsePriceKurus(token)
            if (parsed != null && parsed.kurus == targetKurus) {
                return true
            }
        }
        return false
    }

    private fun normalize(text: String): String {
        val lower = text.lowercase(Locale.ROOT)
            .replace('ı', 'i')
            .replace('İ', 'i')
            .replace('ğ', 'g')
            .replace('ü', 'u')
            .replace('ş', 's')
            .replace('ö', 'o')
            .replace('ç', 'c')
        return lower.replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
