package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrLine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrPoint
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Satır kümeleme sırasında aynı yatay hizada birleştirilen satır modeli.
 */
data class ClusteredRow(
    val boxes: List<OcrLine>,
    val rowText: String,
    val meanCenterY: Float,
    val minTop: Int,
    val maxBottom: Int
)

object ReceiptGeometryParser {

    private const val MAX_REASONABLE_PRICE_KURUS = 100_000_00L // 100.000 TL üzeri şüpheli
    private const val LOW_MLKIT_CONFIDENCE_THRESHOLD = 0.55f
    private const val MAX_DE_ROTATE_SKEW_DEGREES = 45.0f
    private const val MIN_ACTIVE_SKEW_DEGREES = 0.5f

    private val SPLIT_DECIMAL_REGEX = Regex("""(\d+)\s*([.,])\s*(\d{2})(?=\s|$|(?i:TRY|USD|EUR|GBP|TL|TI|T1)|[₺€$£¥*])""")
    private val DISCOUNT_MINUS_SPACE_REGEX = Regex("""([*\s]|^)-\s+(\d)""")
    private val DATE_TOKEN_REGEX = Regex("""^\d{2}[./]\d{2}[./]\d{2,4}$""")
    private val KDV_COLUMN_REGEX = Regex("""^(?:%?\s*(?:0|1|8|10|18|20)|[xX]\s*(?:0|1|8|10|18|20))$""")
    private val CURRENCY_EDGE_REGEX = Regex("""^(?:[*\s₺€$£¥\-]|(?i:TRY|USD|EUR|GBP|TL|TI|T1))+|(?:[*\s₺€$£¥\-]|(?i:TRY|USD|EUR|GBP|TL|TI|T1))+$""")

    private val CURRENCY_MARKER = Regex("""[₺€$£¥]|(?i)(?:^|[^A-Z])(?:TRY|USD|EUR|GBP|JPY|TL)(?=$|[^A-Z])""")

    private data class SkewSample(
        val angleDeg: Float,
        val weight: Float
    )

    private data class DerotatedGeometry(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val centerX: Float,
        val centerY: Float,
        val height: Float
    )

    private data class TotalCandidate(
        val rowIndex: Int,
        val price: ExtractedPrice
    )

    /**
     * Ham OCR kutularını eğiklik-bağımsız 2D kümeleme ve Regex tokenizer ile analiz ederek [ParsedReceipt] üretir.
     * Pure Kotlin sınıfıdır; Android framework bağımlılığı içermez.
     */
    fun parse(ocrResult: OcrResult): ParsedReceipt {
        if (ocrResult.lines.isEmpty()) {
            return ParsedReceipt()
        }

        val validLines = ocrResult.lines.filter { it.box != null && it.text.isNotBlank() }
        if (validLines.isEmpty()) {
            return ParsedReceipt(rawOcrText = ocrResult.fullText.ifBlank { null })
        }

        val thetaDeg = estimateSkewAngleDegrees(validLines)
        val (pivotX, pivotY) = resolveRotationPivot(validLines, ocrResult.imageWidth, ocrResult.imageHeight)

        // 1. Aşama: Eğiklik-Bağımsız Y-Ekseni Satır Kümeleme
        val clusteredRows = clusterLinesIntoRows(
            lines = ocrResult.lines,
            imageWidth = ocrResult.imageWidth,
            imageHeight = ocrResult.imageHeight
        )
        if (clusteredRows.isEmpty()) {
            return ParsedReceipt(rawOcrText = ocrResult.fullText.ifBlank { null })
        }

        // 2. Aşama: Başlık (Merchant Name) Sezgisel Çıkarımı
        val tableHeader = clusteredRows.indexOfFirst { ReceiptRowLabels.isTableHeader(it.rowText) }
        val merchantName = extractMerchantName(clusteredRows)

        // 3. Aşama: POS/Sadakat Alt Bilgi Sınırı ve Aritmetik Puanlamalı TOPLAM Tespiti
        val footerCutoff = findFooterCutoffIndex(clusteredRows, tableHeader + 1)
        val (detectedTotalKurus, totalRowIndex) = selectBestTotalCandidate(
            clusteredRows = clusteredRows,
            tableHeader = tableHeader,
            footerCutoff = footerCutoff,
            merchantName = merchantName,
            thetaDeg = thetaDeg,
            pivotX = pivotX,
            pivotY = pivotY
        )

        // 4. Aşama: Ürün Satırlarının Ayrıştırılması ve Multi-line Birleştirme
        val upperLimit = if (totalRowIndex != -1) totalRowIndex else footerCutoff
        val items = extractItems(
            clusteredRows = clusteredRows,
            tableHeader = tableHeader,
            upperLimit = upperLimit,
            merchantName = merchantName,
            thetaDeg = thetaDeg,
            pivotX = pivotX,
            pivotY = pivotY
        )

        return ParsedReceipt(
            merchantName = merchantName,
            receiptDate = null,
            items = items,
            detectedTotalKurus = detectedTotalKurus,
            rawOcrText = ocrResult.fullText.ifBlank { null }
        )
    }


