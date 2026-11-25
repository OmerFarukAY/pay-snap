package com.example.paysnap.data.ocr

import android.content.Context
import android.net.Uri
import com.example.paysnap.domain.model.OcrBlock
import com.example.paysnap.domain.model.OcrBox
import com.example.paysnap.domain.model.OcrLine
import com.example.paysnap.domain.model.OcrResult
import com.example.paysnap.util.ImageUtils
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.Closeable
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ReceiptOcrService : Closeable {

    // Tek bir recognizer nesnesi oluşturulup yeniden kullanılır
    private val recognizer: TextRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /**
     * Verilen [uri] üzerindeki görseli ML Kit OCR ile analiz eder.
     * [imageWidth] ve [imageHeight], EXIF yönelimi uygulandıktan sonraki görsel boyutlarıdır.
     */
    suspend fun processImage(context: Context, uri: Uri): Result<OcrResult> = withContext(Dispatchers.IO) {
        try {
            val inputImage = ImageUtils.getPreprocessedInputImageFromUri(context, uri)
            val visionText = recognizer.process(inputImage).awaitCancellable()

            val ocrResult = mapVisionTextToOcrResult(visionText, inputImage.width, inputImage.height)
            Result.success(ocrResult)
        } catch (e: Exception) {
            if (e is CancellationException) {
                throw e // Coroutine iptal mekanizmasının yutulmaması şarttır
            }
            Result.failure(e)
        }
    }

    private fun mapVisionTextToOcrResult(
        visionText: Text,
        postRotationWidth: Int,
        postRotationHeight: Int
    ): OcrResult {
        val blocks = mutableListOf<OcrBlock>()
        val allLines = mutableListOf<OcrLine>()

        for (block in visionText.textBlocks) {
            val blockLines = mutableListOf<OcrLine>()
            for (line in block.lines) {
                val lineBox = line.boundingBox?.let {
                    OcrBox(left = it.left, top = it.top, right = it.right, bottom = it.bottom)
                }
                val ocrLine = OcrLine(
                    text = line.text,
                    box = lineBox
                )
                blockLines.add(ocrLine)
                allLines.add(ocrLine)
            }

            val blockBox = block.boundingBox?.let {
                OcrBox(left = it.left, top = it.top, right = it.right, bottom = it.bottom)
            }
            blocks.add(
                OcrBlock(
                    text = block.text,
                    lines = blockLines,
                    box = blockBox
                )
            )
        }

        return OcrResult(
            fullText = visionText.text,
            blocks = blocks,
            lines = allLines,
            imageWidth = postRotationWidth,
            imageHeight = postRotationHeight
        )
    }

    override fun close() {
        recognizer.close()
    }
}

/**
 * ML Kit Task yapısını iptal edilebilir coroutine yapısına çevirir.
 */
private suspend fun <T> Task<T>.awaitCancellable(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) {
            cont.resume(result)
        }
    }
    addOnFailureListener { exception ->
        if (cont.isActive) {
            cont.resumeWithException(exception)
        }
    }
    addOnCanceledListener {
        if (cont.isActive) {
            cont.cancel()
        }
    }
}

