package com.omerfarukay.paysnap.features.receipts.lab

import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import com.omerfarukay.paysnap.features.receipts.domain.parser.LabAmount
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.round

internal object ReceiptDecoder39 {
    private const val NAME=0
    private const val AMOUNT=2
    private const val TOTAL_TAX=3
    private const val TOTAL=4
    private val ghostNames=setOf("toplam","toplamkdv","kdv","aratoplam","indirim","paraustu","nakit")

    private fun nameProof(ink: ReceiptInk, det: VisualRole, ds: List<VisualRole>): Proof39? {
        val rect=det.box
        val pad=maxOf(2.0,rect.h*.13)
        val span=buildList {
            for ((j,row) in ink.rows.withIndex()) for ((i,word) in row.words.withIndex()) {
                val b=EvidenceBox.of(word.box)
                if (!b.inside(rect,pad) || b.coverage(rect)<.46 || word.text.isBlank() || onlyCurrency.matches(word.text.trim())) continue
                if (ds.any { it.role!=NAME && it.score>=det.score*.88 && b.inside(it.box) && b.coverage(it.box)>=.64 }) continue
                add(InkToken(j,i))
            }
        }.sortedWith(compareBy({ it.row },{ ink.rows[it.row].words[it.index].box.left },{ it.index }))
        val text=ink.text(span)
        val key=fold(text)
        return if (key.length<2 || text.length>180 || text.count(Char::isLetter)<2 || key in ghostNames) null
        else Proof39(NAME,rect,span,text,null,det.score,null)
    }

    private fun moneyProof(ink: ReceiptInk, det: VisualRole): Proof39? {
        val candidates=ink.prices.flatMapIndexed { j,ps ->
            ps.filter { a ->
                val b=EvidenceBox.of(a.box)
                a.value>=0 && (b.inside(det.box,det.box.h*.13) && b.coverage(det.box)>=.44 ||
                        det.box.inside(b) && det.box.coverage(b)>=.67)
            }.map { j to it }
        }.sortedWith(compareBy({ -EvidenceBox.of(it.second.box).coverage(det.box) },{ it.second.last-it.second.first }))
        if (candidates.isEmpty() || candidates.map { it.second.value }.toSet().size!=1) return null
        val (j,a)=candidates.first()
        val box=EvidenceBox.of(a.box)
        if (candidates.drop(1).any { !box.same(EvidenceBox.of(it.second.box)) }) return null
        val tokens=(a.first..a.last).map { InkToken(j,it) }
        val text=ink.text(tokens)
        check(cents(text)==a.value)
        return Proof39(det.role,box,tokens,text,a.value,det.score,a)
    }

    private fun printedNet(ink: ReceiptInk, candidates: List<Proof39>, names: List<Proof39>): Pair<Proof39,SummaryTag>? {
        val safe=buildList {
            for (n in candidates) {
                if (n.anchor==null) continue
                val box=n.box
                val rows=n.tokens.map { it.row }
                val tags=ink.tags.filter { tag ->
                    tag.role in setOf("net","abbr") && tag.box.r<=box.l &&
                        rows.any { abs(it-tag.row)<=1 } && abs(tag.box.aligned(box,ink.lean))<=.61
                }
                val tag=tags.minByOrNull { abs(it.box.aligned(box,ink.lean)) } ?: continue
                if (names.none { it.box.y<box.y } && ink.draft.items.none { a ->
                    a.item.totalPriceKurus>=0 && a.anchor?.let { EvidenceBox.of(it.box).y<box.y }==true
                }) continue
                if (tag.role=="abbr" && ink.tags.none { it.role in setOf("tax","subtotal","payment") && abs(it.row-tag.row)<=3 }) continue
                val own=abs(tag.box.aligned(box,ink.lean))
                if (ink.tags.any { t ->
                    t.role in setOf("tax","payment","subtotal","change","adjustment") && t.box.r<=box.l &&
                        abs(t.box.aligned(box,ink.lean))<=minOf(.50,own+.15) && abs(t.row-tag.row)<=1
                }) continue
                add(n to tag)
            }
        }
        return if (safe.map { it.first.value }.distinct().size==1) safe.maxByOrNull { it.first.score } else null
    }

    private fun relatedName(old: String, new: String): Boolean {
        val a=fold(old)
        val b=fold(new)
        return a.isNotEmpty() && b.isNotEmpty() && a!=b && b.length>=maxOf(3,ceil(.50*a.length).toInt()) &&
            (a.startsWith(b)||a.endsWith(b)||b.startsWith(a)||b.endsWith(a))
    }