    /**
     * Returns a crop only when both the item-table header and a financial summary are visible.
     * Coordinates stay in the original OCR image so regional results can replace the same area.
     */
    internal fun productTableCrop(ocr: OcrResult): OcrBox? {
        val rows = clusterLinesIntoRows(ocr.lines, ocr.imageWidth, ocr.imageHeight)
        val heading = rows.indexOfFirst { ReceiptRowLabels.isTableHeader(it.rowText) }
        if (heading < 0) return null
        val table = rows[heading]
        val summary = rows.drop(heading + 1).firstOrNull {
            ReceiptRowLabels.isSubtotal(it.rowText) || ReceiptTextTokenizer.isTotalLine(it.rowText)
        } ?: return null
        val boxes = table.boxes.mapNotNull { it.box }
        val height = table.maxBottom - table.minTop
        if (height <= 0 || boxes.isEmpty()) return null
        val left = (boxes.minOf { it.left } - height * 2).coerceAtLeast(0)
        val right = (boxes.maxOf { it.right } + height * 2).coerceAtMost(ocr.imageWidth)
        val top = table.maxBottom + height / 5
        val bottom = summary.minTop - height / 4
        if (right - left < height * 5 || bottom - top < height ||
            (bottom - top).toLong() * (right - left) > 2_000_000L
        ) return null
        return OcrBox(left, top, right, bottom)
    }

