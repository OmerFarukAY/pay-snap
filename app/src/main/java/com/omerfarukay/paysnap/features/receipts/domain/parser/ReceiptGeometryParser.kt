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

    private val printedQuantityUnit = Regex(
        """^(\d{1,2})(?:[.,]0{1,3})?\s*(?:ADT\.?|ADET|PCS)\s*[xX×]\s*([*₺]?\s*[0-9]+[.,][0-9]{2})(?:\s*(?:TL|TRY|₺))?$""",
        RegexOption.IGNORE_CASE,
    )

    private val abbreviatedSubtotal = Regex(
        """^ARA\s+TOP(?:LAM)?[.:]?\s+[*₺]?\s*\d+[.,]\d{2}(?:\s*(?:TL|TRY|₺))?$""",
    )
    private val itemDiscountHeading = Regex("""^URUN INDIRIMLERI\s*:?$""")
    private val signedItemDiscount = Regex("""^(.+?)\s+([*₺]?\d+[.,]\d{2})\s*-\s*D$""", RegexOption.IGNORE_CASE)

    private const val labVariation = 3
    private val usePrintedQuantities: Boolean get() = labVariation and 1 != 0
    private val useScopedDiscounts: Boolean get() = labVariation and 2 != 0

    private const val MAX_REASONABLE_PRICE_KURUS = 100_000_00L // 100.000 TL üzeri şüpheli
    private const val LOW_MLKIT_CONFIDENCE_THRESHOLD = 0.55f
    private const val MAX_DE_ROTATE_SKEW_DEGREES = 45.0f
    private const val MIN_ACTIVE_SKEW_DEGREES = 0.5f

    private val SPLIT_DECIMAL_REGEX = Regex("""(\d+)\s*([.,])\s*(\d{2})(?=\s|$|(?i:TRY|USD|EUR|GBP|TL|TI|T1)|[₺€$£¥*])""")
    private val DISCOUNT_MINUS_SPACE_REGEX = Regex("""([*\s]|^)-\s+(\d)""")
    private val DATE_TOKEN_REGEX = Regex("""^\d{2}[./]\d{2}[./]\d{2,4}$""")
    private val KDV_COLUMN_REGEX = Regex("""^(?:[%$§&sS]?\s*(?:0|1|8|10|18|20)|[xX]\s*(?:0|1|8|10|18|20))$""")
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
    fun parse(ocrResult: OcrResult): ParsedReceipt = inspect(ocrResult).parsed

    internal fun inspect(ocrResult: OcrResult, trace: LabTrace? = null): ReceiptRead {
        if (ocrResult.lines.isEmpty()) {
            return ReceiptRead(ocrResult, ParsedReceipt(requiresOcrReview = true))
        }

        val validLines = ocrResult.lines.filter { it.box != null && it.text.isNotBlank() }
        if (validLines.isEmpty()) {
            return ReceiptRead(ocrResult, ParsedReceipt(rawOcrText = ocrResult.fullText.ifBlank { null }, requiresOcrReview = true))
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
            return ReceiptRead(ocrResult, ParsedReceipt(rawOcrText = ocrResult.fullText.ifBlank { null }, requiresOcrReview = true))
        }

        // 2. Aşama: Başlık (Merchant Name) Sezgisel Çıkarımı
        val tableHeader = clusteredRows.indexOfFirst { ReceiptRowLabels.isTableHeader(it.rowText) }
        val merchantName = extractMerchantName(clusteredRows)

        // 3. Aşama: POS/Sadakat Alt Bilgi Sınırı ve Aritmetik Puanlamalı TOPLAM Tespiti
        val footerCutoff = findFooterCutoffIndex(clusteredRows, tableHeader + 1)
        val totalCandidate = selectBestTotalCandidate(
            clusteredRows = clusteredRows,
            tableHeader = tableHeader,
            footerCutoff = footerCutoff,
            merchantName = merchantName,
            thetaDeg = thetaDeg,
            pivotX = pivotX,
            pivotY = pivotY
        )

        val detectedTotalKurus = totalCandidate?.price?.kurus
        val totalRowIndex = totalCandidate?.rowIndex ?: -1
        val uncertainTotal = totalCandidate?.price?.correctionApplied == true

        // 4. Aşama: Ürün Satırlarının Ayrıştırılması ve Multi-line Birleştirme
        val upperLimit = if (totalRowIndex != -1) totalRowIndex else footerCutoff
        trace?.let { log ->
            log.header = tableHeader
            log.upper = upperLimit
            clusteredRows.forEachIndexed { id, row ->
                val words = labWords(row, thetaDeg, pivotX, pivotY)
                log.rows += LabRow(id, words, labAmounts(words),
                    when {
                        id <= tableHeader -> "before_table"
                        id >= upperLimit -> "summary_or_beyond"
                        hasSubtotal(row) -> "subtotal"
                        ReceiptRowLabels.isNonProduct(row.rowText) -> "non_product_role"
                        else -> "body"
                    })
            }
        }
        val items = extractItems(
            clusteredRows = clusteredRows,
            tableHeader = tableHeader,
            upperLimit = upperLimit,
            merchantName = merchantName,
            thetaDeg = thetaDeg,
            pivotX = pivotX,
            pivotY = pivotY,
            trace = trace,
        )

        val itemStart = tableHeader + 1
        val summaryRows = clusteredRows.subList(itemStart.coerceAtMost(upperLimit), upperLimit)
        val scopedSubtotal = if (useScopedDiscounts) scopedDiscountSubtotal(summaryRows) else -1
        val subtotalIndex = summaryRows.indexOfFirst(::hasSubtotal).takeIf { it >= 0 } ?: scopedSubtotal
        val adjustmentRows = summaryRows.withIndex().filter { (index, row) ->
            isSummaryAdjustment(summaryRows, index, subtotalIndex)
        }
        val unresolvedAdjustments = adjustmentRows.count { (_, row) ->
            val text = buildRowTextForItemExtraction(row, thetaDeg, pivotX, pivotY)
            extractProductPrice(row, text, thetaDeg, pivotX, pivotY, amountHeading = null) == null
        }
        val unresolvedScopedDiscount = scopedSubtotal >= 0 &&
            summaryRows.drop(scopedSubtotal + 2).takeWhile { !ReceiptRowLabels.isTax(it.rowText) }
                .any { signedItemDiscount.matches(normalizeRowForPriceExtraction(it.rowText)) &&
                    signedStoreDiscount(it, items) == null }
        val subtotal = summaryRows.getOrNull(subtotalIndex)?.let { extractPriceFromRow(it.rowText)?.kurus }
        val subtotalContradicted = if (subtotal != null) {
            val beforeSubtotal = if (adjustmentRows.any { it.index > subtotalIndex }) {
                extractItems(clusteredRows, tableHeader, itemStart + subtotalIndex, merchantName, thetaDeg, pivotX, pivotY)
            } else items
            val gross = beforeSubtotal.filter { it.totalPriceKurus >= 0 }.sumOf { it.totalPriceKurus }
            beforeSubtotal.any { it.totalPriceKurus >= 0 } &&
                subtotal != gross && subtotal != beforeSubtotal.sumOf { it.totalPriceKurus }
        } else false
        val competingTotals = clusteredRows.subList(itemStart.coerceAtMost(footerCutoff), footerCutoff)
            .filter { !ReceiptRowLabels.isDiscount(it.rowText) && ReceiptTextTokenizer.isTotalLine(it.rowText) }
            .mapNotNull { extractPriceFromRow(it.rowText)?.kurus }
            .distinct().size > 1
        val body = if (subtotalIndex >= 0) summaryRows.take(subtotalIndex) else summaryRows
        val unpricedProducts = body.count { row ->
            ReceiptRowLabels.hasExplicitQuantity(ReceiptRowLabels.cleanProductRow(row.rowText)) &&
                ReceiptTextTokenizer.extractQuantityAndName(row.rowText).explicitTotalKurus == null &&
                !ReceiptRowLabels.isNonProduct(row.rowText) &&
                extractProductPrice(row, buildRowTextForItemExtraction(row, thetaDeg, pivotX, pivotY),
                    thetaDeg, pivotX, pivotY, amountHeading = null) == null
        }
        val parsed = ParsedReceipt(
            merchantName = merchantName,
            items = items,
            detectedTotalKurus = detectedTotalKurus,
            rawOcrText = ocrResult.fullText.ifBlank { null },
            requiresOcrReview = ocrResult.requiresReview || unresolvedScopedDiscount || unresolvedAdjustments > 0 || competingTotals || uncertainTotal ||
                subtotalContradicted || unpricedProducts > 0 || items.any { it.confidenceWarning },
        )
        return ReceiptRead(
            ocr = ocrResult,
            parsed = parsed,
            productRegion = productTableCrop(ocrResult, clusteredRows, tableHeader, body, merchantName),
            summaryRegion = summaryCrop(ocrResult, clusteredRows, itemStart, upperLimit, adjustmentRows.map { it.index }),
            missingAdjustments = unresolvedAdjustments,
            unpricedProductRows = unpricedProducts,
            ambiguousTotal = competingTotals || uncertainTotal,
            subtotalMismatch = subtotalContradicted,
            printedSubtotalKurus = subtotal,
        )
    }

    /**
     * An independently read subtotal can restore the boundary without substituting any
     * product text. Both passes must read the amount in the same physical row.
     */
    internal fun corroborateSubtotal(current: ReceiptRead, enhanced: ReceiptRead): OcrResult? {
        if (current.printedSubtotalKurus != null || current.products.size <= enhanced.products.size) return null
        val amount = enhanced.printedSubtotalKurus ?: return null
        val total = current.parsed.detectedTotalKurus ?: return null
        if (enhanced.parsed.detectedTotalKurus != total || !enhanced.subtotalSupported) return null

        val evidence = clusterLinesIntoRows(enhanced.ocr.lines, enhanced.ocr.imageWidth, enhanced.ocr.imageHeight)
            .singleOrNull { hasSubtotal(it) && extractPriceFromRow(it.rowText)?.kurus == amount } ?: return null
        val base = current.ocr
        val rows = clusterLinesIntoRows(base.lines, base.imageWidth, base.imageHeight)
        val bounds = evidence.boxes.mapNotNull { it.box }
        if (bounds.isEmpty()) return null
        val first = bounds.first()
        val last = bounds.last()
        val tolerance = max(first.height, last.height)
        val original = rows.singleOrNull { row ->
            val left = row.boxes.firstOrNull()?.box ?: return@singleOrNull false
            val right = row.boxes.lastOrNull()?.box ?: return@singleOrNull false
            abs(row.meanCenterY - evidence.meanCenterY) <= tolerance / 2f &&
                abs(left.left - first.left) <= tolerance && abs(right.right - last.right) <= tolerance &&
                !ReceiptTextTokenizer.isTotalLine(row.rowText) &&
                extractPriceFromRow(row.rowText)?.kurus == amount
        } ?: return null
        val replaced = original.boxes.toSet()
        val lines = (base.lines.filterNot { it in replaced } + evidence.boxes)
            .sortedBy { it.box?.top ?: Int.MAX_VALUE }
        val blocks = base.blocks.mapNotNull { block ->
            val retained = block.lines.filterNot { it in replaced }
            if (retained.isEmpty()) null else block.copy(lines = retained, text = retained.joinToString("\n") { it.text })
        } + com.omerfarukay.paysnap.features.receipts.domain.model.OcrBlock(
            evidence.rowText, evidence.boxes, null,
        )
        val candidate = base.copy(lines = lines, blocks = blocks, fullText = lines.joinToString("\n") { it.text })
        val validated = inspect(candidate)
        return candidate.takeIf {
            validated.printedSubtotalKurus == amount && validated.subtotalSupported &&
                validated.parsed.detectedTotalKurus == total &&
                validated.adjustments.map { it.name to it.totalPriceKurus } ==
                current.adjustments.map { it.name to it.totalPriceKurus } &&
                validated.products.isNotEmpty() && validated.products.size < current.products.size
        }
    }

    private fun hasSubtotal(row: ClusteredRow): Boolean =
        ReceiptRowLabels.isSubtotal(row.rowText) || row.boxes.any { ReceiptRowLabels.isSubtotal(it.text) }

    private fun isSummaryAdjustment(rows: List<ClusteredRow>, index: Int, subtotalIndex: Int): Boolean {
        val row = rows[index]
        if (!ReceiptRowLabels.isDiscount(row.rowText) && !ReceiptRowLabels.isFee(row.rowText) &&
            row.boxes.none { ReceiptRowLabels.isDiscount(it.text) || ReceiptRowLabels.isFee(it.text) }
        ) return false
        if (subtotalIndex >= 0 && index > subtotalIndex) return true

        // A discount without a subtotal is a summary row only beside the final total, or
        // followed exclusively by other explicit adjustments or tax lines.
        return rows.drop(index + 1).all {
            ReceiptRowLabels.isDiscount(it.rowText) || ReceiptRowLabels.isFee(it.rowText) ||
                ReceiptRowLabels.isTax(it.rowText)
        }
    }

    private fun productTableCrop(
        ocr: OcrResult,
        rows: List<ClusteredRow>,
        heading: Int,
        body: List<ClusteredRow>,
        merchant: String?,
    ): OcrBox? {
        if (heading < 0) {
            val priced = body.filter {
                it.rowText != merchant && !ReceiptRowLabels.isNonProduct(it.rowText) &&
                    !ReceiptRowLabels.isDiscount(it.rowText) &&
                    extractPriceFromRow(it.rowText, allowBareInteger = false, requirePriceSuffix = true) != null
            }
            // Without a header, require multiple independent price rows to anchor the crop.
            if (priced.size < 2) return null
            return boundedRegion(ocr, priced, padding = 1)
        }
        val table = rows[heading]
        val summary = rows.drop(heading + 1).firstOrNull {
            hasSubtotal(it) || ReceiptTextTokenizer.isTotalLine(it.rowText)
        } ?: return null
        val boxes = table.boxes.mapNotNull { it.box }
        val height = table.maxBottom - table.minTop
        if (height <= 0 || boxes.isEmpty()) return null
        val left = (boxes.minOf { it.left } - height * 2).coerceAtLeast(0)
        val right = (boxes.maxOf { it.right } + height * 2).coerceAtMost(ocr.imageWidth)
        return boundedBox(ocr, left, table.maxBottom + height / 5, right, summary.minTop - height / 4)
    }

    private fun summaryCrop(
        ocr: OcrResult,
        rows: List<ClusteredRow>,
        first: Int,
        total: Int,
        adjustments: List<Int>,
    ): OcrBox? {
        val subtotal = (first until total).firstOrNull { hasSubtotal(rows[it]) }
        val start = listOfNotNull(subtotal, adjustments.firstOrNull()?.plus(first), total.takeIf { it < rows.size })
            .minOrNull() ?: return null
        val end = if (total < rows.size) total else (adjustments.lastOrNull()?.plus(first) ?: start)
        val section = rows.subList(start, end + 1)
        val bounds = boundedRegion(ocr, section, padding = 1) ?: return null
        val bodyRight = rows.subList(first.coerceAtMost(start), start)
            .filterNot { ReceiptRowLabels.isNonProduct(it.rowText) }
            .flatMap { it.boxes }.mapNotNull { it.box }.maxOfOrNull { it.right } ?: bounds.right
        return boundedBox(ocr, bounds.left, bounds.top, max(bounds.right, bodyRight), bounds.bottom)
    }

    private fun boundedRegion(ocr: OcrResult, rows: List<ClusteredRow>, padding: Int): OcrBox? {
        val boxes = rows.flatMap { row -> row.boxes.mapNotNull { it.box } }
        if (boxes.isEmpty()) return null
        val margin = boxes.map { it.height }.sorted()[boxes.size / 2] * padding
        return boundedBox(
            ocr, boxes.minOf { it.left } - margin, boxes.minOf { it.top } - margin / 3,
            boxes.maxOf { it.right } + margin, boxes.maxOf { it.bottom } + margin / 3,
        )
    }

    private fun boundedBox(ocr: OcrResult, left: Int, top: Int, right: Int, bottom: Int): OcrBox? {
        val box = OcrBox(left.coerceAtLeast(0), top.coerceAtLeast(0),
            right.coerceAtMost(ocr.imageWidth), bottom.coerceAtMost(ocr.imageHeight))
        return box.takeIf { it.width >= 32 && it.height >= 16 && it.width.toLong() * it.height <= 2_000_000L }
    }

    private fun extractItems(
        clusteredRows: List<ClusteredRow>,
        tableHeader: Int,
        upperLimit: Int,
        merchantName: String?,
        thetaDeg: Float,
        pivotX: Float,
        pivotY: Float,
        trace: LabTrace? = null,
    ): List<ReceiptItem> {
        val items = mutableListOf<ReceiptItem>()
        var i = tableHeader + 1
        var inSummary = false
        var previousItemRow = -1
        val claimedNameRows = mutableSetOf<Int>()
        val safeUpper = upperLimit.coerceIn(0, clusteredRows.size)
        val bodyRows = clusteredRows.subList(i.coerceAtMost(safeUpper), safeUpper)
        val scopedSubtotal = if (useScopedDiscounts) scopedDiscountSubtotal(bodyRows) else -1
        val subtotalIndex = bodyRows.indexOfFirst(::hasSubtotal).takeIf { it >= 0 } ?: scopedSubtotal
        val header = clusteredRows.getOrNull(tableHeader)
        val amountHeading = header?.headingBox(ReceiptRowLabels::isAmountHeading)
        val quantityHeading = header?.headingBox(ReceiptRowLabels::isQuantityHeading)
        val unitPriceHeading = header?.let {
            extractCells(it, thetaDeg, pivotX, pivotY)
                .singleOrNull { cell -> ReceiptRowLabels.isUnitPriceHeading(cell.text) }
                ?.geometry
        }
        val quantityColumn = quantityHeading?.let { derotateBoxOrCorners(it, emptyList(), thetaDeg, pivotX, pivotY) }
        val productRows = if (subtotalIndex < 0) bodyRows else bodyRows.take(subtotalIndex)
        val productCells = productRows.map { extractCells(it, thetaDeg, pivotX, pivotY) }
        val taxColumns = supportedTaxColumns(productCells)

        while (i < safeUpper) {
            val currentRow = clusteredRows[i]
            val rawRowText = currentRow.rowText.trim()

            val bodyRow = i - tableHeader - 1
            if (hasSubtotal(currentRow) || bodyRow == scopedSubtotal) {
                trace?.rows?.getOrNull(i)?.decision = "subtotal"
                inSummary = true
                i++
                continue
            }
            val damagedDiscount = inSummary && currentRow.boxes.size > 1 &&
                ReceiptRowLabels.isNearDiscountLabel(currentRow.boxes.first().text) &&
                extractPriceFromRow(currentRow.boxes.last().text, requirePriceSuffix = true)?.kurus?.let { it < 0 } == true
            val scopedDiscount = if (scopedSubtotal >= 0 && bodyRow >= scopedSubtotal + 2 &&
                bodyRows.subList(scopedSubtotal + 2, bodyRow).none { ReceiptRowLabels.isTax(it.rowText) }
            ) signedStoreDiscount(currentRow, items) else null
            val summaryDiscount = scopedDiscount != null || damagedDiscount || (ReceiptRowLabels.isDiscount(rawRowText) ||
                currentRow.boxes.any { ReceiptRowLabels.isDiscount(it.text) }) &&
                isSummaryAdjustment(bodyRows, i - tableHeader - 1, subtotalIndex)
            val summaryFee = inSummary && ReceiptRowLabels.isFee(rawRowText)
            if (ReceiptRowLabels.isNonProduct(rawRowText) ||
                ReceiptRowLabels.isTableHeader(rawRowText) ||
                (inSummary && !summaryDiscount && !summaryFee) ||
                (!summaryDiscount && ReceiptTextTokenizer.isBlacklistedHeaderOrFooter(
                    rawRowText, hasProductEvidence = CURRENCY_MARKER.containsMatchIn(rawRowText),
                )) ||
                ReceiptTextTokenizer.isTotalLine(rawRowText)
            ) {
                trace?.rows?.getOrNull(i)?.decision = "role_or_summary_rejected"
                i++
                continue
            }

            // İşletme adı olarak seçilen başlık satırını ürün olarak işleme
            if (merchantName != null && ReceiptRowLabels.cleanName(rawRowText).equals(merchantName, ignoreCase = true)) {
                trace?.rows?.getOrNull(i)?.decision = "merchant_rejected"
                i++
                continue
            }

            val rowText = ReceiptRowLabels.cleanProductRow(
                buildRowTextForItemExtraction(currentRow, thetaDeg, pivotX, pivotY)
            )
            // Önce "2 x 140,00 = 280,00 KEBAP" gibi fiyatın ürün adından önce geldiği satırları kontrol et
            val directQtyName = ReceiptTextTokenizer.extractQuantityAndName(normalizeRowForPriceExtraction(rowText))
            val cells = if (!inSummary && !summaryDiscount && directQtyName.explicitTotalKurus == null) {
                productCells.getOrNull(i - tableHeader - 1).orEmpty()
            } else emptyList()
            val positioned = positionedProduct(cells, quantityColumn, unitPriceHeading, taxColumns)
            val priceResult = if (scopedDiscount != null) {
                ExtractedPrice(scopedDiscount.amount, scopedDiscount.token, false)
            } else if (directQtyName.explicitTotalKurus != null) {
                ExtractedPrice(directQtyName.explicitTotalKurus, "", directQtyName.explicitTotalNeedsReview)
            } else {
                positioned?.price ?: extractProductPrice(currentRow, rowText, thetaDeg, pivotX, pivotY, amountHeading)
            }

            if (priceResult != null) {
                val value = when {
                    scopedDiscount != null -> QuantityNameResult(1, scopedDiscount.name)
                    directQtyName.explicitTotalKurus != null -> directQtyName
                    positioned != null -> positioned.product
                    else -> {
                        val nameAndQtyPart = removePriceFromRow(rowText, priceResult.rawToken)
                        ReceiptTextTokenizer.extractQuantityAndName(nameAndQtyPart)
                    }
                }

                val labRow = trace?.rows?.get(i)
                val anchor = labAnchor(labRow, priceResult)
                val change = if (trace?.candidateA == true && !inSummary && !summaryDiscount && anchor != null && labRow != null) {
                    labLinkName(labRow, anchor, trace.rows.getOrNull(i - 1)?.takeIf {
                        it.id > tableHeader && it.id !in claimedNameRows && it.decision == "no_price"
                    }, value, currentRow, positioned != null, directQtyName.explicitTotalKurus != null)
                } else null
                val qtyName = if (change == null) value else value.copy(name = change.name)
                val hasEnoughLetters = qtyName.name.count { it.isLetter() } >= 2 ||
                    ReceiptTextTokenizer.isKnownShortItemName(qtyName.name)
                if (qtyName.name.length >= 2 && hasEnoughLetters) {
                    val printedPrice = qtyName.explicitTotalKurus ?: priceResult.kurus
                    val finalPrice = if (summaryDiscount && printedPrice > 0) -printedPrice else printedPrice
                    val isDiscount = summaryDiscount || ReceiptTextTokenizer.isDiscountLine(qtyName.name) ||
                        ReceiptTextTokenizer.isDiscountLine(rowText)

                    val isInvalidZeroOrHuge = abs(finalPrice) > MAX_REASONABLE_PRICE_KURUS
                    val isUnexplainedNegative = finalPrice < 0L && !isDiscount
                    val isLowOcrConfidence = currentRow.boxes.any {
                        it.confidence != null && it.confidence > 0f && it.confidence < LOW_MLKIT_CONFIDENCE_THRESHOLD
                    }
                    val isShortAmbiguousName = qtyName.name.length <= 2 &&
                        !ReceiptTextTokenizer.isKnownShortItemName(qtyName.name)

                    val hasUncertainty = scopedDiscount != null || damagedDiscount || priceResult.correctionApplied ||
                        (summaryDiscount && printedPrice > 0 && !inSummary) ||
                        ReceiptRowLabels.hasAmbiguousQuantity(rowText) ||
                        positioned?.requiresReview == true ||
                        (quantityColumn != null && !inSummary && positioned == null &&
                            !ReceiptRowLabels.hasExplicitQuantity(rowText)) ||
                        isInvalidZeroOrHuge ||
                        isUnexplainedNegative ||
                        isLowOcrConfidence ||
                        isShortAmbiguousName

                    val printedQuantity = if (usePrintedQuantities && !inSummary && !summaryDiscount && !priceResult.correctionApplied &&
                        directQtyName.explicitTotalKurus == null &&
                        !ReceiptRowLabels.hasExplicitQuantity(rowText)
                    ) printedQuantityBefore(clusteredRows, i, tableHeader + 1) else null
                    val linkedQuantity = printedQuantity?.takeIf { detail ->
                        (qtyName.quantity == 1 || qtyName.quantity == detail.count) &&
                            finalPrice >= 0L && finalPrice % detail.count == 0L &&
                            finalPrice / detail.count == detail.unitPrice &&
                            (previousItemRow != i - 1 || items.lastOrNull()?.totalPriceKurus == detail.unitPrice)
                    }
                    if (linkedQuantity != null && previousItemRow == i - 1) {
                        items.removeAt(items.lastIndex)
                        trace?.products?.removeLastOrNull()
                        trace?.rows?.getOrNull(i - 1)?.decision = "linked_quantity_and_unit"
                    }
                    previousItemRow = i
                    val selectedQuantity = linkedQuantity?.count ?: qtyName.quantity
                    val continuation = if (!inSummary && !summaryDiscount && i + 1 < safeUpper) {
                        wrappedName(currentRow, clusteredRows[i + 1], amountHeading)
                    } else {
                        null
                    }
                    val name = listOfNotNull(qtyName.name, continuation).joinToString(" ")
                    trace?.products?.add(LabProduct(items.size, i, anchor, change?.priorRow,
                        i.plus(1).takeIf { continuation != null }, change?.reason ?: if (linkedQuantity != null) "linked_printed_quantity" else "original", summaryDiscount))
                    trace?.rows?.getOrNull(i)?.decision = if (summaryDiscount) "selected_adjustment" else "selected"
                    claimedNameRows += i
                    change?.priorRow?.let { claimedNameRows += it }
                    items.add(ReceiptItem(name = name, quantity = selectedQuantity,
                        totalPriceKurus = finalPrice, confidenceWarning = hasUncertainty || printedQuantity != null && linkedQuantity == null))
                    if (continuation != null) {
                        trace?.rows?.getOrNull(i + 1)?.decision = "following_name_used"
                        claimedNameRows += i + 1
                        i++
                    }
                } else {
                    trace?.rows?.getOrNull(i)?.decision = "unusable_name"
                }
                i++
            } else {
                trace?.rows?.getOrNull(i)?.decision = "no_price"
                // Fiyat bu satırda YOK. Çok satırlı ürün (multi-line item) kontrolü:
                if (!inSummary && i + 1 < safeUpper) {
                    val nextRow = clusteredRows[i + 1]
                    val nextRawText = nextRow.rowText.trim()
                    if (!ReceiptTextTokenizer.isTotalLine(nextRawText) &&
                        !hasSubtotal(nextRow) &&
                        !ReceiptRowLabels.isDiscount(nextRawText) &&
                        !ReceiptRowLabels.isTableHeader(nextRawText) &&
                        !ReceiptRowLabels.isNonProduct(nextRawText) &&
                        !ReceiptTextTokenizer.isPosOrLoyaltyFooterCutoff(nextRawText) &&
                        neighboringRows(currentRow, nextRow)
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
                                    val following = trace?.rows?.getOrNull(i + 1)
                                    val anchor = labAnchor(following, nextPriceResult)
                                    val credible = trace?.candidateA != true || anchor == null ||
                                        labPriorLineAligned(trace.rows[i], following!!, anchor, allowNameIndent = false)
                                    if (!credible) {
                                        trace?.rows?.getOrNull(i)?.decision = "adjacent_link_ambiguous"
                                        i++
                                        continue
                                    }
                                    trace?.products?.add(LabProduct(items.size, i + 1, anchor, i, null,
                                        "existing_two_rows", false))
                                    following?.decision = "selected"
                                    trace?.rows?.getOrNull(i)?.decision = "preceding_name_used"
                                    claimedNameRows += i
                                    claimedNameRows += i + 1
                                    items.add(
                                        ReceiptItem(
                                            name = combinedName,
                                            quantity = combinedQty,
                                            totalPriceKurus = mergedPrice,
                                            confidenceWarning = true // Multi-line birleştirme uyarısı
                                        )
                                    )
                                    previousItemRow = i + 1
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

    private fun labWords(row: ClusteredRow, angle: Float, px: Float, py: Float): List<LabWord> =
        row.boxes.flatMap { line ->
            val elements = line.elements.mapNotNull { el ->
                el.box?.let { box ->
                    val geom = derotateBoxOrCorners(box, el.cornerPoints, angle, px, py)
                    LabWord(el.text.trim(), box, line.pass.name, geom.left, geom.top, geom.right, geom.bottom)
                }
            }.filter { it.text.isNotBlank() }
            elements.ifEmpty {
                val box = line.box ?: return@ifEmpty emptyList()
                val geom = derotateBoxOrCorners(box, line.cornerPoints, angle, px, py)
                listOf(LabWord(line.text.trim(), box, line.pass.name, geom.left, geom.top, geom.right, geom.bottom))
            }
        }.sortedBy { it.left }

    private fun labAmounts(words: List<LabWord>): List<LabAmount> = words.indices.flatMap { from ->
        (from..minOf(from + 2, words.lastIndex)).mapNotNull { to ->
            val span = words.subList(from, to + 1)
            if (span.zipWithNext().any { (a, b) -> b.left - a.right > max(a.height,b.height) * 0.85f }) {
                return@mapNotNull null
            }
            val text = span.joinToString(" ") { it.text }
            val normalized = normalizeRowForPriceExtraction(text)
            val price = extractPriceFromRow(text, allowBareInteger = true, requirePriceSuffix = true)
                ?: return@mapNotNull null
            if (!normalized.removeSuffix(price.rawToken).replace(CURRENCY_EDGE_REGEX, "").isBlank() &&
                normalized != price.rawToken && !normalized.startsWith(price.rawToken)) return@mapNotNull null
            if (span.size > 1 && span.any { it.text.any(Char::isLetter) } &&
                span.any { it.text.any(Char::isLetter) && !CURRENCY_MARKER.containsMatchIn(it.text) }) return@mapNotNull null
            LabAmount(from, to, price.rawToken, price.kurus, OcrBox(
                span.minOf { it.box.left }, span.minOf { it.box.top },span.maxOf { it.box.right },span.maxOf { it.box.bottom }
            ), span.map { it.pass }.distinct(), price.correctionApplied)
        }
    }

    // Provenance follows the selected token in the same OCR row. It may be absent for
    // formatted equations or token corrections whose positions are no longer recoverable.
    private fun labAnchor(row: LabRow?, price: ExtractedPrice): LabAmount? {
        if (price.rawToken.isBlank()) return null
        return row?.amounts?.filter { it.token == price.rawToken }?.maxWithOrNull(
            compareBy<LabAmount> { it.last }.thenBy { it.first }
        )
    }

    private fun labLinkName(row: LabRow, amount: LabAmount, prior: LabRow?,
                            original: QuantityNameResult, geometry: ClusteredRow,
                            alreadyPositioned: Boolean, equation: Boolean): LabName? {
        if (equation || amount.first == 0 || original.name.isBlank()) return null
        val before = row.words.take(amount.first)
        val letters = before.filter { it.text.any(Char::isLetter) }
        if (letters.isEmpty() || (row.words[amount.first].left - letters.first().left) < letters.first().height) return null
        val explicitTaxTokens = before.withIndex().filter { (index, word) ->
            index > 0 && ReceiptRowLabels.isMarkedTaxCell(word.text) &&
                before.take(index).any { it.text.count(Char::isLetter) >= 2 }
        }.map { it.index }.toSet()
        val joined = before.filterIndexed { index, _ -> index !in explicitTaxTokens }
            .joinToString(" ") { it.text }
        val clean = ReceiptTextTokenizer.extractQuantityAndName(ReceiptRowLabels.cleanProductRow(joined))
        val safeTaxRemoval = !alreadyPositioned && explicitTaxTokens.isNotEmpty() &&
            clean.name.count(Char::isLetter) >= 2 && clean.quantity == original.quantity &&
            before.none { it.text.contains('/') } &&
            original.name.filter(Char::isLetter) == clean.name.filter(Char::isLetter)
        val core = if (safeTaxRemoval) clean.name else original.name
        val shortFragment = core.trim().split(Regex("\\s+")).size <= 2 && core.count(Char::isLetter) in 2..4
        if (shortFragment && prior != null && labPriorLineAligned(prior, row, amount, allowNameIndent = true) &&
            !ReceiptRowLabels.hasExplicitQuantity(geometry.rowText)) {
            val first = ReceiptRowLabels.cleanName(prior.words.joinToString(" ") { it.text })
            if (first.count(Char::isLetter) >= 8 && first.split(' ').size >= 2 &&
                !ReceiptTextTokenizer.isBlacklistedHeaderOrFooter(first) && !ReceiptRowLabels.isNonProduct(first)) {
                return LabName("$first $core", prior.id, "aligned_name_prefix")
            }
        }
        return if (safeTaxRemoval && clean.name != original.name) LabName(core, null, "isolated_marked_tax") else null
    }

    private fun labPriorLineAligned(prior: LabRow, current: LabRow, amount: LabAmount,
                                    allowNameIndent: Boolean): Boolean {
        val p = prior.words.firstOrNull { it.text.any(Char::isLetter) } ?: return false
        val c = current.words.firstOrNull() ?: return false
        val amountWord = current.words[amount.first]
        val height = max(p.height, c.height)
        if (height <= 0f) return false
        val delta = (c.top + c.bottom - p.top - p.bottom) / 2
        val aligned = abs(c.left - p.left) <= height * if (allowNameIndent) 1.15f else 2.2f
        val noPriceOnPrior = prior.amounts.none { it.value >= 0 &&
            it.token.contains(Regex("""[.,]\d{2}""")) }
        val crossesAmount = prior.words.last().right >= amountWord.left - height * 0.2f
        return delta in (height * 0.55f)..(height * 1.8f) && !crossesAmount && noPriceOnPrior &&
            (aligned || !allowNameIndent && p.left < amountWord.left - height * 3)
    }


    private data class PrintedQuantity(val count: Int, val unitPrice: Long)

    private fun printedQuantityBefore(rows: List<ClusteredRow>, index: Int, first: Int): PrintedQuantity? {
        if (index <= first) return null
        val detail = rows[index - 1]
        val product = rows[index]
        val match = printedQuantityUnit.matchEntire(detail.rowText.trim()) ?: return null
        val count = match.groupValues[1].toInt().takeIf { it in 2..99 } ?: return null
        val unit = ReceiptTextTokenizer.parsePriceKurus(match.groupValues[2])?.takeUnless { it.correctionApplied }
            ?.kurus?.takeIf { it >= 0 } ?: return null
        val detailBox = detail.boxes.firstOrNull()?.box ?: return null
        val productBox = product.boxes.firstOrNull()?.box ?: return null
        val height = max(detailBox.height, productBox.height).toFloat()
        if (height < 1f || product.meanCenterY - detail.meanCenterY !in (height * 0.35f)..(height * 2.8f) ||
            abs(detailBox.left - productBox.left) > height * 3f) return null
        return PrintedQuantity(count, unit)
    }

    private fun scopedDiscountSubtotal(rows: List<ClusteredRow>): Int {
        return (0 until rows.lastIndex).firstOrNull { index ->
            val subtotal = ReceiptTextTokenizer.normalizeForComparison(rows[index].rowText).trim()
            val heading = ReceiptTextTokenizer.normalizeForComparison(rows[index + 1].rowText).trim()
            abbreviatedSubtotal.matches(subtotal) && itemDiscountHeading.matches(heading) &&
                neighboringRows(rows[index], rows[index + 1])
        } ?: -1
    }

    private data class StoreDiscount(val name: String, val token: String, val amount: Long)

    private fun signedStoreDiscount(row: ClusteredRow, products: List<ReceiptItem>): StoreDiscount? {
        val text = normalizeRowForPriceExtraction(row.rowText)
        val match = signedItemDiscount.matchEntire(text) ?: return null
        val name = match.groupValues[1].trim()
        val normalized = ReceiptTextTokenizer.normalizeForComparison(name)
        val attached = products.count {
            it.totalPriceKurus >= 0 && ReceiptTextTokenizer.normalizeForComparison(it.name) == normalized
        }
        if (attached != 1) return null
        val price = ReceiptTextTokenizer.parsePriceKurus(match.groupValues[2]) ?: return null
        if (price.correctionApplied || price.kurus <= 0) return null
        return StoreDiscount("Ürün indirimi · $name", match.groupValues[2], price.kurus)
    }

    private fun wrappedName(pricedRow: ClusteredRow, nextRow: ClusteredRow, amountHeading: OcrBox?): String? {
        if (ReceiptTextTokenizer.isTotalLine(nextRow.rowText) || hasSubtotal(nextRow) ||
            ReceiptRowLabels.isNonProduct(nextRow.rowText) || ReceiptRowLabels.isDiscount(nextRow.rowText) ||
            ReceiptRowLabels.isFee(nextRow.rowText) || ReceiptRowLabels.hasExplicitQuantity(nextRow.rowText) ||
            extractPriceFromRow(nextRow.rowText, allowBareInteger = false, requirePriceSuffix = true) != null
        ) return null

        val first = pricedRow.boxes.first().box ?: return null
        val continuation = nextRow.boxes.takeWhile {
            val bounds = it.box ?: return@takeWhile false
            bounds.right <= (amountHeading?.left ?: (first.right + first.height * 2)) &&
                it.text.all { char -> char.isLetter() || char.isWhitespace() || char in "&'’-" }
        }
        // A text fragment followed by a separate numeric cell still belongs to its own row.
        if (continuation.size != nextRow.boxes.size) return null
        val left = continuation.firstOrNull()?.box?.left ?: return null
        val indent = left - first.left
        val separation = nextRow.meanCenterY - pricedRow.meanCenterY
        return if (indent in 1..(first.height * 2) && separation in 1f..(first.height * 1.9f)) {
            ReceiptRowLabels.cleanName(continuation.joinToString(" ") { it.text.trim() }).takeIf { it.isNotBlank() }
        } else null
    }

    private fun neighboringRows(first: ClusteredRow, second: ClusteredRow): Boolean {
        val smallerHeight = min(first.maxBottom - first.minTop, second.maxBottom - second.minTop)
        val interveningGap = second.minTop - first.maxBottom
        return interveningGap <= smallerHeight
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
    ): TotalCandidate? {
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

        if (candidates.isEmpty()) return null
        if (candidates.size == 1) return candidates.single()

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
            if (candidate.price.correctionApplied) score -= 200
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

        return bestCandidate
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

    private fun ClusteredRow.headingBox(matches: (String) -> Boolean): OcrBox? =
        boxes.asReversed().firstNotNullOfOrNull { line ->
            line.elements.lastOrNull { matches(it.text) }?.box ?: line.box?.takeIf { matches(line.text) }
        }

    private data class ReceiptCell(val text: String, val geometry: DerotatedGeometry)

    private data class PositionedProduct(
        val product: QuantityNameResult,
        val price: ExtractedPrice,
        val requiresReview: Boolean,
    )

    private fun positionedProduct(
        cells: List<ReceiptCell>,
        quantityColumn: DerotatedGeometry?,
        unitPriceColumn: DerotatedGeometry?,
        taxColumns: List<DerotatedGeometry>,
    ): PositionedProduct? {
        if (cells.size < 3) return null
        val price = extractPriceFromRow(cells.last().text, requirePriceSuffix = true) ?: return null
        val body = cells.dropLast(1)
        val rowHasDollarPrice = cells.last().text.contains('$')
        val taxIndex = body.indices.drop(1).singleOrNull { index ->
            val cell = body[index]
            (quantityColumn == null || !inColumn(cell.geometry, quantityColumn)) &&
                (unitPriceColumn == null || !inColumn(cell.geometry, unitPriceColumn)) &&
                (ReceiptRowLabels.isMarkedTaxCell(cell.text, allowDollarMisread = !rowHasDollarPrice) ||
                    ReceiptRowLabels.isUnmarkedTaxCell(cell.text) && taxColumns.any { inColumn(cell.geometry, it) })
        }
        val labeledQuantity = quantityColumn?.let { column ->
            body.indices.singleOrNull { it != taxIndex && inColumn(body[it].geometry, column) }
        }
        val explicitQuantity = body.indices.singleOrNull {
            it != taxIndex && ReceiptRowLabels.quantityCell(body[it].text, markedOnly = true) != null
        }
        val quantityIndex = labeledQuantity ?: explicitQuantity
        val labeledUnit = unitPriceColumn?.let { column ->
            body.indices.singleOrNull { it != quantityIndex && it != taxIndex && inColumn(body[it].geometry, column) }
        }
        val weightIndex = body.indices.singleOrNull { ReceiptRowLabels.isWeightCell(body[it].text) }
        val supportedQuantity = quantityIndex?.let { ReceiptRowLabels.quantityCell(body[it].text, markedOnly = false) }
        val unit = labeledUnit?.let { extractPriceFromRow(body[it].text, requirePriceSuffix = true) }
        if (labeledUnit == null && supportedQuantity == null && weightIndex == null && taxIndex == null) return null

        val name = body.filterIndexed { index, _ ->
            index != labeledUnit && index != weightIndex && index != taxIndex &&
                (index != quantityIndex || supportedQuantity == null)
        }.joinToString(" ") { it.text }
        val product = ReceiptTextTokenizer.extractQuantityAndName(name)
        if (product.name.count(Char::isLetter) < 2) return null
        val count = supportedQuantity ?: product.quantity
        val unstable = weightIndex != null || (quantityColumn != null && supportedQuantity == null) ||
            (labeledUnit != null && unit == null) ||
            (supportedQuantity != null && unit != null && (price.kurus % supportedQuantity != 0L || price.kurus / supportedQuantity != unit.kurus))
        return PositionedProduct(product.copy(quantity = count), price, unstable)
    }

    /**
     * A small unmarked number stays in the name unless another row confirms that
     * physical column through a percent marker or a zero-padded fiscal rate.
     */
    private fun supportedTaxColumns(rows: List<List<ReceiptCell>>): List<DerotatedGeometry> {
        val rateCells = rows.map { cells ->
            if (cells.size < 3 || !cells.first().text.any(Char::isLetter) ||
                extractPriceFromRow(cells.last().text, allowBareInteger = false, requirePriceSuffix = true) == null
            ) emptyList()
            else cells.subList(1, cells.lastIndex)
                .filter { ReceiptRowLabels.isMarkedTaxCell(it.text) || ReceiptRowLabels.isUnmarkedTaxCell(it.text) }
        }
        return rateCells.flatMapIndexed { index, row ->
            row.mapNotNull { cell ->
                val anchor = ReceiptRowLabels.isMarkedTaxCell(cell.text) || ReceiptRowLabels.isPaddedTaxCell(cell.text)
                if (anchor && rateCells.withIndex().any { (otherIndex, otherRow) ->
                        otherIndex != index && otherRow.any { other ->
                            abs(cell.geometry.centerX - other.geometry.centerX) <=
                                max(cell.geometry.height, other.geometry.height)
                        }
                    }) cell.geometry else null
            }
        }
    }

    private fun inColumn(cell: DerotatedGeometry, heading: DerotatedGeometry): Boolean =
        cell.centerX in heading.left - heading.height..heading.right + heading.height

    internal fun extractColumnSegments(
        row: ClusteredRow,
        thetaDeg: Float = 0f,
        pivotX: Float = 0f,
        pivotY: Float = 0f
    ): List<String> = extractCells(row, thetaDeg, pivotX, pivotY)
        .map(ReceiptCell::text).ifEmpty { listOf(row.rowText.trim()) }

    private fun extractCells(
        row: ClusteredRow,
        thetaDeg: Float,
        pivotX: Float,
        pivotY: Float,
    ): List<ReceiptCell> {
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

        if (elementGeoms.isEmpty()) return emptyList()

        val sorted = elementGeoms.sortedBy { it.geom.left }
        val hMed = computeMedian(sorted.map { it.geom.height }).coerceAtLeast(8f)
        val charWidth = 0.55f * hMed
        val gapThreshold = max(1.6f * hMed, 2.8f * charWidth)

        val segments = mutableListOf<ReceiptCell>()
        val currentTokens = mutableListOf(sorted[0].text)
        var bounds = sorted[0].geom

        for (current in sorted.drop(1)) {
            val next = current.geom
            if (next.left - bounds.right > gapThreshold) {
                segments.add(ReceiptCell(currentTokens.joinToString(" "), bounds))
                currentTokens.clear()
                bounds = next
            } else {
                val right = max(bounds.right, next.right)
                bounds = bounds.copy(right = right, centerX = (bounds.left + right) / 2f)
            }
            currentTokens.add(current.text)
        }
        segments.add(ReceiptCell(currentTokens.joinToString(" "), bounds))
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
                if (digitCount >= 5 && !explicitCurrency) continue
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
                val fractionalDigits = core.substringAfterLast('.', core).substringAfterLast(',').length
                val partialFraction = sepCount == 1 && fractionalDigits == 1
                val amountNeedsReview = parsed.correctionApplied || partialFraction || suffixIsNoisyCurrency
                return ExtractedPrice(parsed.kurus, token, amountNeedsReview)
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
