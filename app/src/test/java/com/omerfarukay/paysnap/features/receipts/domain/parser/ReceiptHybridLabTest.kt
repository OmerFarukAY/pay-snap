package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import org.junit.Assert.*
import org.junit.Test

class ReceiptHybridLabTest {
    @Test fun differentSummaryRemainsPrimaryAndOnlyObservedNameIsProposedForReview() {
        val first=read(950,Example("KAHVE",950,25))
        val second=read(9999,Example("SADE KAHVE",950,25))
        val result=ReceiptHybridLab.merge(first,second)
        assertEquals(950L,result.receipt.detectedTotalKurus)
        assertEquals("SADE KAHVE",result.receipt.items.single().name)
        assertEquals(950L,result.receipt.items.single().totalPriceKurus)
        assertTrue(result.receipt.items.single().confidenceWarning)
        assertTrue(result.receipt.requiresOcrReview)
    }

    @Test fun equalAmountsInSeparatePhysicalRowsKeepSeparateOwnership() {
        val first=read(1900,Example("KAHVE",950,25),Example("CAY",950,80))
        val second=read(1900,Example("ACI CAY",950,80),Example("SADE KAHVE",950,25))
        val result=ReceiptHybridLab.merge(first,second)
        assertEquals(listOf("SADE KAHVE","ACI CAY"),result.receipt.items.map(ReceiptItem::name))
        assertEquals(listOf(950L,950L),result.receipt.items.map(ReceiptItem::totalPriceKurus))
        assertEquals(1900L,result.receipt.calculatedTotalKurus)
    }

    @Test fun equalPriceFromASeparatePhysicalRowIsNotAnAssociation() {
        val first=read(950,Example("CAY",950,25))
        val second=read(950,Example("YESIL CAY",950,80))
        val result=ReceiptHybridLab.merge(first,second)
        assertEquals(first.receipt,result.receipt)
        assertTrue(result.changedItems.isEmpty())
    }

    @Test fun conflictingAmountsAtTheSameLocationAreFlaggedAndNotOverwritten() {
        val first=read(950,Example("KAHVE",950,25))
        val second=read(1050,Example("SADE KAHVE",1050,25))
        val result=ReceiptHybridLab.merge(first,second)
        assertEquals("KAHVE",result.receipt.items.single().name)
        assertEquals(950L,result.receipt.items.single().totalPriceKurus)
        assertTrue(result.receipt.items.single().confidenceWarning)
        assertTrue(result.changedItems.isEmpty())
    }

    @Test fun unsupportedNameAndCorrectedAmountCannotCreateProposals() {
        val first=read(950,Example("KAHVE",950,25))
        val second=read(950,Example("SADE KAHVE",950,25,rawName="YEMEK"))
        val third=read(950,Example("SADE KAHVE",950,25,corrected=true))
        assertTrue(ReceiptHybridLab.merge(first,second).changedItems.isEmpty())
        assertTrue(ReceiptHybridLab.merge(first,third).changedItems.isEmpty())
    }

    @Test fun regionKeepsTheConflictingPrintedValueForReviewWithoutChangingMoney() {
        val first = read(950, Example("KAHVE", 950, 25))
        val second = read(1050, Example("SADE KAHVE", 1050, 25, pass = "PRODUCTS"))
        val proposal = ReceiptHybridLab.merge(first, second, OcrBox(0, 20, 240, 45))
        val item = proposal.receipt.items.single()
        assertEquals(950L, item.totalPriceKurus)
        assertEquals(1050L, proposal.alternativePrices[item.id]?.minorUnits)
        assertEquals(OcrBox(175, 25, 210, 40), proposal.alternativePrices[item.id]?.box)
        assertTrue(item.confidenceWarning)
    }

    @Test fun regionCannotUseAnUnchangedWordOutsideTheNewCropAsExtraEvidence() {
        val first = read(950, Example("KAHVE", 950, 25))
        val elsewhere = read(1050, Example("SADE KAHVE", 1050, 25))
        val proposal = ReceiptHybridLab.merge(first, elsewhere, OcrBox(0, 20, 240, 45))
        assertEquals(first.receipt, proposal.receipt)
        assertTrue(proposal.alternativePrices.isEmpty())
    }

    private data class Example(
        val name:String,val cents:Long,val y:Int,val rawName:String=name,val corrected:Boolean=false,val pass:String="NATURAL",
    )

    private fun read(total:Long,vararg entries:Example):ReceiptHybridLab.Inspection {
        val trace=LabTrace(false)
        for ((index,entry) in entries.withIndex()) {
            val left=OcrBox(5,entry.y,100,entry.y+15)
            val right=OcrBox(175,entry.y,210,entry.y+15)
            val words=listOf(word(entry.rawName,left),word("9,50",right))
            val anchor=LabAmount(1,1,"9,50",entry.cents,right,listOf(entry.pass),entry.corrected)
            trace.rows+=LabRow(index,words,listOf(anchor),"selected")
            trace.products+=LabProduct(index,index,anchor,null,null,"original",false)
        }
        val receipt=ParsedReceipt(detectedTotalKurus=total,items=entries.map {
            ReceiptItem(name=it.name,quantity=1,totalPriceKurus=it.cents)
        })
        return ReceiptHybridLab.Inspection(ReceiptRead(OcrResult("", emptyList(), emptyList(), 240, 140), receipt), trace)
    }

    private fun word(value:String,box:OcrBox)=LabWord(value,box,"NATURAL",
        box.left.toFloat(),box.top.toFloat(),box.right.toFloat(),box.bottom.toFloat())
}
