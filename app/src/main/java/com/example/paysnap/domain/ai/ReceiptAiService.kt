package com.example.paysnap.domain.ai

import com.example.paysnap.domain.ai.model.AiCorrectionResult
import com.example.paysnap.domain.model.ReceiptItem

/**
 * Fiş onarımı ve içgörü üretimi için AI servis soyutlaması.
 * Testlerde FakeReceiptAiService enjekte edilerek gerçek ağ çağrısı yapılmadan test edilir.
 */
interface ReceiptAiService {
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

