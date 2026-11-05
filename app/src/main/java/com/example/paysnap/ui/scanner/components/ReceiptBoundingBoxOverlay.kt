package com.example.paysnap.ui.scanner.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.paysnap.domain.model.OcrResult
import com.example.paysnap.util.CoordinateTransformer

@Composable
fun ReceiptBoundingBoxOverlay(
    ocrResult: OcrResult,
    modifier: Modifier = Modifier,
    fillColor: Color = Color(0x3300C853), // Yarı saydam neon yeşil
    strokeColor: Color = Color(0xFF00C853) // Net yeşil dış çerçeve
) {
    Canvas(modifier = modifier) {
        val viewWidth = size.width
        val viewHeight = size.height

        val strokeWidth = 2.dp.toPx()

        for (line in ocrResult.lines) {
            val box = line.box ?: continue
            val transformed = CoordinateTransformer.transform(
                box = box,
                imageWidth = ocrResult.imageWidth,
                imageHeight = ocrResult.imageHeight,
                viewWidth = viewWidth,
                viewHeight = viewHeight
            ) ?: continue

            val topLeft = Offset(transformed.left, transformed.top)
            val rectSize = Size(transformed.width, transformed.height)

            // Yarı saydam arka plan dolgusu
            drawRect(
                color = fillColor,
                topLeft = topLeft,
                size = rectSize
            )

            // Net dış çerçeve
            drawRect(
                color = strokeColor,
                topLeft = topLeft,
                size = rectSize,
                style = Stroke(width = strokeWidth)
            )
        }
    }
}

