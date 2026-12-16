package com.omerfarukay.paysnap.features.receipts.data.ocr

import android.content.Context
import android.net.Uri
import android.os.Build
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.parser.PaddlePreviewPolicy
import com.omerfarukay.paysnap.features.receipts.domain.parser.ReceiptHybridLab
import com.omerfarukay.paysnap.features.receipts.lab.LabPaddle
import com.omerfarukay.paysnap.features.receipts.lab.AdvancedReceipt39
import com.omerfarukay.paysnap.features.receipts.lab.ReceiptInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal fun createReceiptPreviewEngine(context: Context, mlKit: ReceiptOcrService): ReceiptOcrEngine? =
    if (Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "x86_64" }) {
        PaddlePreviewEngine(context.applicationContext, mlKit)
    } else {
        null
    }

internal class PaddlePreviewEngine(
    private val context: Context,
    private val mlKit: ReceiptOcrService,
    private val paddle: LabPaddle = LabPaddle(context),
) : ReceiptOcrEngine {
    private val scanGate = Mutex()
    private val advanced = AdvancedReceipt39(context)

    internal data class Comparison(
        val primary: ReceiptEngineScan,
        val selected: ReceiptEngineScan,
        val regionalAttempted: Boolean,
        val regionalRead: Boolean,
        val nameChanges: Int,
    )

    override suspend fun read(uri: Uri): ReceiptEngineScan? = scanGate.withLock {
        val raw = paddle.read(uri) ?: return@withLock null
        if (raw.lines.isEmpty()) return@withLock null
        val primary = inspect(raw)
        if (primary.read.products.isEmpty()) return@withLock null
        ReceiptEngineScan(raw, PaddlePreviewPolicy.annotate(primary, primary.receipt))
    }

    override suspend fun readAdvanced(uri: Uri): ReceiptEngineScan? = scanGate.withLock {
        val raw = paddle.read(uri) ?: return@withLock null
        if (raw.lines.isEmpty()) return@withLock null
        val primary = inspect(raw)
        val input = withContext(Dispatchers.Default) { ReceiptInk(raw, primary) }
        val proposed = advanced.detect(uri, raw, input)
        if (proposed == null || proposed.items.none { !it.adjustment }) {
            val fallback = PaddlePreviewPolicy.annotate(primary, primary.receipt)
            if (primary.read.products.isEmpty()) return@withLock null
            return@withLock ReceiptEngineScan(raw, fallback.copy(requiresOcrReview = true))
        }
        val receipt = primary.receipt.copy(
            items = proposed.items.map { it.item },
            detectedTotalKurus = proposed.total,
            requiresOcrReview = proposed.review,
        )
        ReceiptEngineScan(raw, PaddlePreviewPolicy.annotate(primary, receipt), advancedApplied = true)
    }

    // The optional second pass is retained for the historical regression fixture only.
    internal suspend fun compare(uri: Uri): Comparison? = scanGate.withLock {
        val raw = paddle.read(uri) ?: return@withLock null
        if (raw.lines.isEmpty()) return@withLock null
        compareResult(uri, raw)
    }

    private suspend fun inspect(raw: OcrResult) =
        withContext(Dispatchers.Default) { ReceiptHybridLab.inspect(raw) }

    private suspend fun compareResult(uri: Uri, raw: OcrResult): Comparison {
        val first = inspect(raw)
        val primary = ReceiptEngineScan(raw, PaddlePreviewPolicy.annotate(first, first.receipt))
        val band = PaddlePreviewPolicy.oneSuspectBand(first)
            ?: return Comparison(primary, primary, false, false, 0)
        val regional = mlKit.readPreviewBand(context, uri, raw, band)
            ?: return Comparison(primary, primary, true, false, 0)
        val proposal = withContext(Dispatchers.Default) {
            ReceiptHybridLab.merge(first, ReceiptHybridLab.inspect(regional), band)
        }
        val selected = ReceiptEngineScan(
            raw, PaddlePreviewPolicy.annotate(first, proposal.receipt, proposal.alternativePrices),
        )
        return Comparison(primary, selected, true, true, proposal.changedItems.size)
    }

    override fun close() {
        try { advanced.close() } finally { paddle.close() }
    }
}
