package com.omerfarukay.paysnap.features.receipts.lab

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import com.omerfarukay.paysnap.features.receipts.domain.parser.LabAmount
import com.omerfarukay.paysnap.features.receipts.domain.parser.LabRow
import com.omerfarukay.paysnap.features.receipts.domain.parser.ReceiptHybridLab
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

internal data class EvidenceBox(val l: Double, val t: Double, val r: Double, val b: Double) {
    val x get() = (l + r) / 2
    val y get() = (t + b) / 2
    val w get() = r - l
    val h get() = b - t
    val area get() = w.coerceAtLeast(0.0) * h.coerceAtLeast(0.0)
    fun overlap(other: EvidenceBox): Double =
        (minOf(r, other.r) - maxOf(l, other.l)).coerceAtLeast(0.0) *
            (minOf(b, other.b) - maxOf(t, other.t)).coerceAtLeast(0.0)
    fun coverage(other: EvidenceBox) = overlap(other) / maxOf(1.0, area)
    fun inside(other: EvidenceBox, pad: Double = 0.0) =
        x in (other.l - pad)..(other.r + pad) && y in (other.t - pad)..(other.b + pad)
    fun shared(other: EvidenceBox) = overlap(other) / maxOf(1.0, minOf(area, other.area))
    fun same(other: EvidenceBox) = shared(other) >= .57 &&
        abs(y - other.y) <= .51 * maxOf(1.0, h, other.h) &&
        abs(x - other.x) <= .60 * maxOf(1.0, w, other.w)
    fun horizontallySeparate(other: EvidenceBox) = r <= other.l + 1.5 || other.r <= l + 1.5
    fun aligned(other: EvidenceBox, lean: Double) =
        (other.y - y - lean * (other.x - x)) / maxOf(1.0, h, other.h)

    companion object {
        fun of(b: OcrBox) = EvidenceBox(b.left.toDouble(), b.top.toDouble(), b.right.toDouble(), b.bottom.toDouble())
        fun union(boxes: List<EvidenceBox>) = EvidenceBox(
            boxes.minOf { it.l }, boxes.minOf { it.t }, boxes.maxOf { it.r }, boxes.maxOf { it.b },
        )
    }
}

internal data class InkToken(val row: Int, val index: Int)
internal data class VisualRole(val role: Int, val box: EvidenceBox, val score: Double)
internal data class SummaryTag(val role: String, val text: String, val box: EvidenceBox, val row: Int)
internal data class EvidenceItem(val item: ReceiptItem, val row: Int?, val anchor: LabAmount?, val adjustment: Boolean)
internal data class EvidenceDraft(
    val items: List<EvidenceItem>,
    val total: Long?,
    val review: Boolean,
    val totalProof: Pair<Proof39, SummaryTag>? = null,
    val changes: Set<String> = emptySet(),
)
internal data class Proof39(
    val role: Int,
    val box: EvidenceBox,
    val tokens: List<InkToken>,
    val text: String,
    val value: Long?,
    val score: Double,
    val anchor: LabAmount?,
)

