package com.omerfarukay.paysnap.features.receipts.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptCropGeometryTest {

    @Test
    fun `isFullFrame returns true for default rect and false when inset`() {
        assertTrue(NormalizedCropRect().isFullFrame)
        assertFalse(NormalizedCropRect(left = 0.05f, top = 0f, right = 1f, bottom = 1f).isFullFrame)
    }

    @Test
    fun `toPixelBounds maps normalized coordinates and clamps to image bounds`() {
        val rect = NormalizedCropRect(left = 0.1f, top = 0.25f, right = 0.9f, bottom = 0.75f)
        val bounds = rect.toPixelBounds(imageWidth = 1000, imageHeight = 2000)

        assertEquals(100, bounds.left)
        assertEquals(500, bounds.top)
        assertEquals(800, bounds.width)
        assertEquals(1000, bounds.height)
    }

    @Test
    fun `resizedBy enforces minimum span when dragging corner past opposite edge`() {
        val rect = NormalizedCropRect(left = 0.2f, top = 0.2f, right = 0.5f, bottom = 0.5f)
        val resized = rect.resizedBy(
            handle = CropHandle.TOP_LEFT,
            deltaNormX = 0.9f,
            deltaNormY = 0.9f,
            minSpan = 0.1f,
        )

        assertEquals(0.4f, resized.left, 0.0001f)
        assertEquals(0.4f, resized.top, 0.0001f)
        assertEquals(0.5f, resized.right, 0.0001f)
        assertEquals(0.5f, resized.bottom, 0.0001f)
    }

    @Test
    fun `resizedBy MOVE clamps within unit square without changing size`() {
        val rect = NormalizedCropRect(left = 0.2f, top = 0.2f, right = 0.6f, bottom = 0.7f)
        val moved = rect.resizedBy(
            handle = CropHandle.MOVE,
            deltaNormX = 0.8f,
            deltaNormY = -0.5f,
        )

        assertEquals(0.6f, moved.left, 0.0001f)
        assertEquals(0f, moved.top, 0.0001f)
        assertEquals(1f, moved.right, 0.0001f)
        assertEquals(0.5f, moved.bottom, 0.0001f)
    }

    @Test
    fun `computeDisplayedImageRect centers portrait image inside square container`() {
        val rect = ReceiptCropGeometry.computeDisplayedImageRect(
            imageWidth = 500,
            imageHeight = 1000,
            viewWidth = 1000f,
            viewHeight = 1000f,
        )
        assertNotNull(rect)
        assertEquals(250f, rect!!.left, 0.01f)
        assertEquals(0f, rect.top, 0.01f)
        assertEquals(500f, rect.width, 0.01f)
        assertEquals(1000f, rect.height, 0.01f)
    }

    @Test
    fun `hitTestHandle prioritizes corners over edges and interior`() {
        val handleCorner = ReceiptCropGeometry.hitTestHandle(
            touchX = 105f,
            touchY = 205f,
            cropLeft = 100f,
            cropTop = 200f,
            cropRight = 400f,
            cropBottom = 600f,
            handleTouchRadiusPx = 24f,
        )
        assertEquals(CropHandle.TOP_LEFT, handleCorner)

        val handleEdge = ReceiptCropGeometry.hitTestHandle(
            touchX = 250f,
            touchY = 204f,
            cropLeft = 100f,
            cropTop = 200f,
            cropRight = 400f,
            cropBottom = 600f,
            handleTouchRadiusPx = 24f,
        )
        assertEquals(CropHandle.TOP, handleEdge)

        val handleMove = ReceiptCropGeometry.hitTestHandle(
            touchX = 250f,
            touchY = 400f,
            cropLeft = 100f,
            cropTop = 200f,
            cropRight = 400f,
            cropBottom = 600f,
            handleTouchRadiusPx = 24f,
        )
        assertEquals(CropHandle.MOVE, handleMove)

        val handleOutside = ReceiptCropGeometry.hitTestHandle(
            touchX = 20f,
            touchY = 20f,
            cropLeft = 100f,
            cropTop = 200f,
            cropRight = 400f,
            cropBottom = 600f,
            handleTouchRadiusPx = 24f,
        )
        assertNull(handleOutside)
    }
}