    private fun extractItems(
        clusteredRows: List<ClusteredRow>,
        tableHeader: Int,
        upperLimit: Int,
        merchantName: String?,
        thetaDeg: Float,
        pivotX: Float,
        pivotY: Float
    ): List<ReceiptItem> {
        val items = mutableListOf<ReceiptItem>()
        var i = tableHeader + 1
        var inSummary = false
        val safeUpper = upperLimit.coerceIn(0, clusteredRows.size)
        val amountHeading = clusteredRows.getOrNull(tableHeader)?.boxes?.asReversed()?.firstNotNullOfOrNull { line ->
            line.elements.lastOrNull { ReceiptRowLabels.isAmountHeading(it.text) }?.box
                ?: line.box?.takeIf { ReceiptRowLabels.isAmountHeading(line.text) }
        }

        while (i < safeUpper) {
            val currentRow = clusteredRows[i]
            val rawRowText = currentRow.rowText.trim()

            if (ReceiptRowLabels.isSubtotal(rawRowText)) {
                inSummary = true
                i++
                continue
            }
            val summaryDiscount = inSummary && ReceiptRowLabels.isDiscount(rawRowText)
            val summaryFee = inSummary && ReceiptRowLabels.isFee(rawRowText)
            if (ReceiptRowLabels.isNonProduct(rawRowText) ||
                ReceiptRowLabels.isTableHeader(rawRowText) ||
                (inSummary && !summaryDiscount && !summaryFee) ||
                (!summaryDiscount && ReceiptTextTokenizer.isBlacklistedHeaderOrFooter(
                    rawRowText, hasProductEvidence = CURRENCY_MARKER.containsMatchIn(rawRowText),
                )) ||
                ReceiptTextTokenizer.isTotalLine(rawRowText)
            ) {
                i++
                continue
            }

            // İşletme adı olarak seçilen başlık satırını ürün olarak işleme
            if (merchantName != null && ReceiptRowLabels.cleanName(rawRowText).equals(merchantName, ignoreCase = true)) {
                i++
                continue
            }

            val rowText = ReceiptRowLabels.cleanProductRow(
                buildRowTextForItemExtraction(currentRow, thetaDeg, pivotX, pivotY)
            )
            // Önce "2 x 140,00 = 280,00 KEBAP" gibi fiyatın ürün adından önce geldiği satırları kontrol et
            val directQtyName = ReceiptTextTokenizer.extractQuantityAndName(normalizeRowForPriceExtraction(rowText))
            val priceResult = if (directQtyName.explicitTotalKurus != null) {
                ExtractedPrice(directQtyName.explicitTotalKurus, "", false)
            } else {
                extractProductPrice(currentRow, rowText, thetaDeg, pivotX, pivotY, amountHeading)
            }

            if (priceResult != null) {
                val qtyName = if (directQtyName.explicitTotalKurus != null) {
                    directQtyName
                } else {
                    val nameAndQtyPart = removePriceFromRow(rowText, priceResult.rawToken)
                    ReceiptTextTokenizer.extractQuantityAndName(nameAndQtyPart)
                }

                val hasEnoughLetters = qtyName.name.count { it.isLetter() } >= 2 ||
                    ReceiptTextTokenizer.isKnownShortItemName(qtyName.name)
                if (qtyName.name.length >= 2 && hasEnoughLetters) {
                    val printedPrice = qtyName.explicitTotalKurus ?: priceResult.kurus
                    val finalPrice = if (summaryDiscount && printedPrice > 0) -printedPrice else printedPrice
                    val isDiscount = ReceiptTextTokenizer.isDiscountLine(qtyName.name) ||
                        ReceiptTextTokenizer.isDiscountLine(rowText)

                    val isInvalidZeroOrHuge = abs(finalPrice) > MAX_REASONABLE_PRICE_KURUS
                    val isUnexplainedNegative = finalPrice < 0L && !isDiscount
                    val isLowOcrConfidence = currentRow.boxes.any {
                        it.confidence != null && it.confidence > 0f && it.confidence < LOW_MLKIT_CONFIDENCE_THRESHOLD
                    }
                    val isShortAmbiguousName = qtyName.name.length <= 2 &&
                        !ReceiptTextTokenizer.isKnownShortItemName(qtyName.name)

                    val hasUncertainty = priceResult.correctionApplied ||
                        isInvalidZeroOrHuge ||
                        isUnexplainedNegative ||
                        isLowOcrConfidence ||
                        isShortAmbiguousName

                    val continuation = if (!inSummary && tableHeader >= 0 && i + 1 < safeUpper) {
                        wrappedName(currentRow, clusteredRows[i + 1])
                    } else {
                        null
                    }
                    items.add(
                        ReceiptItem(
                            name = listOfNotNull(qtyName.name, continuation).joinToString(" "),
                            quantity = qtyName.quantity,
                            totalPriceKurus = finalPrice,
                            confidenceWarning = hasUncertainty
                        )
                    )
                    if (continuation != null) i++
                }
                i++
            } else {
                // Fiyat bu satırda YOK. Çok satırlı ürün (multi-line item) kontrolü:
                if (!inSummary && i + 1 < safeUpper) {
                    val nextRow = clusteredRows[i + 1]
                    val nextRawText = nextRow.rowText.trim()
                    if (!ReceiptTextTokenizer.isTotalLine(nextRawText) &&
                        !ReceiptRowLabels.isSubtotal(nextRawText) &&
                        !ReceiptRowLabels.isDiscount(nextRawText) &&
                        !ReceiptRowLabels.isTableHeader(nextRawText) &&
                        !ReceiptRowLabels.isNonProduct(nextRawText) &&
                        !ReceiptTextTokenizer.isPosOrLoyaltyFooterCutoff(nextRawText)
                    ) {
                        val nextText = buildRowTextForItemExtraction(nextRow, thetaDeg, pivotX, pivotY)
                        val nextPriceResult = extractProductPrice(nextRow, nextText, thetaDeg, pivotX, pivotY, amountHeading)

                        if (nextPriceResult != null) {
                            val nextNamePart = removePriceFromRow(nextText, nextPriceResult.rawToken)
                            if (nextNamePart.count { it.isLetter() } >= 2 &&
                                ReceiptTextTokenizer.isBlacklistedHeaderOrFooter(nextRawText)
                            ) {
                                i++
                                continue
                            }
                            val nextQtyName = ReceiptTextTokenizer.extractQuantityAndName(nextNamePart)

                            // Devam satırı olması için ikinci satırın kendi müstakil ürün adı olmamalıdır
                            if (nextQtyName.name.isBlank() || nextQtyName.name.length <= 2) {
                                val firstQtyName = ReceiptTextTokenizer.extractQuantityAndName(rowText)
                                val combinedName = firstQtyName.name
                                val combinedQty = if (firstQtyName.quantity > 1) firstQtyName.quantity else nextQtyName.quantity
                                val hasCombinedLetters = combinedName.count { it.isLetter() } >= 2 ||
                                    ReceiptTextTokenizer.isKnownShortItemName(combinedName)
                                if (combinedName.length >= 2 && hasCombinedLetters) {
                                    val mergedPrice = nextQtyName.explicitTotalKurus ?: nextPriceResult.kurus
                                    items.add(
                                        ReceiptItem(
                                            name = combinedName,
                                            quantity = combinedQty,
                                            totalPriceKurus = mergedPrice,
                                            confidenceWarning = true // Multi-line birleştirme uyarısı
                                        )
                                    )
                                    i += 2
                                    continue
                                }
                            }
                        }
                    }
                }
                i++
            }
        }
        return items
    }

