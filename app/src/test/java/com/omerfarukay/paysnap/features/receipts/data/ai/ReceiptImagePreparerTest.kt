package com.omerfarukay.paysnap.features.receipts.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptImagePreparerTest {

    @Test
    fun `tall receipt 911x3600 keeps crisp resolution without being crushed to 404x1600`() {
        val target = ReceiptImagePreparer.computeTargetDimensions(911, 3600)
        assertEquals(911, target.width)
        assertEquals(3600, target.height)
    }

    @Test
    fun `normal 3000x4000 photo downscales short edge to 1280 within pixel budget`() {
        val target = ReceiptImagePreparer.computeTargetDimensions(3000, 4000)
        assertEquals(1280, target.width)
        assertEquals(1707, target.height)
        assertTrue(target.width.toLong() * target.height <= 3_600_000L)
    }

    @Test
    fun `very tall stitched 1200x6000 receipt caps long edge at 3600`() {
        val target = ReceiptImagePreparer.computeTargetDimensions(1200, 6000)
        assertEquals(720, target.width)
        assertEquals(3600, target.height)
    }
}