    private data class PairIndex(val i: Int,val j: Int)
    private fun linkedVisual(names: List<Proof39>, prices: List<Proof39>, lean: Double): List<Pair<Proof39,Proof39>> {
        val a=names.sortedWith(compareBy({ it.box.y-lean*it.box.x },{ it.box.x }))
        val b=prices.sortedWith(compareBy({ it.box.y-lean*it.box.x },{ it.box.x }))
        if (a.isEmpty() || b.isEmpty() || maxOf(a.size,b.size)>80) return emptyList()
        data class Best(val score: Int, val variants: List<List<PairIndex>>)
        val end=Best(0,listOf(emptyList()))
        val dp=Array(a.size+1){ Array(b.size+1){end} }
        for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
            val n=a[i]
            val p=b[j]
            val choices=mutableListOf(dp[i+1][j],dp[i][j+1])
            val off=abs(n.box.aligned(p.box,lean))
            if ((n.box.r<=p.box.l || p.box.r<=n.box.l) && n.tokens.none { it in p.tokens } && off<=.63) {
                val gain=round(500+125*minOf(n.score,p.score)-170*off).toInt()
                val following=dp[i+1][j+1]
                choices.add(Best(following.score+gain,following.variants.map { listOf(PairIndex(i,j))+it }))
            }
            val high=choices.maxOf { it.score }
            dp[i][j]=Best(high,choices.filter { it.score==high }.flatMap { it.variants }.distinct().take(2))
        }
        return dp[0][0].variants.singleOrNull().orEmpty().map { a[it.i] to b[it.j] }
    }

    internal fun visual(ink: ReceiptInk, detectors: List<VisualRole>): EvidenceDraft {
        val ds=detectors.filter { it.score>=.30 && it.box.area>0 }.sortedByDescending { it.score }
        val proofs=mutableMapOf<Int,MutableList<Proof39>>()
        for (d in ds) {
            val p=when(d.role) {
                NAME -> nameProof(ink,d,ds)
                AMOUNT,TOTAL_TAX,TOTAL -> moneyProof(ink,d)
                else -> null
            } ?: continue
            val group=proofs.getOrPut(p.role) { mutableListOf() }
            if (group.none { p.box.same(it.box) || p.tokens.any(it.tokens::contains) }) group.add(p)
        }
        val names=proofs[NAME].orEmpty()
        val net=printedNet(ink,proofs[TOTAL].orEmpty(),names)
        val changes=mutableSetOf<String>()
        var total=ink.draft.total
        var stored: Pair<Proof39,SummaryTag>?=null
        if (net!=null && net.first.value!=total) {
            total=net.first.value
            stored=net
            changes.add("net_from_printed_token")
        }
        val original=ink.draft.items
        val kept=original.filterNot { ex ->
            val a=ex.anchor ?: return@filterNot false
            val box=EvidenceBox.of(a.box)
            !ex.adjustment && (
                net!=null && net.first.value==a.value && net.first.box.same(box) ||
                    proofs[TOTAL_TAX].orEmpty().any { p ->
                        p.score>=.56 && p.value==ex.item.totalPriceKurus && p.box.same(box) &&
                            ink.tags.any { it.role=="tax" && it.box.r<=box.l && abs(it.box.aligned(box,ink.lean))<=.35 }
                    }
            )
        }
        val items=(if (kept.isNotEmpty()) kept else original).toMutableList()
        if (items.size < original.size) changes.add("removed_positive_nonproduct")
        val taken=mutableSetOf<InkToken>()
        for ((n,a) in linkedVisual(names,proofs[AMOUNT].orEmpty(),ink.lean)) {
            if (n.tokens.any(taken::contains) || a.tokens.any(taken::contains)) continue
            if (net!=null && a.box.y>=net.first.box.y-.21*a.box.h) continue
            val nearby=items.indices.filter { i -> !items[i].adjustment && items[i].anchor?.let { EvidenceBox.of(it.box).same(a.box) }==true }
            if (nearby.size==1) {
                val i=nearby.single()
                val p=items[i]
                if (p.item.totalPriceKurus!=a.value) continue
                if (relatedName(p.item.name,n.text)) {
                    items[i]=p.copy(item=p.item.copy(name=n.text,confidenceWarning=true))
                    changes.add("bound_existing_name")
                }
                taken.addAll(n.tokens)
                taken.addAll(a.tokens)
            } else if (nearby.isEmpty() && minOf(n.score,a.score)>=.53 && a.anchor!=null && a.value!=null) {
                val conflict=items.any { p -> !p.adjustment && p.anchor?.let { anchor ->
                    val box=EvidenceBox.of(anchor.box)
                    abs(box.y-a.box.y)<.50*maxOf(1.0,box.h,a.box.h)
                }==true }
                if (conflict || net==null && items.isNotEmpty()) continue
                items.add(EvidenceItem(ReceiptItem(name=n.text,totalPriceKurus=a.value,confidenceWarning=true),
                    a.tokens.firstOrNull()?.row,a.anchor,false))
                taken.addAll(n.tokens)
                taken.addAll(a.tokens)
                changes.add("added_observed_product")
            }
        }
        return EvidenceDraft(items,total,ink.draft.review || changes.isNotEmpty(),stored,changes)
    }

    private data class Link(val name: Int,val price: Int,val strength: Double,val pair: Double)
    private data class Path(val utility: Int,val links: List<Link>)
    private val linkOrder=compareByDescending<Link> { it.strength }.thenBy { it.name }.thenBy { it.price }

    private fun pickLinks(ink: ReceiptInk, graph: RelationGraph39, inf: RelationInference39, check: () -> Unit): List<Link> {
        val ns=graph.nodes
        val prob=inf.roles
        val ready=graph.edges.mapIndexedNotNull { i,e ->
            val a=ns[e.from]
            val b=ns[e.to]
            val pa=prob[e.from][START39]
            val pb=prob[e.to][PRICE39]
            val pair=inf.pairs[i]
            val value=b.value ?: return@mapIndexedNotNull null
            if (pair<.60 || minOf(pa,pb)<.35 || abs(e.offset/1.40)>.70 || b.unsafe ||
                cents(b.text)!=value || value<0 || fold(a.text).isEmpty() || a.text.length>160 ||
                pb<=maxOf(prob[e.to][TAX39],prob[e.to][NET39],prob[e.to][OTHER39])) null
            else Link(e.from,e.to,round((pair*.68+pa*.17+pb*.15)*1e6)/1e6,pair)
        }
        fun groups(indices: Set<Int>, right: Boolean): List<List<Int>> {
            val answer=mutableListOf<MutableList<Int>>()
            val ordered=indices.sortedWith(compareBy({ ns[it].lead.y-ink.lean*ns[it].lead.x },{ ns[it].lead.x },{ it }))
            for (i in ordered) {
                val n=ns[i]
                val found=answer.filter { group ->
                    val p=ns[group.first()]
                    if (right) n.box.same(p.box) && n.value==p.value else {
                        abs(p.lead.aligned(n.lead,ink.lean))<=.39 &&
                            (n.tokens.any(p.tokens::contains)||n.lead.overlap(p.lead)>0||n.row==p.row)
                    }
                }
                if (found.isEmpty()) answer.add(mutableListOf(i))
                if (found.size==1) found.single().add(i)
            }
            return answer
        }
        val a=groups(ready.mapTo(mutableSetOf()) { it.name },false)
        val b=groups(ready.mapTo(mutableSetOf()) { it.price },true)
        if (a.isEmpty() || b.isEmpty() || maxOf(a.size,b.size)>80) return emptyList()
        fun inverse(v: List<List<Int>>) = v.flatMapIndexed { k,g -> g.map { it to k } }.toMap()
        val ai=inverse(a); val bi=inverse(b)
        val viable=ready.filter { it.name in ai && it.price in bi }
            .groupBy { PairIndex(ai.getValue(it.name),bi.getValue(it.price)) }.mapNotNull { (key,group) ->
            val first=group.minWith(linkOrder)
            val t=fold(ns[first.name].text)
            if (group.any { fold(ns[it.name].text)!=t && first.strength-it.strength<.014 }) null else key to first
        }.toMap()
        fun comparePaths(first: Path, second: Path): Int {
            if (first.utility!=second.utility) return first.utility.compareTo(second.utility)
            for (i in 0 until minOf(first.links.size,second.links.size)) {
                val order=linkOrder.compare(first.links[i],second.links[i])
                if (order!=0) return -order
            }
            return first.links.size.compareTo(second.links.size)
        }
        val dp=Array(a.size+1){ Array(b.size+1){Path(0,emptyList())} }
        for (i in a.indices.reversed()) {
            check()
            for (j in b.indices.reversed()) {
                val options=mutableListOf(dp[i+1][j],dp[i][j+1])
                viable[PairIndex(i,j)]?.let { e ->
                    val gain=round(10000*(e.strength-.42)).toInt()
                    if (gain>0) options.add(Path(gain+dp[i+1][j+1].utility,listOf(e)+dp[i+1][j+1].links))
                }
                dp[i][j]=options.maxWith(::comparePaths)
            }
        }
        val used=mutableSetOf<InkToken>()
        val boxes=mutableListOf<EvidenceBox>()
        return dp[0][0].links.sortedWith(linkOrder).filter { e ->
            val tokens=ns[e.name].tokens+ns[e.price].tokens
            val box=ns[e.price].box
            val take=tokens.none(used::contains)&&boxes.none(box::same)
            if(take){ used.addAll(tokens); boxes.add(box) }
            take
        }.sortedWith(compareBy({ ns[it.price].box.y },{ns[it.price].box.x}))
    }

    internal fun apply(ink: ReceiptInk, det: List<VisualRole>, graph: RelationGraph39, inf: RelationInference39,
                       check: () -> Unit): EvidenceDraft? {
        val baseline=visual(ink,det)
        val links=pickLinks(ink,graph,inf,check)
        val ns=graph.nodes
        fun proof(n: RelationNode39,role: Int,p: Double)=Proof39(role,n.box,n.tokens,n.text,n.value,p,n.amount)
        val nameProofs=links.map { proof(ns[it.name],NAME,it.pair) }
        val amounts=ns.mapIndexedNotNull { i,n ->
            val value=n.value
            if (n.kind==InkKind.MONEY && value!=null && value>=0 && cents(n.text)==value &&
                inf.roles[i][NET39]>=.68 && n.hasDetector(TOTAL,det,.28) &&
                n.tags.all { it=="net"||it=="abbr" }) proof(n,TOTAL,inf.roles[i][NET39]) else null
        }
        val proposal=printedNet(ink,amounts,nameProofs)
        val changes=baseline.changes.toMutableSet()
        val accepted=proposal?.takeIf { baseline.totalProof==null || baseline.total==it.first.value }
        var total=baseline.total
        var evidence=baseline.totalProof
        if (accepted!=null && total!=accepted.first.value) {
            total=accepted.first.value
            evidence=accepted
            changes.add("learned_printed_net")
        }
        val netBox=accepted?.first?.box ?: baseline.totalProof?.first?.box ?:
            printedNet(ink,ns.filter { it.kind==InkKind.MONEY && it.value==total && it.tags.any { tag -> tag=="net"||tag=="abbr" } }
                .map { proof(it,TOTAL,.5) },nameProofs)?.first?.box
        val items=baseline.items.toMutableList()
        for (link in links) {
            check()
            val name=ns[link.name]
            val price=ns[link.price]
            val value=price.value ?: continue
            val priceAnchor=price.amount ?: continue
            if (netBox!=null && price.box.y>=netBox.y-.20*price.box.h) continue
            val choices=items.indices.filter { i -> !items[i].adjustment && items[i].anchor?.let { price.box.same(EvidenceBox.of(it.box)) }==true }
            if (choices.size==1) {
                val idx=choices.single()
                val old=items[idx]
                if (old.item.totalPriceKurus==value && relatedName(old.item.name,name.text)) {
                    items[idx]=old.copy(item=old.item.copy(name=name.text,confidenceWarning=true))
                    changes.add("learned_name")
                }
                continue
            }
            if (choices.isNotEmpty() || netBox==null || link.pair<.78 ||
                !name.hasDetector(NAME,det,.44) || !price.hasDetector(AMOUNT,det,.49)) continue
            if (items.any { !it.adjustment && it.anchor?.let { a ->
                    abs(EvidenceBox.of(a.box).aligned(price.box,ink.lean))<.56
                }==true }) continue
            items.add(EvidenceItem(ReceiptItem(name=name.text,totalPriceKurus=value,confidenceWarning=true),price.row,priceAnchor,false))
            changes.add("learned_observed_product")
        }
        val draft=EvidenceDraft(items,total,baseline.review || changes.isNotEmpty(),evidence,changes)
        if (!trySafeTotal(draft)) return null
        return draft
    }
}
