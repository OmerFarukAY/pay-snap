package com.omerfarukay.paysnap.features.receipts.util

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import kotlin.math.min

/**
 * Compose Canvas üzerinde çizim için dönüştürülmüş piksel koordinatları.
 * Pure Kotlin veri sınıfıdır.
 */
data class TransformedBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = kotlin.math.max(0f, right - left)
    val height: Float get() = kotlin.math.max(0f, bottom - top)
}

object CoordinateTransformer {

    /**
     * Orijinal görsel üzerindeki [box] koordinatlarını, [ContentScale.Fit] ile ekrana yerleşen
     * görünümün ([viewWidth] x [viewHeight]) letterbox ofsetlerini ve ölçeğini hesaba katarak dönüştürür.
     */
    fun transform(
        box: OcrBox,
        imageWidth: Int,
        imageHeight: Int,
        viewWidth: Float,
        viewHeight: Float
    ): TransformedBox? {
        if (imageWidth <= 0 || imageHeight <= 0 ||
            !viewWidth.isFinite() || !viewHeight.isFinite() ||
            viewWidth <= 0f || viewHeight <= 0f
        ) {
            return null
        }

        val scale = min(viewWidth / imageWidth.toFloat(), viewHeight / imageHeight.toFloat())
        val offsetX = (viewWidth - (imageWidth * scale)) / 2f
        val offsetY = (viewHeight - (imageHeight * scale)) / 2f

        val left = offsetX + (box.left * scale)
        val top = offsetY + (box.top * scale)
        val right = offsetX + (box.right * scale)
        val bottom = offsetY + (box.bottom * scale)

        return TransformedBox(
            left = left,
            top = top,
            right = right,
            bottom = bottom
        )
    }
}

