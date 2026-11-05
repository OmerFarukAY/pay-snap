package com.example.paysnap.domain.model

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
 * Fiş üzerindeki tek bir metin satırı.
 */
data class OcrLine(
    val text: String,
    val box: OcrBox?
)

/**
 * Birbirine bağlı metin satırlarından oluşan OCR bloğu.
 */
data class OcrBlock(
    val text: String,
    val lines: List<OcrLine>,
    val box: OcrBox?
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
    val imageHeight: Int
)

