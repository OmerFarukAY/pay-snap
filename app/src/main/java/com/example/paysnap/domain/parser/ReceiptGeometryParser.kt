package com.example.paysnap.domain.parser

import com.example.paysnap.domain.model.OcrBox
import com.example.paysnap.domain.model.OcrLine
import com.example.paysnap.domain.model.OcrResult
import com.example.paysnap.domain.model.ParsedReceipt
import com.example.paysnap.domain.model.ReceiptItem
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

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

    /**
     * Ham OCR kutularını Y-ekseni kümeleme ve Regex tokenizer ile analiz ederek [ParsedReceipt] üretir.
     * Pure Kotlin sınıfıdır; Android framework bağımlılığı içermez.
     *
     * Önemli Kısıt (Skew Limitation):
     * 15 dereceden fazla eğik açıyla çekilen fişlerde sol ve sağ sütunların Y-merkezleri kayabilir.
     * Fişlerin dik veya makul eğiklikte (0-15 derece) çekildiği varsayılır.
     */
    fun parse(ocrResult: OcrResult): ParsedReceipt {
        if (ocrResult.lines.isEmpty()) {
            return ParsedReceipt()
        }

        // 1. Aşama: Y-Ekseni Satır Kümeleme (Vertical Centroid Clustering)
        val clusteredRows = clusterLinesIntoRows(ocrResult.lines)

        // 2. Aşama: Resmi Toplamın Tespiti (En alttaki TOPLAM satırı)
        var detectedTotalKurus: Long? = null
        var totalRowIndex = -1

        for (i in clusteredRows.indices.reversed()) {
            val row = clusteredRows[i]
            if (ReceiptTextTokenizer.isTotalLine(row.rowText)) {
                val price = extractPriceFromRow(row.rowText)
                if (price != null) {
                    detectedTotalKurus = price.kurus
                    totalRowIndex = i
                    break
                }
            }
        }

        // 3. Aşama: Başlık (Merchant Name) Sezgisel Çıkarımı
        val merchantName = extractMerchantName(clusteredRows)

        // 4. Aşama: Ürün Satırlarının Ayrıştırılması ve Multi-line Birleştirme
        val items = mutableListOf<ReceiptItem>()
        var i = 0
        val upperLimit = if (totalRowIndex != -1) totalRowIndex else clusteredRows.size

        while (i < upperLimit) {
            val currentRow = clusteredRows[i]
            val rowText = currentRow.rowText.trim()

            // Çöp ve başlık satırlarını atla
            if (ReceiptTextTokenizer.isBlacklistedHeaderOrFooter(rowText)) {
                i++
                continue
            }

            // Restoran adı olarak seçilen başlık satırını ürün olarak işleme
            if (merchantName != null && rowText.equals(merchantName, ignoreCase = true)) {
                i++
                continue
            }

            val priceResult = extractPriceFromRow(rowText)

            if (priceResult != null) {
                // Fiyat bu satırda var
                val nameAndQtyPart = removePriceFromRow(rowText, priceResult.rawToken)
                val qtyName = ReceiptTextTokenizer.extractQuantityAndName(nameAndQtyPart)

                if (qtyName.name.length >= 2) {
                    val finalPrice = qtyName.explicitTotalKurus ?: priceResult.kurus
                    val isZeroOrHuge = finalPrice <= 0L || finalPrice > MAX_REASONABLE_PRICE_KURUS

                    items.add(
                        ReceiptItem(
                            name = qtyName.name,
                            quantity = qtyName.quantity,
                            totalPriceKurus = finalPrice,
                            confidenceWarning = priceResult.correctionApplied || isZeroOrHuge
                        )
                    )
                }
                i++
            } else {
                // Fiyat bu satırda YOK. Çok satırlı ürün (multi-line item) kontrolü:
                // Bir sonraki satırda fiyat var mı ve ikinci satır sadece adet/fiyat devamı mı?
                if (i + 1 < upperLimit) {
                    val nextRow = clusteredRows[i + 1]
                    val nextPriceResult = extractPriceFromRow(nextRow.rowText)

                    if (nextPriceResult != null) {
                        val nextNamePart = removePriceFromRow(nextRow.rowText, nextPriceResult.rawToken)
                        val nextQtyName = ReceiptTextTokenizer.extractQuantityAndName(nextNamePart)

                        // Devam satırı olması için ikinci satırın kendi müstakil ürün adı olmamalıdır
                        if (nextQtyName.name.isBlank() || nextQtyName.name.length <= 2) {
                            val combinedName = ReceiptTextTokenizer.cleanItemName(rowText)
                            if (combinedName.length >= 2) {
                                items.add(
                                    ReceiptItem(
                                        name = combinedName,
                                        quantity = nextQtyName.quantity,
                                        totalPriceKurus = nextPriceResult.kurus,
                                        confidenceWarning = true // Multi-line birleştirme uyarısı
                                    )
                                )
                                i += 2
                                continue
                            }
                        }
                    }
                }
                i++
            }
        }

        return ParsedReceipt(
            merchantName = merchantName,
            receiptDate = null,
            items = items,
            detectedTotalKurus = detectedTotalKurus,
            rawOcrText = ocrResult.fullText.ifBlank { null }
        )
    }

    /**
     * Kutuları dikey merkezlerine (centerY) göre sıralar ve her kutuyu mevcut satırın
     * ağırlıklı dikey span ve meanCenterY değerine göre kümeleyerek dikey kaymayı (drift) önler.
     */
    fun clusterLinesIntoRows(lines: List<OcrLine>): List<ClusteredRow> {
        val validLines = lines.filter { it.box != null && it.text.isNotBlank() }
            .sortedBy { it.box!!.centerY }

        if (validLines.isEmpty()) return emptyList()

        class MutableRowCluster(
            val rowLines: MutableList<OcrLine>,
            var minTop: Int,
            var maxBottom: Int,
            var totalCenterY: Float
        ) {
            val meanCenterY: Float get() = totalCenterY / rowLines.size
            val height: Int get() = max(1, maxBottom - minTop)

            fun addLine(line: OcrLine) {
                val box = line.box!!
                rowLines.add(line)
                minTop = min(minTop, box.top)
                maxBottom = max(maxBottom, box.bottom)
                totalCenterY += box.centerY
            }
        }

        val clusters = mutableListOf<MutableRowCluster>()

        for (line in validLines) {
            val box = line.box!!
            var matchedCluster: MutableRowCluster? = null
            var bestCenterDiff = Float.MAX_VALUE

            for (cluster in clusters) {
                val meanH = cluster.height
                val boxH = box.height
                val centerDiff = abs(box.centerY - cluster.meanCenterY)

                // Dikey örtüşme hesabı
                val verticalOverlap = max(0, min(cluster.maxBottom, box.bottom) - max(cluster.minTop, box.top))
                val minH = min(meanH, boxH)

                val isCenterClose = centerDiff <= (0.55f * max(meanH, boxH))
                val isOverlapSignificant = minH > 0 && (verticalOverlap.toFloat() / minH) >= 0.40f

                if ((isCenterClose || isOverlapSignificant) && centerDiff < bestCenterDiff) {
                    matchedCluster = cluster
                    bestCenterDiff = centerDiff
                }
            }

            if (matchedCluster != null) {
                matchedCluster.addLine(line)
            } else {
                clusters.add(
                    MutableRowCluster(
                        rowLines = mutableListOf(line),
                        minTop = box.top,
                        maxBottom = box.bottom,
                        totalCenterY = box.centerY
                    )
                )
            }
        }

        // Her küme içindeki kutuları soldan sağa (left) sırala ve birleştir
        return clusters.map { cluster ->
            val sortedBoxes = cluster.rowLines.sortedBy { it.box!!.left }
            val combinedText = sortedBoxes.joinToString(" ") { it.text.trim() }
            ClusteredRow(
                boxes = sortedBoxes,
                rowText = combinedText,
                meanCenterY = cluster.meanCenterY,
                minTop = cluster.minTop,
                maxBottom = cluster.maxBottom
            )
        }
    }

    private data class ExtractedPrice(
        val kurus: Long,
        val rawToken: String,
        val correctionApplied: Boolean
    )

    private fun extractPriceFromRow(rowText: String): ExtractedPrice? {
        // ML Kit'in "335. 10" veya "335, 10" gibi böldüğü ondalık fiyatları birleştir
        val normalizedRow = rowText.trim()
            .replace(Regex("""(\d+[.,])\s+(\d{2})(?=\s|$)"""), "$1$2")
        val tokens = normalizedRow.split(Regex("""\s+"""))
        // Fiyat fişlerde her zaman sağ taraftadır, sondan başa doğru tara
        for (token in tokens.reversed()) {
            // Tarih (25.11.2026) veya saat (19:42) desenlerini fiyat sanma
            if (token.contains(":") || Regex("""^\d{2}[./]\d{2}[./]\d{2,4}$""").matches(token)) {
                continue
            }
            val hasSeparator = token.contains(',') || token.contains('.')
            val digitCount = token.count { it.isDigit() }
            // Ayırıcısız 5+ haneli tamsayılar (seri no, telefon, işyeri no, kasiyer id) fiyat değildir
            if (!hasSeparator && digitCount >= 5) {
                continue
            }
            val parsed = ReceiptTextTokenizer.parsePriceKurus(token)
            if (parsed != null) {
                return ExtractedPrice(parsed.kurus, token, parsed.correctionApplied)
            }
        }
        return null
    }

    private fun removePriceFromRow(rowText: String, priceToken: String): String {
        val normalizedRow = rowText.trim()
            .replace(Regex("""(\d+[.,])\s+(\d{2})(?=\s|$)"""), "$1$2")
        val lastIdx = normalizedRow.lastIndexOf(priceToken)
        return if (lastIdx != -1) {
            normalizedRow.substring(0, lastIdx).trim()
        } else {
            normalizedRow.replace(priceToken, "").trim()
        }
    }

    private fun extractMerchantName(rows: List<ClusteredRow>): String? {
        for (i in 0 until min(3, rows.size)) {
            val text = rows[i].rowText.trim()
            if (!ReceiptTextTokenizer.isBlacklistedHeaderOrFooter(text) &&
                !ReceiptTextTokenizer.isTotalLine(text) &&
                extractPriceFromRow(text) == null &&
                text.length >= 3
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
                return text
            }
        }
        return null
    }
}
