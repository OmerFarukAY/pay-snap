package com.omerfarukay.paysnap.features.receipts.data.ocr

import android.net.Uri
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import java.io.Closeable

internal interface ReceiptOcrEngine : Closeable {
    suspend fun read(uri: Uri): ReceiptEngineScan?
    suspend fun readAdvanced(uri: Uri): ReceiptEngineScan? = read(uri)
}

internal data class ReceiptEngineScan(
    val ocr: OcrResult,
    val parsed: ParsedReceipt,
    val advancedApplied: Boolean = false,
)
