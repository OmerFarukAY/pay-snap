package com.omerfarukay.paysnap.features.receipts.lab

import com.omerfarukay.paysnap.features.receipts.domain.parser.LabAmount
import kotlin.math.abs

internal const val START39 = 0
internal const val PRICE39 = 2
internal const val TAX39 = 4
internal const val NET39 = 5
internal const val OTHER39 = 6
internal const val FEATURE_COUNT39 = 46
internal const val LINK_COUNT39 = 15

internal enum class InkKind { TEXT, MONEY, MARK }
internal data class RelationNode39(
    val text: String, val box: EvidenceBox, val lead: EvidenceBox, val tokens: List<InkToken>,
    val row: Int, val tail: Boolean, val kind: InkKind, val confidence: Double,
    val tags: Set<String>, val amount: LabAmount? = null,
) {
    val value get() = amount?.value
    val unsafe get() = tags.isNotEmpty()
    fun hasDetector(role: Int, detectors: List<VisualRole>, cutoff: Double = .47) =
        detectors.any { it.role == role && it.score >= cutoff && box.coverage(it.box) >= .47 && box.inside(it.box,1.5) }
}

internal data class RelationEdge39(val from: Int, val to: Int, val features: FloatArray, val offset: Double)
internal data class RelationGraph39(val nodes: List<RelationNode39>, val features: List<FloatArray>, val edges: List<RelationEdge39>)

private val rate = Regex("""^\s*[%*]?\s*(\d{1,2})(?:[.,]0{1,2})?\s*%?\s*$""")
private val qty = Regex("""^\s*(?:\d{1,3}\s*[x×]|[x×]\s*\d{1,3}|\d{1,3}\s*(?:ad(?:et)?|pcs)\.?)\s*$""", RegexOption.IGNORE_CASE)
private val traits = listOf("net","abbr","tax","subtotal","payment","change","id","adjustment")
private val turkish = "şçöğüıİŞÇÖĞÜ"

internal fun relationGraph39(frame: ReceiptInk, ds: List<VisualRole>, check: () -> Unit): RelationGraph39 {
    val nodes = buildNodes(frame, ds, check)
    check(nodes.size <= 6500) { "Receipt above relation node limit" }
    val byValue = nodes.filter { it.kind == InkKind.MONEY }
    val byRole = (0..4).map { role -> ds.filter { it.role == role && it.score >= .10 } }
    val features = nodes.map { node -> check(); nodeFeatures(frame,node,byValue,byRole) }

    val prices = nodes.indices.filter { nodes[it].kind == InkKind.MONEY && (nodes[it].value ?: -1) >= 0 }
    val edges = buildList {
        val aligned = frame.lean
        for ((i,a) in nodes.withIndex()) {
            check()
            if (a.kind != InkKind.TEXT || a.unsafe || a.text.count(Char::isLetter) < 2) continue
            val candidate = prices.filter { ix ->
                val p = nodes[ix]
                abs(a.row-p.row) <= 3 && a.lead.horizontallySeparate(p.box) && a.tokens.none { it in p.tokens }
            }
            for (j in candidate) {
                val b = nodes[j]
                val d = a.lead.aligned(b.box,aligned)
                if (abs(d) > 1.40) continue
                val alternative = prices.asSequence().filter { it!=j }.map { nodes[it] }
                    .filter { abs(it.row-a.row)<=2 && a.lead.horizontallySeparate(it.box) }
                    .map { abs(a.lead.aligned(it.box,aligned)) }.toList()
                val best = alternative.minOrNull() ?: 3.0
                val feat = doubleArrayOf(
                    (b.box.x-a.lead.x)/frame.shape, d/1.4, abs(d)/1.4, (b.row-a.row)/3.0, flag(b.row==a.row),
                    minOf((b.box.l-a.lead.r)/frame.shape,1.0), minOf(3.0,best)/3,
                    minOf(1.0,alternative.count { it<abs(d) }/3.0),
                    minOf(4.0,maxOf(a.lead.h,b.box.h)/maxOf(1.0,minOf(a.lead.h,b.box.h)))/4,
                    flag(a.tail),flag(b.tags.isNotEmpty()),flag(a.box.l<.5*frame.shape),flag(b.box.x>a.lead.x),
                    flag(a.hasDetector(0,ds)),flag(b.hasDetector(2,ds)),
                )
                check(size < 18000) { "Receipt above relation edge limit" }
                add(RelationEdge39(i,j,FloatArray(LINK_COUNT39) { feat[it].toFloat() },d))
            }
        }
    }
    return RelationGraph39(nodes,features,edges)
}

