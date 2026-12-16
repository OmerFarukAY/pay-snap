package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox

internal data class LabWord(val text:String, val box:OcrBox, val pass:String,
                            val left:Float,val top:Float,val right:Float,val bottom:Float) {
    val height:Float get()=bottom-top
}
internal data class LabAmount(val first:Int,val last:Int,val token:String,val value:Long,
                              val box:OcrBox,val passes:List<String>,val corrected:Boolean)
internal data class LabRow(val id:Int,val words:List<LabWord>,val amounts:List<LabAmount>,
                           var decision:String)
internal data class LabName(val name:String,val priorRow:Int?,val reason:String)
internal data class LabProduct(val index:Int,val row:Int,val amount:LabAmount?,val prior:Int?,val following:Int?,
                               val reason:String,val adjustment:Boolean)
internal class LabTrace(val candidateA:Boolean) {
    var header=-1
    var upper=-1
    val rows=mutableListOf<LabRow>()
    val products=mutableListOf<LabProduct>()
}