    private fun wrappedName(pricedRow: ClusteredRow, nextRow: ClusteredRow): String? {
        if (nextRow.boxes.size != 1 ||
            ReceiptTextTokenizer.isTotalLine(nextRow.rowText) ||
            ReceiptRowLabels.isSubtotal(nextRow.rowText) ||
            ReceiptRowLabels.isNonProduct(nextRow.rowText) ||
            ReceiptRowLabels.isDiscount(nextRow.rowText) ||
            ReceiptRowLabels.isFee(nextRow.rowText) ||
            extractPriceFromRow(nextRow.rowText, allowBareInteger = false, requirePriceSuffix = true) != null ||
            !nextRow.rowText.all { it.isLetter() || it.isWhitespace() || it in "&'’-" }
        ) return null

        val first = pricedRow.boxes.first().box ?: return null
        val continuation = nextRow.boxes.single().box ?: return null
        val indent = continuation.left - first.left
        val separation = nextRow.meanCenterY - pricedRow.meanCenterY
        return if (indent in 1..(first.height * 2) &&
            continuation.right <= first.right + first.height &&
            separation in 1f..(first.height * 1.9f)
        ) ReceiptRowLabels.cleanName(nextRow.rowText.trim()) else null
    }

    private fun extractProductPrice(
        row: ClusteredRow,
        text: String,
        thetaDeg: Float,
        pivotX: Float,
        pivotY: Float,
        amountHeading: OcrBox?,
    ): ExtractedPrice? {
        val segments = extractColumnSegments(row, thetaDeg, pivotX, pivotY)
        val right = row.boxes.maxOfOrNull { it.box?.right ?: 0 } ?: 0
        val aligned = amountHeading == null || right >= amountHeading.left - 2 * amountHeading.height
        val separatedPrice = aligned && segments.size > 1 &&
            ReceiptTextTokenizer.parsePriceKurus(segments.last()) != null
        return extractPriceFromRow(text, allowBareInteger = separatedPrice, requirePriceSuffix = true)
    }

    private fun findFooterCutoffIndex(clusteredRows: List<ClusteredRow>, start: Int): Int {
        var seenBodyContent = false
        for (i in start until clusteredRows.size) {
            val rowText = clusteredRows[i].rowText.trim()
            if (seenBodyContent && ReceiptTextTokenizer.isPosOrLoyaltyFooterCutoff(rowText)) {
                return i
            }
            val normalized = ReceiptTextTokenizer.normalizeForComparison(rowText)
            if ((!ReceiptTextTokenizer.isBlacklistedHeaderOrFooter(rowText) && extractPriceFromRow(rowText) != null) ||
                ReceiptTextTokenizer.isTotalLine(rowText) ||
                normalized.contains("ARA TOPLAM")
            ) {
                seenBodyContent = true
            }
        }
        return clusteredRows.size
    }

    private fun selectBestTotalCandidate(
        clusteredRows: List<ClusteredRow>,
        tableHeader: Int,
        footerCutoff: Int,
        merchantName: String?,
        thetaDeg: Float,
        pivotX: Float,
        pivotY: Float
    ): Pair<Long?, Int> {
        val primaryCandidates = mutableListOf<TotalCandidate>()
        for (i in tableHeader + 1 until footerCutoff) {
            val row = clusteredRows[i]
            if (ReceiptTextTokenizer.isTotalLine(row.rowText)) {
                val price = extractPriceFromRow(row.rowText)
                if (price != null && price.kurus >= 0L) {
                    primaryCandidates.add(TotalCandidate(i, price))
                }
            }
        }

        val candidates = if (primaryCandidates.isNotEmpty()) {
            primaryCandidates
        } else {
            val fallbackCandidates = mutableListOf<TotalCandidate>()
            for (i in footerCutoff until clusteredRows.size) {
                val row = clusteredRows[i]
                if (ReceiptTextTokenizer.isTotalLine(row.rowText) && !hasLoyaltyContext(clusteredRows, i)) {
                    val price = extractPriceFromRow(row.rowText)
                    if (price != null && price.kurus >= 0L) {
                        fallbackCandidates.add(TotalCandidate(i, price))
                    }
                }
            }
            fallbackCandidates
        }

        if (candidates.isEmpty()) return null to -1
        if (candidates.size == 1) return candidates[0].price.kurus to candidates[0].rowIndex

        var bestCandidate = candidates[0]
        var bestScore = Int.MIN_VALUE

        for (candidate in candidates) {
            val idx = candidate.rowIndex
            val priceKurus = candidate.price.kurus
            val tentativeItems = extractItems(
                clusteredRows = clusteredRows,
                tableHeader = tableHeader,
                upperLimit = idx,
                merchantName = merchantName,
                thetaDeg = thetaDeg,
                pivotX = pivotX,
                pivotY = pivotY
            )
            val tentativeSum = tentativeItems.sumOf { it.totalPriceKurus }

            var score = idx // Eşitlik halinde en alttaki toplam tercih edilir
            if (tentativeItems.isNotEmpty()) {
                val tolerance = max(100L, priceKurus / 20L)
                if (tentativeSum == priceKurus) {
                    score += 1000
                } else if (abs(tentativeSum - priceKurus) <= tolerance) {
                    score += 300
                }
            }

            if (hasLoyaltyContext(clusteredRows, idx)) {
                score -= 500
            }

            val normRow = ReceiptTextTokenizer.normalizeForComparison(clusteredRows[idx].rowText)
            if (normRow.contains("GENEL TOPLAM") || normRow.contains("ODENECEK")) {
                score += 100
            }

            if (score > bestScore) {
                bestScore = score
                bestCandidate = candidate
            }
        }

        return bestCandidate.price.kurus to bestCandidate.rowIndex
    }