private fun buildNodes(frame: ReceiptInk, ds: List<VisualRole>, check: () -> Unit): List<RelationNode39> {
    val confidence = wordConfidence(frame)
    val known = mutableSetOf<Pair<InkKind,List<InkToken>>>()
    val byRow = mutableMapOf<Int,MutableList<RelationNode39>>()
    val nodes = mutableListOf<RelationNode39>()
    fun emit(kind: InkKind, tokens: List<InkToken>, tail: Boolean = false, money: LabAmount? = null) {
        if (tokens.isEmpty() || !known.add(kind to tokens)) return
        val words = tokens.map { EvidenceBox.of(frame.rows[it.row].words[it.index].box) }
        val box = money?.let { EvidenceBox.of(it.box) } ?: EvidenceBox.union(words)
        if (box.area <= 0.0) return
        val row = tokens.first().row
        val lead = if (money != null) box else EvidenceBox.union(words.zip(tokens).filter { it.second.row==row }.map { it.first })
        val text = frame.text(tokens)
        if (kind == InkKind.MONEY && cents(text) != money?.value) return
        val own = frame.tags.filter { t ->
            abs(t.row - row) <= 1 && if (money != null) {
                t.box.r <= box.l + 2.0 && abs(t.box.aligned(box,frame.lean)) <= .52
            } else {
                (box.coverage(t.box) >= .64 && box.inside(t.box,1.5)) ||
                    (t.box.coverage(box)>=.70 && t.box.inside(box,1.5))
            }
        }.mapTo(mutableSetOf()) { it.role }
        val conf = tokens.mapNotNull { confidence[it] }
        val item = RelationNode39(text,box,lead,tokens,row,tail,kind,if (conf.isEmpty()) -1.0 else conf.average(),own,money)
        nodes.add(item)
        if (kind==InkKind.TEXT && !tail) byRow.getOrPut(row) { mutableListOf() }.add(item)
    }
    for ((j,row) in frame.rows.withIndex()) {
        check()
        val used = mutableSetOf<Int>()
        for (a in frame.prices[j]) {
            emit(InkKind.MONEY,(a.first..a.last).map { InkToken(j,it) },money=a)
            used.addAll(a.first..a.last)
        }
        val group = mutableListOf<InkToken>()
        fun flush() {
            if (group.isEmpty()) return
            val spans = buildList {
                add(group.toList())
                if (group.size > 1) {
                    for (item in group) add(listOf(item))
                    for (n in 2..3) addAll(group.windowed(n).map { it.toList() })
                    add(group.drop(1))
                    add(group.dropLast(1))
                }
            }
            for (tokens in spans) if (frame.text(tokens).any(Char::isLetter)) emit(InkKind.TEXT,tokens)
            group.clear()
        }
        for (index in row.words.indices.sortedBy { row.words[it].box.left }) {
            val w = row.words[index]
            val t = w.text
            val suitable = t.isNotBlank() && !onlyCurrency.matches(t.trim()) && cents(t)==null
            if (index in used || !suitable || rate.matches(t) && '%' in t || qty.matches(t)) {
                flush()
                if (index !in used && (rate.matches(t) || qty.matches(t))) emit(InkKind.MARK,listOf(InkToken(j,index)))
                continue
            }
            val box = EvidenceBox.of(w.box)
            if (rate.matches(t) && t.trim().length<=3) {
                emit(InkKind.MARK,listOf(InkToken(j,index)))
                if (ds.any { it.role==1 && it.score>=.20 && box.coverage(it.box)>=.5 && box.inside(it.box,1.5) }) {
                    flush()
                    continue
                }
            }
            if (group.isNotEmpty()) {
                val prev=EvidenceBox.of(row.words[group.last().index].box)
                if (box.l-prev.r>1.9*maxOf(1.0,prev.h,box.h) || abs(prev.aligned(box,frame.lean))>.69) flush()
            }
            group.add(InkToken(j,index))
        }
        flush()
    }
    for ((j,first) in byRow) for (lead in first) {
        check()
        if (lead.unsafe || lead.text.none(Char::isLetter)) continue
        for (next in byRow[j+1].orEmpty()) {
            if (next.unsafe || next.text.trim().length<2 || lead.tokens.size+next.tokens.size>10) continue
            val h=maxOf(1.0,lead.box.h,next.box.h)
            val d=lead.box.aligned(next.box,frame.lean)
            if (abs(lead.box.l-next.box.l)>1.18*h || d !in .53..2.05) continue
            if (frame.prices[j+1].any { abs(next.box.aligned(EvidenceBox.of(it.box),frame.lean))<.6 }) continue
            emit(InkKind.TEXT,lead.tokens+next.tokens,tail=true)
        }
    }
    return nodes
}

