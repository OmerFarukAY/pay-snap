package com.example.paysnap.ui.scanner.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.paysnap.domain.model.OcrResult
import com.example.paysnap.ui.theme.paySnapColors
import com.example.paysnap.util.CoordinateTransformer

@Composable
fun ReceiptBoundingBoxOverlay(
    ocrResult: OcrResult,
    modifier: Modifier = Modifier,
    fillColor: Color = MaterialTheme.paySnapColors.success.copy(alpha = 0.16f),
    strokeColor: Color = MaterialTheme.paySnapColors.success
) {
    Canvas(modifier = modifier) {
        val viewWidth = size.width
        val viewHeight = size.height

        val strokeWidth = 1.75.dp.toPx()
        val cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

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
            drawRoundRect(
                color = fillColor,
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = cornerRadius
            )

            // Net dış çerçeve
            drawRoundRect(
                color = strokeColor,
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = cornerRadius,
                style = Stroke(width = strokeWidth)
            )
        }
    }
}