    private fun hasLoyaltyContext(clusteredRows: List<ClusteredRow>, idx: Int): Boolean {
        val start = max(0, idx - 1)
        val end = min(clusteredRows.lastIndex, idx + 1)
        for (j in start..end) {
            val norm = ReceiptTextTokenizer.normalizeForComparison(clusteredRows[j].rowText)
            if (norm.contains("PUAN") ||
                norm.contains("KAZANILAN") ||
                norm.contains("MAXI") ||
                norm.contains("CHIPPARA") ||
                norm.contains("KART")
            ) {
                return true
            }
        }
        return false
    }

    /**
     * Kutuları eğiklik açısına göre ters döndürülmüş dikey merkezlerine göre sıralar ve
     * dinamik satır yüksekliği toleransıyla yatay satırlara kümeler.
     */
    fun clusterLinesIntoRows(
        lines: List<OcrLine>,
        imageWidth: Int = 0,
        imageHeight: Int = 0
    ): List<ClusteredRow> {
        val validLines = lines.filter { it.box != null && it.text.isNotBlank() }
        if (validLines.isEmpty()) return emptyList()

        val thetaDeg = estimateSkewAngleDegrees(validLines)
        val (pivotX, pivotY) = resolveRotationPivot(validLines, imageWidth, imageHeight)

        val entries = validLines.map { line ->
            line to derotateLineGeometry(line, thetaDeg, pivotX, pivotY)
        }.sortedBy { it.second.centerY }

        val medianLineHeight = computeMedian(entries.map { it.second.height }).coerceAtLeast(8f)

        class MutableRowCluster(
            val items: MutableList<Pair<OcrLine, DerotatedGeometry>>,
            var minTopD: Float,
            var maxBottomD: Float,
            var totalCenterY: Float,
            var minTopRaw: Int,
            var maxBottomRaw: Int
        ) {
            val meanCenterY: Float get() = totalCenterY / items.size
            val heightD: Float get() = max(1f, maxBottomD - minTopD)

            fun addLine(pair: Pair<OcrLine, DerotatedGeometry>) {
                val (line, geom) = pair
                val rawBox = line.box!!
                items.add(pair)
                minTopD = min(minTopD, geom.top)
                maxBottomD = max(maxBottomD, geom.bottom)
                totalCenterY += geom.centerY
                minTopRaw = min(minTopRaw, rawBox.top)
                maxBottomRaw = max(maxBottomRaw, rawBox.bottom)
            }
        }

        val clusters = mutableListOf<MutableRowCluster>()

        for (pair in entries) {
            val geom = pair.second
            var matchedCluster: MutableRowCluster? = null
            var bestCenterDiff = Float.MAX_VALUE

            for (cluster in clusters) {
                val clusterRefH = min(cluster.heightD, medianLineHeight * 1.8f)
                val centerDiff = abs(geom.centerY - cluster.meanCenterY)
                val verticalOverlap = max(0f, min(cluster.maxBottomD, geom.bottom) - max(cluster.minTopD, geom.top))
                val minH = min(clusterRefH, geom.height)

                val isCenterClose = centerDiff <= max(0.55f * max(clusterRefH, geom.height), 0.45f * medianLineHeight)
                val isOverlapSignificant = minH > 0f && (verticalOverlap / minH) >= 0.40f

                if ((isCenterClose || isOverlapSignificant) && centerDiff < bestCenterDiff) {
                    matchedCluster = cluster
                    bestCenterDiff = centerDiff
                }
            }

            if (matchedCluster != null) {
                matchedCluster.addLine(pair)
            } else {
                val rawBox = pair.first.box!!
                clusters.add(
                    MutableRowCluster(
                        items = mutableListOf(pair),
                        minTopD = geom.top,
                        maxBottomD = geom.bottom,
                        totalCenterY = geom.centerY,
                        minTopRaw = rawBox.top,
                        maxBottomRaw = rawBox.bottom
                    )
                )
            }
        }

        return clusters
            .sortedBy { it.meanCenterY }
            .map { cluster ->
                val sortedPairs = cluster.items.sortedBy { it.second.left }
                val sortedLines = sortedPairs.map { it.first }
                val combinedText = sortedLines.joinToString(" ") { it.text.trim() }
                ClusteredRow(
                    boxes = sortedLines,
                    rowText = combinedText,
                    meanCenterY = cluster.meanCenterY,
                    minTop = cluster.minTopRaw,
                    maxBottom = cluster.maxBottomRaw
                )
            }
    }

