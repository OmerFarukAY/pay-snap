package com.omerfarukay.paysnap.features.receipts.domain.model

/**
 * Android framework bağımlılığı olmayan (pure Kotlin) piksel koordinat kutusu.
 */
data class OcrBox(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = kotlin.math.max(0, right - left)
    val height: Int get() = kotlin.math.max(0, bottom - top)
    val centerX: Float get() = left + width / 2f
    val centerY: Float get() = top + height / 2f
}

/**
 * Android framework bağımlılığı olmayan (pure Kotlin) piksel noktası.
 */
data class OcrPoint(
    val x: Int,
    val y: Int
)

/**
 * Tek bir OCR kelime/token elemanı.
 */
data class OcrElement(
    val text: String,
    val box: OcrBox?,
    val angleDegrees: Float? = null,
    val confidence: Float? = null,
    val cornerPoints: List<OcrPoint> = emptyList(),
    val symbols: List<OcrSymbol> = emptyList(),
)

data class OcrSymbol(
    val text: String,
    val box: OcrBox?,
    val confidence: Float?,
    val cornerPoints: List<OcrPoint> = emptyList(),
)

enum class ReceiptOcrPass { NATURAL, ENHANCED, PRODUCTS, SUMMARY }

/**
 * Fiş üzerindeki tek bir metin satırı.
 */
data class OcrLine(
    val text: String,
    val box: OcrBox?,
    val angleDegrees: Float? = null,
    val confidence: Float? = null,
    val cornerPoints: List<OcrPoint> = emptyList(),
    val elements: List<OcrElement> = emptyList(),
    val pass: ReceiptOcrPass = ReceiptOcrPass.NATURAL,
)

/**
 * Birbirine bağlı metin satırlarından oluşan OCR bloğu.
 */
data class OcrBlock(
    val text: String,
    val lines: List<OcrLine>,
    val box: OcrBox?,
    val cornerPoints: List<OcrPoint> = emptyList()
)

/**
 * Tüm fişin ham OCR çözümleme sonucu.
 * [imageWidth] ve [imageHeight], EXIF yönelimi uygulandıktan sonraki (post-rotation) boyutlardır.
 */
data class OcrResult(
    val fullText: String,
    val blocks: List<OcrBlock>,
    val lines: List<OcrLine>,
    val imageWidth: Int,
    val imageHeight: Int,
    val meanConfidence: Float? = null,
    val skewAngleDegrees: Float = 0f,
    val requiresReview: Boolean = false,
)