internal class ReceiptInk(val raw: OcrResult, val inspection: ReceiptHybridLab.Inspection) {
    val rows: List<LabRow> = inspection.trace.rows
    val shape = raw.imageWidth.toDouble()
    val height = raw.imageHeight.toDouble()
    val draft = EvidenceDraft(
        inspection.receipt.items.mapIndexed { index, item ->
            val source = inspection.trace.products.firstOrNull { it.index == index }
            EvidenceItem(item, source?.row, source?.amount, source?.adjustment ?: (item.totalPriceKurus < 0))
        },
        inspection.receipt.detectedTotalKurus,
        inspection.receipt.requiresOcrReview || !inspection.receipt.isTotalMatched ||
            inspection.receipt.items.any { it.confidenceWarning },
    )
    val prices = rows.map { row ->
        val sorted = row.amounts.filter { a ->
            !a.corrected && a.first >= 0 && a.first <= a.last && a.last < row.words.size &&
                cents(row.words.subList(a.first, a.last + 1).joinToString(" ") { it.text }) == a.value
        }.sortedWith(compareBy({ it.last - it.first }, { it.box.width }))
        buildList {
            for (a in sorted) if (none { p: LabAmount ->
                p.value == a.value && EvidenceBox.of(p.box).shared(EvidenceBox.of(a.box)) >= .65
            }) add(a)
        }
    }
    val lean: Double = run {
        val angles = buildList {
            for ((i,row) in rows.withIndex()) for (p in prices[i]) {
                if (p.value < 0) continue
                val a = EvidenceBox.of(p.box)
                val word = row.words.firstOrNull { it.box.right <= a.l && it.text.any(Char::isLetter) } ?: continue
                val b = EvidenceBox.of(word.box)
                val gap = a.x - b.x
                if (gap < .35 * shape) continue
                val rise = (a.y - b.y) / gap
                if (abs(rise) < .10) add(rise)
            }
        }.sorted()
        if (angles.size < 4) 0.0 else (angles[(angles.size - 1) / 2] + angles[angles.size / 2]) / 2
    }
    val tags = rows.flatMapIndexed { rowIdx, row ->
        val words = row.words.sortedWith(compareBy({ it.box.left }, { it.box.top }))
        val local = buildList {
            for (start in words.indices) for (end in start until minOf(start + 3, words.size)) {
                val group = words.subList(start, end + 1)
                val boxes = group.map { EvidenceBox.of(it.box) }
                if (boxes.zipWithNext().any { (a,b) ->
                    abs(a.y - b.y) > .55 * maxOf(a.h,b.h) || b.l-a.r > 1.4 * maxOf(a.h,b.h)
                }) break
                val literal = group.joinToString(" ") { it.text }
                val key = fold(literal).replace("t0plam","toplam")
                val role = tagsByName[key] ?: if (key == "top" && literal.trim().endsWith(".")) "abbr" else null
                if (role != null) add(SummaryTag(role,key,EvidenceBox.union(boxes),rowIdx))
            }
        }
        local.filter { a -> local.none { b ->
            b.text.length > a.text.length && a.box.shared(b.box) > .85 && b.box.l <= a.box.l && b.box.r >= a.box.r
        } }
    }
    fun text(tokens: List<InkToken>): String = tokens.joinToString(" ") { rows[it.row].words[it.index].text.trim() }
}

private val currency = Regex("""(?:\b(?:TRY|TL|USD|EUR|GBP|CHF|CAD)\b|[₺$€£])""", RegexOption.IGNORE_CASE)
internal val onlyCurrency = Regex("""^(?:TL|TRY|USD|EUR|GBP|₺|€|$)$""",RegexOption.IGNORE_CASE)
private val amountPattern = Regex("""^([-−+]?)(?:(?:[0-9]{1,3}(?:[.,][0-9]{3})+|[0-9]+)[.,][0-9]{2})$""")
internal fun cents(raw: String): Long? {
    val text = currency.replace(raw,"").trim().removePrefix("*").filterNot(Char::isWhitespace)
    val matched = amountPattern.matchEntire(text) ?: return null
    val numeric = text.filter { it in '0'..'9' }.toLongOrNull() ?: return null
    return if (matched.groupValues[1] in listOf("-","−")) -numeric else numeric
}
internal fun fold(text: String): String = Normalizer.normalize(
    text.replace('ı','i').lowercase(Locale.ROOT).replace("ß","ss"), Normalizer.Form.NFKD,
).filter(Char::isLetterOrDigit)

private val tagsByName = buildMap {
    fun add(role: String, vararg keys: String) = keys.forEach { put(it,role) }
    add("net","toplam","toplamtutar","toplamtutari","geneltoplam","nettoplam","nettotal","total",
        "odenecek","odenecektutar","amountdue","tobepaid","totaldue","grandtotal")
    add("tax","kdv","topkdv","toplamkdv","kdvtoplam","kdvtoplami","vergi","tax","vat","taxtotal","matrah")
    add("subtotal","aratoplam","subtotal","bruttoplam")
    add("payment","nakit","nakittutar","nakittoplam","cash","kredikarti","bankakarti","kart","kartodeme","cashpaid")
    add("change","paraustu","paraninustu","change","changedue")
    add("id","fisno","fisnumarasi","islemno","vkn","terminalno","referansno")
    add("adjustment","indirim","toplamindirim","genelindirim","iskonto","kampanyaindirimi","discount","servisbedeli","bahsis")
}

internal fun trySafeTotal(draft: EvidenceDraft): Boolean = try {
    draft.items.fold(0L) { total, part -> Math.addExact(total,part.item.totalPriceKurus) }
    draft.items.filterNot { it.adjustment }.fold(0L) { total, part ->
        require(part.item.totalPriceKurus >= 0)
        Math.addExact(total,part.item.totalPriceKurus)
    }
    true
} catch (_: ArithmeticException) {
    false
} catch (_: IllegalArgumentException) {
    false
}