    private fun buildRowTextForItemExtraction(
        row: ClusteredRow,
        thetaDeg: Float,
        pivotX: Float,
        pivotY: Float
    ): String {
        val segments = extractColumnSegments(row, thetaDeg, pivotX, pivotY)
        if (segments.size < 3 || ReceiptTextTokenizer.isDiscountLine(row.rowText)) {
            return if (segments.size >= 2) segments.joinToString(" ") else row.rowText.trim()
        }

        val filtered = mutableListOf<String>()
        for (idx in segments.indices) {
            val seg = segments[idx].trim()
            val isMiddle = idx in 1 until segments.lastIndex
            if (isMiddle && KDV_COLUMN_REGEX.matches(seg)) {
                continue
            }
            filtered.add(seg)
        }
        return filtered.joinToString(" ")
    }

    internal fun extractColumnSegments(
        row: ClusteredRow,
        thetaDeg: Float = 0f,
        pivotX: Float = 0f,
        pivotY: Float = 0f
    ): List<String> {
        data class ElementGeom(
            val text: String,
            val geom: DerotatedGeometry
        )

        val elementGeoms = mutableListOf<ElementGeom>()
        for (line in row.boxes) {
            if (line.elements.isNotEmpty()) {
                for (el in line.elements) {
                    val elBox = el.box ?: continue
                    if (el.text.isBlank()) continue
                    elementGeoms.add(
                        ElementGeom(
                            text = el.text.trim(),
                            geom = derotateBoxOrCorners(elBox, el.cornerPoints, thetaDeg, pivotX, pivotY)
                        )
                    )
                }
            } else {
                val lineBox = line.box ?: continue
                if (line.text.isBlank()) continue
                elementGeoms.add(
                    ElementGeom(
                        text = line.text.trim(),
                        geom = derotateBoxOrCorners(lineBox, line.cornerPoints, thetaDeg, pivotX, pivotY)
                    )
                )
            }
        }

        if (elementGeoms.size <= 1) {
            return listOf(row.rowText.trim())
        }

        val sorted = elementGeoms.sortedBy { it.geom.left }
        val hMed = computeMedian(sorted.map { it.geom.height }).coerceAtLeast(8f)
        val charWidth = 0.55f * hMed
        val gapThreshold = max(1.6f * hMed, 2.8f * charWidth)

        val segments = mutableListOf<String>()
        val currentTokens = mutableListOf(sorted[0].text)
        var prevRight = sorted[0].geom.right

        for (i in 1 until sorted.size) {
            val current = sorted[i]
            val gap = current.geom.left - prevRight
            if (gap > gapThreshold) {
                segments.add(currentTokens.joinToString(" "))
                currentTokens.clear()
            }
            currentTokens.add(current.text)
            prevRight = max(prevRight, current.geom.right)
        }
        if (currentTokens.isNotEmpty()) {
            segments.add(currentTokens.joinToString(" "))
        }
        return segments
    }

    private fun estimateSkewAngleDegrees(lines: List<OcrLine>): Float {
        val samples = lines.mapNotNull { line ->
            val box = line.box ?: return@mapNotNull null
            val angle = line.angleDegrees?.takeIf { it.isFinite() && abs(it) <= MAX_DE_ROTATE_SKEW_DEGREES }
                ?: deriveAngleFromCorners(line.cornerPoints)?.takeIf { abs(it) <= MAX_DE_ROTATE_SKEW_DEGREES }
                ?: return@mapNotNull null
            SkewSample(angleDeg = angle, weight = max(1f, box.width.toFloat()))
        }

        if (samples.isEmpty()) return 0f

        val sorted = samples.sortedBy { it.angleDeg }
        val totalWeight = sorted.sumOf { it.weight.toDouble() }
        if (totalWeight <= 0.0) return 0f

        val target = totalWeight / 2.0
        var cumulative = 0.0
        var medianAngle = sorted.last().angleDeg
        for (sample in sorted) {
            cumulative += sample.weight.toDouble()
            if (cumulative >= target) {
                medianAngle = sample.angleDeg
                break
            }
        }

        return if (abs(medianAngle) < MIN_ACTIVE_SKEW_DEGREES) 0f else medianAngle
    }

    private fun deriveAngleFromCorners(cornerPoints: List<OcrPoint>): Float? {
        if (cornerPoints.size < 4) return null
        val dx = (cornerPoints[1].x - cornerPoints[0].x).toFloat()
        val dy = (cornerPoints[1].y - cornerPoints[0].y).toFloat()
        if (hypot(dx.toDouble(), dy.toDouble()) < 20.0 || abs(dx) < 10f) return null
        return Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    }

