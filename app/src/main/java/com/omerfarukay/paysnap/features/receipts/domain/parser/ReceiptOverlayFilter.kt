package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrLine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import java.util.Locale

enum class OverlayBoxKind {
    PRODUCT,
    TOTAL,
}

data class HighlightedOcrBox(
    val box: OcrBox,
    val kind: OverlayBoxKind,
)

/**
 * Filters raw OCR lines down to only the detected product lines and total line(s)
 * so the receipt preview overlay stays clean and readable.
 */
object ReceiptOverlayFilter {

    private val totalKeywords = listOf(
        "genel toplam",
        "toplam",
        "odenecek",
        "ödenecek",
        "total",
        "grand total",
        "amount due",
        "tutar",
    )

    private val excludedTotalKeywords = listOf(
        "ara toplam",
        "subtotal",
        "kdv",
        "tax",
        "topkdv",
    )

    private val priceRegex = Regex("""(\d+(?:[.,]\d{1,2}))""")

    fun selectHighlightBoxes(
        ocrResult: OcrResult,
        parsedReceipt: ParsedReceipt?,
    ): List<HighlightedOcrBox> {
        if (parsedReceipt == null) return emptyList()
        val linesWithBox = ocrResult.lines.filter { it.box != null }
        if (linesWithBox.isEmpty()) return emptyList()

        val result = mutableListOf<HighlightedOcrBox>()
        val usedIndices = mutableSetOf<Int>()

        val totalIndex = findTotalLineIndex(linesWithBox, parsedReceipt.detectedTotalKurus)
        if (totalIndex != null) {
            linesWithBox[totalIndex].box?.let { box ->
                result.add(HighlightedOcrBox(box = box, kind = OverlayBoxKind.TOTAL))
                usedIndices.add(totalIndex)
            }
        }

        for (item in parsedReceipt.items) {
            val matchIndex = findBestProductLineIndex(linesWithBox, item, usedIndices)
            if (matchIndex != null) {
                linesWithBox[matchIndex].box?.let { box ->
                    result.add(HighlightedOcrBox(box = box, kind = OverlayBoxKind.PRODUCT))
                    usedIndices.add(matchIndex)
                }
            }
        }

        return result
    }

    private fun findTotalLineIndex(
        lines: List<OcrLine>,
        detectedTotalKurus: Long?,
    ): Int? {
        var bestIndex: Int? = null
        var bestScore = 0

        for (i in lines.indices.reversed()) {
            val norm = normalize(lines[i].text)
            if (norm.isBlank()) continue

            val hasExcluded = excludedTotalKeywords.any { norm.contains(it) }
            val hasTotalKeyword = totalKeywords.any { norm.contains(it) } && !hasExcluded
            val hasMatchingPrice = detectedTotalKurus != null && lineContainsKurus(lines[i].text, detectedTotalKurus)

            val score = when {
                hasTotalKeyword && hasMatchingPrice -> 3
                hasTotalKeyword -> 2
                hasMatchingPrice && !hasExcluded -> 1
                else -> 0
            }

            if (score > bestScore) {
                bestScore = score
                bestIndex = i
            }
        }
        return bestIndex
    }

    private fun findBestProductLineIndex(
        lines: List<OcrLine>,
        item: ReceiptItem,
        usedIndices: Set<Int>,
    ): Int? {
        val normName = normalize(item.name)
        val nameTokens = normName.split(' ').filter { it.length >= 2 }
        if (nameTokens.isEmpty() && item.totalPriceKurus <= 0L) return null

        var bestIndex: Int? = null
        var bestScore = 0

        for (i in lines.indices) {
            if (i in usedIndices) continue
            val lineText = lines[i].text
            val normLine = normalize(lineText)
            if (normLine.isBlank()) continue

            var score = 0
            if (normName.isNotBlank() && normLine.contains(normName)) {
                score += 4
            } else if (nameTokens.isNotEmpty()) {
                val matchedTokens = nameTokens.count { normLine.contains(it) }
                if (matchedTokens == nameTokens.size) {
                    score += 3
                } else if (matchedTokens > 0 && matchedTokens * 2 >= nameTokens.size) {
                    score += 2
                }
            }

            if (item.totalPriceKurus > 0L && lineContainsKurus(lineText, item.totalPriceKurus)) {
                score += 2
            }

            if (score > bestScore && score >= 2) {
                bestScore = score
                bestIndex = i
            }
        }
        return bestIndex
    }

    private fun lineContainsKurus(text: String, targetKurus: Long): Boolean {
        if (targetKurus <= 0L) return false
        return priceRegex.findAll(text).any { match ->
            parseKurus(match.value) == targetKurus
        }
    }

    private fun parseKurus(raw: String): Long? {
        val normalized = raw.replace(',', '.')
        val parts = normalized.split('.')
        if (parts.size != 2) return null
        val whole = parts[0].toLongOrNull() ?: return null
        val fracStr = parts[1]
        val frac = when (fracStr.length) {
            1 -> (fracStr.toLongOrNull() ?: return null) * 10L
            2 -> fracStr.toLongOrNull() ?: return null
            else -> return null
        }
        return whole * 100L + frac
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
