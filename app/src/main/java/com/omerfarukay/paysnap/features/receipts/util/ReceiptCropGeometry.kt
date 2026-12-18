package com.omerfarukay.paysnap.features.receipts.util

import kotlin.math.abs
import kotlin.math.roundToInt

enum class CropHandle {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    TOP,
    BOTTOM,
    LEFT,
    RIGHT,
    MOVE,
}

data class PixelCropBounds(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

data class DisplayedImageRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

/**
 * Normalized [0f, 1f] crop rectangle relative to the upright displayed receipt image.
 */
data class NormalizedCropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    val isFullFrame: Boolean
        get() = left <= 0.002f && top <= 0.002f && right >= 0.998f && bottom >= 0.998f

    fun toPixelBounds(imageWidth: Int, imageHeight: Int): PixelCropBounds {
        val safeW = imageWidth.coerceAtLeast(1)
        val safeH = imageHeight.coerceAtLeast(1)
        val pxLeft = (left.coerceIn(0f, 1f) * safeW).roundToInt().coerceIn(0, safeW - 1)
        val pxTop = (top.coerceIn(0f, 1f) * safeH).roundToInt().coerceIn(0, safeH - 1)
        val pxRight = (right.coerceIn(0f, 1f) * safeW).roundToInt().coerceIn(pxLeft + 1, safeW)
        val pxBottom = (bottom.coerceIn(0f, 1f) * safeH).roundToInt().coerceIn(pxTop + 1, safeH)
        return PixelCropBounds(
            left = pxLeft,
            top = pxTop,
            width = (pxRight - pxLeft).coerceAtLeast(1),
            height = (pxBottom - pxTop).coerceAtLeast(1),
        )
    }

    fun resizedBy(
        handle: CropHandle,
        deltaNormX: Float,
        deltaNormY: Float,
        minSpan: Float = ReceiptCropGeometry.MIN_NORMALIZED_SPAN,
    ): NormalizedCropRect {
        val safeMin = minSpan.coerceIn(0.02f, 0.9f)
        return when (handle) {
            CropHandle.MOVE -> {
                val w = (right - left).coerceIn(safeMin, 1f)
                val h = (bottom - top).coerceIn(safeMin, 1f)
                val newLeft = (left + deltaNormX).coerceIn(0f, 1f - w)
                val newTop = (top + deltaNormY).coerceIn(0f, 1f - h)
                NormalizedCropRect(
                    left = newLeft,
                    top = newTop,
                    right = newLeft + w,
                    bottom = newTop + h,
                )
            }
            CropHandle.TOP_LEFT -> copy(
                left = (left + deltaNormX).coerceIn(0f, right - safeMin),
                top = (top + deltaNormY).coerceIn(0f, bottom - safeMin),
            )
            CropHandle.TOP_RIGHT -> copy(
                right = (right + deltaNormX).coerceIn(left + safeMin, 1f),
                top = (top + deltaNormY).coerceIn(0f, bottom - safeMin),
            )
            CropHandle.BOTTOM_LEFT -> copy(
                left = (left + deltaNormX).coerceIn(0f, right - safeMin),
                bottom = (bottom + deltaNormY).coerceIn(top + safeMin, 1f),
            )
            CropHandle.BOTTOM_RIGHT -> copy(
                right = (right + deltaNormX).coerceIn(left + safeMin, 1f),
                bottom = (bottom + deltaNormY).coerceIn(top + safeMin, 1f),
            )
            CropHandle.TOP -> copy(
                top = (top + deltaNormY).coerceIn(0f, bottom - safeMin),
            )
            CropHandle.BOTTOM -> copy(
                bottom = (bottom + deltaNormY).coerceIn(top + safeMin, 1f),
            )
            CropHandle.LEFT -> copy(
                left = (left + deltaNormX).coerceIn(0f, right - safeMin),
            )
            CropHandle.RIGHT -> copy(
                right = (right + deltaNormX).coerceIn(left + safeMin, 1f),
            )
        }
    }
}

object ReceiptCropGeometry {
    const val MIN_NORMALIZED_SPAN = 0.08f

    /**
     * Computes the ContentScale.Fit image rectangle inside a container of [viewWidth] x [viewHeight].
     */
    fun computeDisplayedImageRect(
        imageWidth: Int,
        imageHeight: Int,
        viewWidth: Float,
        viewHeight: Float,
    ): DisplayedImageRect? {
        if (imageWidth <= 0 || imageHeight <= 0 || viewWidth <= 0f || viewHeight <= 0f) {
            return null
        }
        val scaleX = viewWidth / imageWidth.toFloat()
        val scaleY = viewHeight / imageHeight.toFloat()
        val scale = minOf(scaleX, scaleY)
        val renderedWidth = imageWidth * scale
        val renderedHeight = imageHeight * scale
        val offsetX = (viewWidth - renderedWidth) / 2f
        val offsetY = (viewHeight - renderedHeight) / 2f
        return DisplayedImageRect(
            left = offsetX,
            top = offsetY,
            width = renderedWidth,
            height = renderedHeight,
        )
    }

    /**
     * Hit-tests corners first, then edges, then the interior move region.
     */
    fun hitTestHandle(
        touchX: Float,
        touchY: Float,
        cropLeft: Float,
        cropTop: Float,
        cropRight: Float,
        cropBottom: Float,
        handleTouchRadiusPx: Float,
    ): CropHandle? {
        val r = handleTouchRadiusPx.coerceAtLeast(12f)

        val nearLeft = abs(touchX - cropLeft) <= r
        val nearRight = abs(touchX - cropRight) <= r
        val nearTop = abs(touchY - cropTop) <= r
        val nearBottom = abs(touchY - cropBottom) <= r

        if (nearLeft && nearTop) return CropHandle.TOP_LEFT
        if (nearRight && nearTop) return CropHandle.TOP_RIGHT
        if (nearLeft && nearBottom) return CropHandle.BOTTOM_LEFT
        if (nearRight && nearBottom) return CropHandle.BOTTOM_RIGHT

        val withinHorizontal = touchX in (cropLeft - r)..(cropRight + r)
        val withinVertical = touchY in (cropTop - r)..(cropBottom + r)

        if (nearTop && withinHorizontal) return CropHandle.TOP
        if (nearBottom && withinHorizontal) return CropHandle.BOTTOM
        if (nearLeft && withinVertical) return CropHandle.LEFT
        if (nearRight && withinVertical) return CropHandle.RIGHT

        if (touchX in cropLeft..cropRight && touchY in cropTop..cropBottom) {
            return CropHandle.MOVE
        }
        return null
    }
}