    private fun resolveRotationPivot(
        lines: List<OcrLine>,
        imageWidth: Int,
        imageHeight: Int
    ): Pair<Float, Float> {
        if (imageWidth > 0 && imageHeight > 0) {
            return (imageWidth / 2f) to (imageHeight / 2f)
        }
        var minL = Int.MAX_VALUE
        var minT = Int.MAX_VALUE
        var maxR = Int.MIN_VALUE
        var maxB = Int.MIN_VALUE
        for (line in lines) {
            val box = line.box ?: continue
            minL = min(minL, box.left)
            minT = min(minT, box.top)
            maxR = max(maxR, box.right)
            maxB = max(maxB, box.bottom)
        }
        return if (minL <= maxR && minT <= maxB) {
            ((minL + maxR) / 2f) to ((minT + maxB) / 2f)
        } else {
            0f to 0f
        }
    }

    private fun derotateLineGeometry(
        line: OcrLine,
        thetaDeg: Float,
        pivotX: Float,
        pivotY: Float
    ): DerotatedGeometry {
        return derotateBoxOrCorners(line.box!!, line.cornerPoints, thetaDeg, pivotX, pivotY)
    }

    private fun derotateBoxOrCorners(
        box: OcrBox,
        cornerPoints: List<OcrPoint>,
        thetaDeg: Float,
        pivotX: Float,
        pivotY: Float
    ): DerotatedGeometry {
        if (abs(thetaDeg) < MIN_ACTIVE_SKEW_DEGREES) {
            return DerotatedGeometry(
                left = box.left.toFloat(),
                top = box.top.toFloat(),
                right = box.right.toFloat(),
                bottom = box.bottom.toFloat(),
                centerX = box.centerX,
                centerY = box.centerY,
                height = max(1f, box.height.toFloat())
            )
        }

        val thetaRad = Math.toRadians(thetaDeg.toDouble())
        val cosT = cos(thetaRad).toFloat()
        val sinT = sin(thetaRad).toFloat()

        if (cornerPoints.size >= 4) {
            var minX = Float.MAX_VALUE
            var minY = Float.MAX_VALUE
            var maxX = -Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            for (pt in cornerPoints) {
                val dx = pt.x - pivotX
                val dy = pt.y - pivotY
                val rx = pivotX + dx * cosT + dy * sinT
                val ry = pivotY - dx * sinT + dy * cosT
                minX = min(minX, rx)
                minY = min(minY, ry)
                maxX = max(maxX, rx)
                maxY = max(maxY, ry)
            }
            val height = max(1f, maxY - minY)
            return DerotatedGeometry(
                left = minX,
                top = minY,
                right = maxX,
                bottom = maxY,
                centerX = (minX + maxX) / 2f,
                centerY = (minY + maxY) / 2f,
                height = height
            )
        }

        val dx = box.centerX - pivotX
        val dy = box.centerY - pivotY
        val dcx = pivotX + dx * cosT + dy * sinT
        val dcy = pivotY - dx * sinT + dy * cosT
        val halfW = box.width / 2f
        val halfH = max(0.5f, box.height / 2f)
        return DerotatedGeometry(
            left = dcx - halfW,
            top = dcy - halfH,
            right = dcx + halfW,
            bottom = dcy + halfH,
            centerX = dcx,
            centerY = dcy,
            height = max(1f, box.height.toFloat())
        )
    }

