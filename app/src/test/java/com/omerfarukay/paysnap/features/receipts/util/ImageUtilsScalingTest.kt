package com.omerfarukay.paysnap.features.receipts.util

import android.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class ImageUtilsScalingTest {

    @Test
    fun computeReceiptTargetDimensions_tallNarrowReceiptPreservesShortEdge() {
        val dims = ImageUtils.computeReceiptTargetDimensions(1200, 4800)
        assertEquals(900, dims.width)
        assertEquals(3600, dims.height)
        assertTrue(dims.width.toLong() * dims.height <= RECEIPT_MAX_TOTAL_PIXELS)
    }

    @Test
    fun computeReceiptTargetDimensions_standardCameraPhotoScalesShortEdgeTo1600() {
        val dims = ImageUtils.computeReceiptTargetDimensions(3000, 4000)
        assertEquals(1600, dims.width)
        assertEquals(2133, dims.height)
        assertTrue(dims.width.toLong() * dims.height <= RECEIPT_MAX_TOTAL_PIXELS)
    }

    @Test
    fun computeReceiptTargetDimensions_extremeAspectRatioRespectsMaxLongEdgeAnd6MpCap() {
        val tall = ImageUtils.computeReceiptTargetDimensions(2400, 7200)
        assertEquals(1200, tall.width)
        assertEquals(3600, tall.height)
        assertTrue(max(tall.width, tall.height) <= RECEIPT_MAX_LONG_EDGE)
        assertTrue(tall.width.toLong() * tall.height <= RECEIPT_MAX_TOTAL_PIXELS)

        val square = ImageUtils.computeReceiptTargetDimensions(4000, 4000)
        assertEquals(1600, square.width)
        assertEquals(1600, square.height)
        assertTrue(square.width.toLong() * square.height <= RECEIPT_MAX_TOTAL_PIXELS)
    }

    @Test
    fun computeReceiptTargetDimensions_smallCropUpscalesBoundedTo2xAndInvalidReturnsZero() {
        val tinyTall = ImageUtils.computeReceiptTargetDimensions(550, 1800)
        assertEquals(1100, tinyTall.width)
        assertEquals(3600, tinyTall.height)

        val mediumSmall = ImageUtils.computeReceiptTargetDimensions(800, 1200)
        assertEquals(1280, mediumSmall.width)
        assertEquals(1920, mediumSmall.height)
        assertEquals(1280, min(mediumSmall.width, mediumSmall.height))

        val invalid = ImageUtils.computeReceiptTargetDimensions(0, 100)
        assertEquals(0, invalid.width)
        assertEquals(0, invalid.height)
    }

    @Test
    fun computeInSampleSize_returnsLargestPowerOfTwoNotBelowTarget() {
        assertEquals(2, ImageUtils.computeInSampleSize(4800, 6400, 1600, 2133))
        assertEquals(1, ImageUtils.computeInSampleSize(3000, 4000, 1600, 2133))
        assertEquals(1, ImageUtils.computeInSampleSize(0, 100, 100, 100))
    }

    @Test
    fun exifOrientationToTransform_mapsAllOrientationsCorrectly() {
        val normal = ImageUtils.exifOrientationToTransform(ExifInterface.ORIENTATION_NORMAL)
        assertEquals(0f, normal.rotationDegrees, 0.001f)
        assertFalse(normal.flipHorizontal)

        val rot90 = ImageUtils.exifOrientationToTransform(ExifInterface.ORIENTATION_ROTATE_90)
        assertEquals(90f, rot90.rotationDegrees, 0.001f)
        assertFalse(rot90.flipHorizontal)

        val rot180 = ImageUtils.exifOrientationToTransform(ExifInterface.ORIENTATION_ROTATE_180)
        assertEquals(180f, rot180.rotationDegrees, 0.001f)
        assertFalse(rot180.flipHorizontal)

        val rot270 = ImageUtils.exifOrientationToTransform(ExifInterface.ORIENTATION_ROTATE_270)
        assertEquals(270f, rot270.rotationDegrees, 0.001f)
        assertFalse(rot270.flipHorizontal)

        val flipH = ImageUtils.exifOrientationToTransform(ExifInterface.ORIENTATION_FLIP_HORIZONTAL)
        assertEquals(0f, flipH.rotationDegrees, 0.001f)
        assertTrue(flipH.flipHorizontal)

        val flipV = ImageUtils.exifOrientationToTransform(ExifInterface.ORIENTATION_FLIP_VERTICAL)
        assertEquals(180f, flipV.rotationDegrees, 0.001f)
        assertTrue(flipV.flipHorizontal)

        val transpose = ImageUtils.exifOrientationToTransform(ExifInterface.ORIENTATION_TRANSPOSE)
        assertEquals(90f, transpose.rotationDegrees, 0.001f)
        assertTrue(transpose.flipHorizontal)

        val transverse = ImageUtils.exifOrientationToTransform(ExifInterface.ORIENTATION_TRANSVERSE)
        assertEquals(270f, transverse.rotationDegrees, 0.001f)
        assertTrue(transverse.flipHorizontal)
    }
}
