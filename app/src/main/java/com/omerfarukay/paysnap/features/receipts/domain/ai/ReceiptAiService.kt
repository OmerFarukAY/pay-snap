package com.omerfarukay.paysnap.features.receipts.domain.ai

import com.omerfarukay.paysnap.features.receipts.domain.ai.model.AiCorrectionResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem

/**
 * Fiş onarımı ve içgörü üretimi için AI servis soyutlaması.
 * Testlerde FakeReceiptAiService enjekte edilerek gerçek ağ çağrısı yapılmadan test edilir.
 */
interface ReceiptAiService {
    val isConfigured: Boolean

    /**
     * Multimodal fiş görseli (opsiyonel) ve yerel OCR metni ile adisyonu onarır.
     */
    suspend fun repairReceipt(
        imageBytes: ByteArray?,
        rawOcrText: String
    ): Result<AiCorrectionResult>

    /**
     * Masanın harcamalarını özetleyen tek cümlelik opsiyonel AI içgörüsü üretir.
     */
    suspend fun generateShortInsight(
        items: List<ReceiptItem>,
        totalKurus: Long,
        merchantName: String?
    ): Result<String>
}

internal class ReceiptAiFailure(val reason: Reason) : Exception() {
    enum class Reason {
        NOT_CONFIGURED, OFFLINE, TIMEOUT, UNAUTHORIZED, QUOTA, MODEL_UNAVAILABLE, INVALID_RESPONSE, SERVICE_ERROR,
    }
}