    private fun computeMedian(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]) / 2f
        }
    }

    private data class ExtractedPrice(
        val kurus: Long,
        val rawToken: String,
        val correctionApplied: Boolean
    )

    private fun normalizeRowForPriceExtraction(rowText: String): String {
        var normalizedRow = rowText.trim().replace('−', '-')
            .replace(SPLIT_DECIMAL_REGEX, "$1$2$3")
        if (ReceiptTextTokenizer.isDiscountLine(normalizedRow)) {
            normalizedRow = normalizedRow
                .replace(DISCOUNT_MINUS_SPACE_REGEX, "$1-$2")
                .replace(Regex("""(\d+[.,]\d{2})\s+-(\s|$)"""), "-$1$2")
        }
        return normalizedRow
    }

    private fun extractPriceFromRow(
        rowText: String,
        allowBareInteger: Boolean = true,
        requirePriceSuffix: Boolean = false,
    ): ExtractedPrice? {
        val normalizedRow = normalizeRowForPriceExtraction(rowText)
        val tokens = normalizedRow.split(Regex("""\s+""")).filter { it.isNotBlank() }

        // Fiyat fişlerde her zaman sağ taraftadır, sondan başa doğru tara
        for (idx in tokens.indices.reversed()) {
            val token = tokens[idx]
            // "% 30" gibi yüzde oranındaki sayıyı fiyat sanma
            if (idx > 0 && tokens[idx - 1] == "%") {
                continue
            }
            // Tarih (25.11.2026), saat (19:42) veya seri no (1761/004/312) desenlerini fiyat sanma
            if (token.contains(":") || token.contains("/") || token.contains("#") ||
                DATE_TOKEN_REGEX.matches(token)
            ) {
                continue
            }

            val trailing = tokens.subList(idx + 1, tokens.size)
            val suffixIsCurrency = trailing.all { it.replace(CURRENCY_EDGE_REGEX, "").isBlank() }
            val suffixIsNoisyCurrency = trailing.size == 1 && trailing.single() in setOf("T", "I", "L", "S")
            if (requirePriceSuffix && !suffixIsCurrency && !suffixIsNoisyCurrency) continue
            val explicitCurrency = CURRENCY_MARKER.containsMatchIn(token) ||
                trailing.any { CURRENCY_MARKER.containsMatchIn(it) }
            val core = token.replace(CURRENCY_EDGE_REGEX, "").trim()
            val digitCount = core.count { it.isDigit() }
            val sepCount = core.count { it == ',' || it == '.' }

            // Ayırıcısız tamsayı (örn: "500 ML SU" veya "CALVE 2 LI SET") ürün adının ortasında ise fiyat değildir;
            // yalnızca satırın en sağında (veya sadece para birimi sembolü öncesi) ise fiyat kabul edilir.
            if (sepCount == 0) {
                if (digitCount >= 5) continue
                if (!suffixIsCurrency || (!allowBareInteger && !explicitCurrency)) continue
            }
            if (digitCount > 8) {
                continue
            }
            // "192.707.404" gibi birden fazla ayırıcı olup sonunda 2 ondalık bulunmayan seri numaralarını reddet
            if (sepCount >= 2) {
                val lastSepIdx = max(core.lastIndexOf(','), core.lastIndexOf('.'))
                val trailingDecimals = if (lastSepIdx != -1) core.substring(lastSepIdx + 1) else ""
                if (trailingDecimals.length != 2) {
                    continue
                }
            }

            val parsed = ReceiptTextTokenizer.parsePriceKurus(token)
            if (parsed != null) {
                return ExtractedPrice(parsed.kurus, token, parsed.correctionApplied)
            }
        }
        return null
    }

    private fun removePriceFromRow(rowText: String, priceToken: String): String {
        val normalizedRow = normalizeRowForPriceExtraction(rowText)
        if (priceToken.isEmpty()) return normalizedRow
        val lastIdx = normalizedRow.lastIndexOf(priceToken)
        return if (lastIdx != -1) {
            val before = normalizedRow.substring(0, lastIdx).trim()
            val after = normalizedRow.substring(lastIdx + priceToken.length).trim()
                .replace(CURRENCY_EDGE_REGEX, "")
                .trim()
            val hasMeaningfulAfter = after.count { it.isLetter() } >= 2
            when {
                before.isNotBlank() && hasMeaningfulAfter -> "$before $after"
                before.isNotBlank() -> before
                hasMeaningfulAfter -> after
                else -> ""
            }
        } else {
            normalizedRow.replace(priceToken, "").trim()
        }
    }

    private fun extractMerchantName(rows: List<ClusteredRow>): String? {
        val orderHeading = rows.take(6).indexOfFirst { ReceiptRowLabels.isOrderHeading(it.rowText) }
        val headerIndices = if (orderHeading > 0) (orderHeading - 1 downTo 0) else (0 until min(3, rows.size))
        for (i in headerIndices) {
            val text = rows[i].rowText.trim()
            if (ReceiptRowLabels.isNonProduct(text) || ReceiptRowLabels.isTableHeader(text)) continue
            if (!ReceiptTextTokenizer.isBlacklistedHeaderOrFooter(text) &&
                !ReceiptTextTokenizer.isTotalLine(text) &&
                extractPriceFromRow(text) == null &&
                text.length >= 3 &&
                text.count { it.isLetter() } >= 3
            ) {
                // Eğer bir sonraki satır sadece adet/fiyat ise, bu satır bir yemektir (multi-line item), restoran adı değildir!
                if (i + 1 < rows.size) {
                    val nextRow = rows[i + 1]
                    val nextPrice = extractPriceFromRow(nextRow.rowText)
                    if (nextPrice != null) {
                        val nextName = removePriceFromRow(nextRow.rowText, nextPrice.rawToken)
                        val nextQty = ReceiptTextTokenizer.extractQuantityAndName(nextName)
                        if (nextQty.name.isBlank() || nextQty.name.length <= 2) {
                            continue
                        }
                    }
                }
                return ReceiptRowLabels.cleanName(text)
            }
        }
        return null
    }
}
