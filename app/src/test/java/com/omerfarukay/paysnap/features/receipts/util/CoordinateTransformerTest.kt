package com.omerfarukay.paysnap.features.receipts.util

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CoordinateTransformerTest {

    @Test
    fun transform_verticalLetterbox_centersAndScalesCorrectly() {
        // Landscape görsel (1000 x 500) -> Portrait ekran (500 x 1000)
        // scale = min(500/1000, 1000/500) = 0.5
        // scaled image: 500 x 250
        // offsetX = (500 - 500) / 2 = 0
        // offsetY = (1000 - 250) / 2 = 375
        val imageWidth = 1000
        val imageHeight = 500
        val viewWidth = 500f
        val viewHeight = 1000f

        val box = OcrBox(left = 100, top = 50, right = 300, bottom = 150)
        val transformed = CoordinateTransformer.transform(box, imageWidth, imageHeight, viewWidth, viewHeight)

        assertNotNull(transformed)
        transformed?.let {
            assertEquals(50f, it.left, 0.001f) // 0 + 100 * 0.5
            assertEquals(400f, it.top, 0.001f) // 375 + 50 * 0.5
            assertEquals(150f, it.right, 0.001f) // 0 + 300 * 0.5
            assertEquals(450f, it.bottom, 0.001f) // 375 + 150 * 0.5
            assertEquals(100f, it.width, 0.001f)
            assertEquals(50f, it.height, 0.001f)
        }
    }

    @Test
    fun transform_horizontalLetterbox_centersAndScalesCorrectly() {
        // Portrait görsel (500 x 1000) -> Landscape ekran (1000 x 500)
        // scale = min(1000/500, 500/1000) = 0.5
        // scaled image: 250 x 500
        // offsetX = (1000 - 250) / 2 = 375
        // offsetY = (500 - 500) / 2 = 0
        val imageWidth = 500
        val imageHeight = 1000
        val viewWidth = 1000f
        val viewHeight = 500f

        val box = OcrBox(left = 50, top = 100, right = 150, bottom = 300)
        val transformed = CoordinateTransformer.transform(box, imageWidth, imageHeight, viewWidth, viewHeight)

        assertNotNull(transformed)
        transformed?.let {
            assertEquals(400f, it.left, 0.001f) // 375 + 50 * 0.5
            assertEquals(50f, it.top, 0.001f) // 0 + 100 * 0.5
            assertEquals(450f, it.right, 0.001f) // 375 + 150 * 0.5
            assertEquals(150f, it.bottom, 0.001f) // 0 + 300 * 0.5
        }
    }

    @Test
    fun transform_zeroSizeOrNegative_returnsNull() {
        val box = OcrBox(left = 10, top = 10, right = 50, bottom = 50)

        assertNull(CoordinateTransformer.transform(box, 0, 100, 200f, 200f))
        assertNull(CoordinateTransformer.transform(box, 100, 0, 200f, 200f))
        assertNull(CoordinateTransformer.transform(box, 100, 100, 0f, 200f))
        assertNull(CoordinateTransformer.transform(box, 100, 100, 200f, 0f))
        assertNull(CoordinateTransformer.transform(box, -1, 100, 200f, 200f))
    }
}