private fun wordConfidence(frame: ReceiptInk): Map<InkToken,Double> {
    val entries=mutableMapOf<String,MutableList<Pair<EvidenceBox,Double>>>()
    fun add(text: String,box: EvidenceBox,prob: Float?) {
        val value=prob?.toDouble()?.takeIf(Double::isFinite) ?: return
        entries.getOrPut(fold(text)) { mutableListOf() }.add(box to value.coerceIn(0.0,1.0))
    }
    for (line in frame.raw.lines) {
        line.box?.let { add(line.text,EvidenceBox.of(it),line.confidence) }
        for (part in line.elements) part.box?.let { add(part.text,EvidenceBox.of(it),part.confidence) }
    }
    return buildMap {
        for ((j,row) in frame.rows.withIndex()) for ((i,w) in row.words.withIndex()) {
            val box=EvidenceBox.of(w.box)
            val value=entries[fold(w.text)].orEmpty().filter { (b,_) -> box.coverage(b)>.45 && b.coverage(box)>.35 }
                .maxOfOrNull { it.second }
            if (value != null) put(InkToken(j,i),value)
        }
    }
}

private fun flag(yes: Boolean) = if (yes) 1.0 else 0.0

private fun nodeFeatures(frame: ReceiptInk, n: RelationNode39, money: List<RelationNode39>,
                         byRole: List<List<VisualRole>>): FloatArray {
    val text=n.text
    val length=maxOf(1,text.length)
    val b=n.box
    val data=mutableListOf(
        b.x/frame.shape,b.y/frame.height,b.w/frame.shape,b.h/frame.height,minOf(b.w/maxOf(1.0,b.h),70.0)/70,
        n.row/maxOf(1.0,frame.rows.size-1.0),minOf(1.0,length/64.0),minOf(n.tokens.size,10)/10.0,
        text.count(Char::isLetter)/length.toDouble(),text.count(Char::isDigit)/length.toDouble(),
        text.count(Char::isUpperCase)/length.toDouble(),text.count { it in turkish }/length.toDouble(),
        flag('%' in text),flag('*' in text),flag('₺' in text || "TL" in text.uppercase()),
        flag('-' in text || '−' in text),flag(',' in text || '.' in text),
        flag(n.kind==InkKind.MONEY),flag(n.kind==InkKind.MARK),flag(n.tail),maxOf(0.0,n.confidence),
        flag(n.confidence>=0),flag(qty.matches(text)),flag(rate.matches(text)),
    )
    data.addAll(traits.map { flag(it in n.tags) })
    for (d in byRole) {
        data.add(d.maxOfOrNull { b.coverage(it.box)*it.score } ?: 0.0)
        data.add(d.filter { b.coverage(it.box)>=.5 }.maxOfOrNull { it.score } ?: 0.0)
    }
    val near=money.asSequence().filter { abs(it.row-n.row)<=2 && n.tokens.none { t -> t in it.tokens } }
        .map { abs(n.lead.aligned(it.box,frame.lean)) }.minOrNull() ?: 4.0
    data.addAll(listOf(minOf(4.0,near)/4,minOf(1.0,frame.rows[n.row].words.size/12.0),
        minOf(1.0,money.size/25.0),frame.lean))
    check(data.size==FEATURE_COUNT39)
    return FloatArray(FEATURE_COUNT39) { data[it].toFloat() }
}
