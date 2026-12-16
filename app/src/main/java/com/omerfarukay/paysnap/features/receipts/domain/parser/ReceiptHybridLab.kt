package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptPriceObservation
import kotlin.math.abs

internal class ReceiptHybridLab private constructor() {
    internal data class Inspection(val read: ReceiptRead, val trace: LabTrace) {
        val receipt: ParsedReceipt get() = read.parsed
        val width: Int get() = read.ocr.imageWidth
        val height: Int get() = read.ocr.imageHeight
    }

    internal data class Proposal(
        val before: Inspection,
        val second: Inspection?,
        val receipt: ParsedReceipt,
        val attempted: Boolean,
        val changedItems: Set<Int> = emptySet(),
        val alternativePrices: Map<String, ReceiptPriceObservation> = emptyMap(),
    )
    companion object {
        private val knownRate = Regex("""^%\s*\d{1,2}$|^\d{1,2}\s*%$""")
        private val sensitiveShape = Regex("""\d{8,}|@|\b(?:https?|www)\b""",RegexOption.IGNORE_CASE)
        private val metadata = Regex("""^(?:ARA\s*TOP|TOPKDV|KDV|TOPLAM|NAKIT|KREDI|ODEME|INDIRIM)\b""")
        private val moneyShape = Regex("""[*$₺€]?\s*-?\s*\d+(?:[.,]\d{3})*[.,]\s*\d{2}(?:\s*(?:TL|TRY|USD|EUR))?\s*$""",RegexOption.IGNORE_CASE)

        fun inspect(raw: OcrResult): Inspection {
            val trace=LabTrace(false)
            val result=ReceiptGeometryParser.inspect(raw,trace)
            return Inspection(result, trace)
        }

        private fun norm(text: String): String = ReceiptTextTokenizer.normalizeForComparison(text)
            .filter(Char::isLetterOrDigit)

        fun needsSecond(frame: Inspection): Boolean {
            if (frame.receipt.requiresOcrReview || !frame.receipt.isTotalMatched || frame.receipt.items.any { it.confidenceWarning }) return true
            return frame.trace.products.any { product ->
                val item=frame.receipt.items[product.index]
                if (product.adjustment || item.totalPriceKurus<0) return@any false
                val anchor=product.amount ?: return@any true
                if (anchor.corrected || item.name.count(Char::isLetter)<5 || '%' in item.name) return@any true
                val row=frame.trace.rows[product.row].words
                val words=row.take(anchor.first).map(LabWord::text).filterNot(knownRate::matches)
                val represented=norm(item.name)
                val actual=norm(words.joinToString(" "))
                val visible=words.any { word ->
                    word.all(Char::isLetter) && norm(word).length>=2 && norm(word) !in represented
                }
                val numericTail=row.subList(anchor.first,anchor.last+1).joinToString(" ",transform=LabWord::text)
                actual.length >= represented.length+3 && represented in actual && visible ||
                    words.any { it.length>=7 && it.all(Char::isDigit) } ||
                    !moneyShape.matches(numericTail) || detachedRateTail(frame,product,item.name)
            }
        }

        private val doubtfulRate = Regex("""^[\p{L}\d]{1,2}(?:00|01|08|10|18|20)$""")

        private fun detachedRateTail(frame: Inspection, product: LabProduct, name: String): Boolean {
            val price=product.amount ?: return false
            if (price.first<2) return false
            val row=frame.trace.rows[product.row].words
            val last=row[price.first-1]
            val prior=row[price.first-2]
            val amount=row[price.first]
            return doubtfulRate.matches(last.text) && norm(name).endsWith(norm(last.text)) &&
                last.left-prior.right>maxOf(last.height,prior.height)*1.05f &&
                amount.left-last.right>last.height*.35f
        }

        fun merge(first: Inspection, second: Inspection, band: OcrBox? = null): Proposal {
            val items=first.receipt.items.toMutableList()
            val pairs=mutableListOf<Pair<LabProduct,LabProduct>>()
            if (minOf(first.height,first.width,second.height,second.width)<1) {
                return Proposal(first,second,first.receipt,true)
            }
            for (left in first.trace.products) {
                val a=left.amount ?: continue
                if (left.adjustment || (a.corrected && band == null) || items[left.index].totalPriceKurus < 0) continue
                if (band != null && (a.box.centerY < band.top || a.box.centerY >= band.bottom)) continue
                for (right in second.trace.products) {
                    val b=right.amount ?: continue
                    if (right.adjustment || b.corrected || second.receipt.items[right.index].totalPriceKurus<0) continue
                    if (band != null && "PRODUCTS" !in b.passes) continue
                    if (overlap(a.box,first,b.box,second)>=.56) pairs+=left to right
                }
            }
            val usedLeft=pairs.groupingBy { it.first.index }.eachCount()
            val usedRight=pairs.groupingBy { it.second.index }.eachCount()
            val changed=mutableSetOf<Int>()
            val alternativePrices = mutableMapOf<String, ReceiptPriceObservation>()
            var review=first.receipt.requiresOcrReview
            for ((a,b) in pairs) {
                val base=items[a.index]
                val candidate=second.receipt.items[b.index]
                val unique = usedLeft[a.index] == 1 && usedRight[b.index] == 1
                if (!unique || a.amount?.corrected == true || candidate.totalPriceKurus != base.totalPriceKurus) {
                    val printed = b.amount
                    if (band != null && unique && printed != null && printed.value == candidate.totalPriceKurus && printed.value != base.totalPriceKurus) {
                        alternativePrices[base.id] = ReceiptPriceObservation(printed.value, printed.box, printed.passes)
                    }
                    items[a.index]=base.copy(confidenceWarning=true)
                    review=true
                    continue
                }
                if (candidate.confidenceWarning || !usableName(base.name,candidate.name)) continue
                val p=b.amount ?: continue
                val raw=buildString {
                    b.prior?.let { append(second.trace.rows[it].words.joinToString(" ",transform=LabWord::text)) }
                    append(second.trace.rows[b.row].words.take(p.first).joinToString(" ",transform=LabWord::text))
                    b.following?.let { append(second.trace.rows[it].words.joinToString(" ",transform=LabWord::text)) }
                }
                if (norm(candidate.name) !in norm(raw)) continue
                items[a.index]=base.copy(name=candidate.name,confidenceWarning=true)
                changed+=a.index
                review=true
            }
            return Proposal(first, second, first.receipt.copy(items = items, requiresOcrReview = review), true, changed,
                alternativePrices)
        }

        private fun usableName(first: String, second: String): Boolean {
            val a=norm(first); val b=norm(second)
            if (a.isEmpty() || a==b || b.length !in 4..100 || second.count(Char::isLetter)<3) return false
            if (metadata.containsMatchIn(ReceiptTextTokenizer.normalizeForComparison(second)) ||
                sensitiveShape.containsMatchIn(second)) return false
            val lettersA=a.filter(Char::isLetter)
            val lettersB=b.filter(Char::isLetter)
            // Permit growth of a name, or removal of a numeric suffix where the written letters agree.
            if (a in b || b in a && lettersA==lettersB) return true
            // Preserve a substantial common name fragment on both reads.
            return longestCommonSubsequence(lettersA,lettersB)*2.0 / maxOf(1,lettersA.length+lettersB.length)>=.70
        }

        private fun longestCommonSubsequence(a: String,b: String): Int {
            if (a.length>100 || b.length>100) return 0
            val dp=IntArray(b.length+1)
            for (letter in a) {
                var previous=0
                for (i in b.indices) {
                    val old=dp[i+1]
                    dp[i+1]=if (letter==b[i]) previous+1 else maxOf(dp[i],old)
                    previous=old
                }
            }
            return dp.last()
        }

        private fun overlap(a: OcrBox, aFrame: Inspection, b: OcrBox, bFrame: Inspection): Double {
            val ax0=a.left.toDouble()/aFrame.width
            val ax1=a.right.toDouble()/aFrame.width
            val ay0=a.top.toDouble()/aFrame.height
            val ay1=a.bottom.toDouble()/aFrame.height
            val bx0=b.left.toDouble()/bFrame.width
            val bx1=b.right.toDouble()/bFrame.width
            val by0=b.top.toDouble()/bFrame.height
            val by1=b.bottom.toDouble()/bFrame.height
            val aw=ax1-ax0; val ah=ay1-ay0; val bw=bx1-bx0; val bh=by1-by0
            if (minOf(ah,bh)<=0) return 0.0
            val height=maxOf(0.0,minOf(ay1,by1)-maxOf(ay0,by0))
            if (height/minOf(ah,bh)<.64 || abs((ay0+ay1-by0-by1)/2)>.38*maxOf(ah,bh)) return 0.0
            val intersection=height*maxOf(0.0,minOf(ax1,bx1)-maxOf(ax0,bx0))
            val union=aw*ah+bw*bh-intersection
            return if (union>0) intersection/union else 0.0
        }
    }
}
