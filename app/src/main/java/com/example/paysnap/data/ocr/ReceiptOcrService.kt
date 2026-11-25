package com.example.paysnap.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Point
import android.net.Uri
import com.example.paysnap.domain.model.OcrBlock
import com.example.paysnap.domain.model.OcrBox
import com.example.paysnap.domain.model.OcrElement
import com.example.paysnap.domain.model.OcrLine
import com.example.paysnap.domain.model.OcrPoint
import com.example.paysnap.domain.model.OcrResult
import com.example.paysnap.domain.model.ParsedReceipt
import com.example.paysnap.domain.parser.ReceiptGeometryParser
import com.example.paysnap.util.ImageUtils
import com.example.paysnap.util.ReceiptBitmapPreprocessor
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
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Saf Kotlin (JVM-test edilebilir) OCR kalite puanlama, eğiklik kestirimi ve
 * iki geçişli (Pass-1 / Pass-2) karar motoru.
 */
internal object ReceiptOcrScorer {

    private const val MAX_SINGLE_ITEM_COHERENCE_KURUS = 100_000_00L
    private const val MIN_PASS2_SKEW_DEGREES = 5.0f
    private const val MAX_INCOHERENT_IQR_DEGREES = 25.0f
    private const val MIN_CONFIDENCE_FOR_SINGLE_PASS = 0.70f

    /**
     * ML Kit older Play Services sürümlerinde güven skoru mevcut olmadığında 0f döndürür.
     * 0f ve sonlu olmayan değerler `null` ("mevcut değil") olarak normalleştirilir.
     */
    fun normalizeMlKitConfidence(rawConfidence: Float): Float? {
        return if (rawConfidence.isFinite() && rawConfidence > 0f) {
            rawConfidence.coerceAtMost(1f)
        } else {
            null
        }
    }

    private data class WeightedAngle(
        val angleDegrees: Float,
        val weight: Int,
        val isWide: Boolean
    )

    private fun deriveAngleFromCorners(cornerPoints: List<OcrPoint>): Float? {
        if (cornerPoints.size < 4) return null
        val dx = (cornerPoints[1].x - cornerPoints[0].x).toFloat()
        val dy = (cornerPoints[1].y - cornerPoints[0].y).toFloat()
        if (hypot(dx.toDouble(), dy.toDouble()) < 20.0) return null
        return Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    }

    private fun weightedQuantile(sorted: List<WeightedAngle>, q: Double): Float {
        val totalWeight = sorted.sumOf { it.weight.toDouble() }
        if (totalWeight <= 0.0) return 0f
        val target = q * totalWeight
        var cumulative = 0.0
        for (entry in sorted) {
            cumulative += entry.weight.toDouble()
            if (cumulative >= target) {
                return entry.angleDegrees
            }
        }
        return sorted.last().angleDegrees
    }

    /**
     * Geniş metin satırlarına öncelik vererek uzunluk-ağırlıklı medyan eğiklik açısını (derece) kestirir.
     * Açılar tutarsızsa (IQR > 25°) veya yeterli satır yoksa 0f döndürür.
     */
    fun estimateSkewAngleDegrees(lines: List<OcrLine>): Float {
        val candidates = lines.mapNotNull { line ->
            val rawAngle = line.angleDegrees?.takeIf { it.isFinite() }
                ?: deriveAngleFromCorners(line.cornerPoints)
                ?: return@mapNotNull null
            val box = line.box
            val isWide = box == null || box.width > 3 * box.height
            val weight = max(1, box?.width ?: line.text.length)
            WeightedAngle(
                angleDegrees = rawAngle.coerceIn(-180f, 180f),
                weight = weight,
                isWide = isWide
            )
        }

        val wideCandidates = candidates.filter { it.isWide }
        val selected = if (wideCandidates.size >= 2) wideCandidates else candidates
        if (selected.size < 2) return 0f

        val sorted = selected.sortedBy { it.angleDegrees }
        val q25 = weightedQuantile(sorted, 0.25)
        val q50 = weightedQuantile(sorted, 0.50)
        val q75 = weightedQuantile(sorted, 0.75)

        if ((q75 - q25) > MAX_INCOHERENT_IQR_DEGREES) {
            return 0f
        }
        return q50.coerceIn(-180f, 180f)
    }

    fun computeCoherenceScore(ocrResult: OcrResult, parsed: ParsedReceipt): Int {
        if (ocrResult.lines.isEmpty()) return -1000

        var score = 0
        if (parsed.detectedTotalKurus != null && parsed.isTotalMatched) {
            score += 50
        } else if (parsed.detectedTotalKurus != null && parsed.items.isNotEmpty()) {
            score += 10
        }

        if (parsed.items.isNotEmpty()) {
            val allReasonable = parsed.items.all {
                it.totalPriceKurus != 0L && abs(it.totalPriceKurus) < MAX_SINGLE_ITEM_COHERENCE_KURUS
            }
            if (allReasonable) {
                score += 20
            }
            score += min(parsed.items.size, 10)
        } else {
            score -= 20
        }

        ocrResult.meanConfidence?.let { meanConf ->
            if (meanConf >= 0.75f) {
                score += 15
            } else if (meanConf < 0.55f) {
                score -= 10
            }
        }

        score -= 25 * parsed.items.count { it.confidenceWarning }
        return score
    }

    fun shouldRunEnhancedPass(ocrResult: OcrResult, parsed: ParsedReceipt): Boolean {
        return ocrResult.lines.isEmpty() ||
            parsed.items.isEmpty() ||
            !parsed.isTotalMatched ||
            parsed.items.any { it.confidenceWarning } ||
            (ocrResult.meanConfidence != null && ocrResult.meanConfidence < MIN_CONFIDENCE_FOR_SINGLE_PASS) ||
            abs(ocrResult.skewAngleDegrees) > MIN_PASS2_SKEW_DEGREES
    }

    fun selectBetterResult(
        pass1Ocr: OcrResult,
        pass1Parsed: ParsedReceipt,
        pass2Ocr: OcrResult,
        pass2Parsed: ParsedReceipt
    ): OcrResult {
        val score1 = computeCoherenceScore(pass1Ocr, pass1Parsed)
        val score2 = computeCoherenceScore(pass2Ocr, pass2Parsed)

        return if (score2 > score1 ||
            (score2 == score1 && abs(pass1Ocr.skewAngleDegrees) > MIN_PASS2_SKEW_DEGREES && pass2Ocr.lines.isNotEmpty())
        ) {
            pass2Ocr
        } else {
            pass1Ocr
        }
    }
}

class ReceiptOcrService : Closeable {

    // Tek bir recognizer nesnesi oluşturulup yeniden kullanılır
    private val recognizer: TextRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /**
     * Verilen [uri] üzerindeki görseli koşullu iki geçişli ML Kit OCR ile analiz eder:
     * Pass 1 doğal RGB görselde çalışır; tutarlı ve eşleşen sonuç üretirse doğrudan döner.
     * Düşük güven, eğiklik (>5°) veya toplam uyumsuzluğunda Pass 2 saf-Kotlin DSP ön işleme çalışır
     * ve iki geçiş arasında tutarlılık puanı yüksek olan sonuç seçilir.
     */
    suspend fun processImage(context: Context, uri: Uri): Result<OcrResult> = withContext(Dispatchers.IO) {
        var naturalBitmap: Bitmap? = null
        var enhancedBitmap: Bitmap? = null
        try {
            naturalBitmap = ImageUtils.prepareNaturalOcrBitmap(context, uri)
            if (naturalBitmap == null) {
                val fallbackInput = ImageUtils.getInputImageFromUri(context, uri)
                val visionText = recognizer.process(fallbackInput).awaitCancellable()
                return@withContext Result.success(
                    mapVisionTextToOcrResult(visionText, fallbackInput.width, fallbackInput.height)
                )
            }

            val pass1Input = InputImage.fromBitmap(naturalBitmap, 0)
            val visionText1 = recognizer.process(pass1Input).awaitCancellable()
            val pass1Ocr = mapVisionTextToOcrResult(visionText1, naturalBitmap.width, naturalBitmap.height)
            val pass1Parsed = withContext(Dispatchers.Default) {
                ReceiptGeometryParser.parse(pass1Ocr)
            }

            if (!ReceiptOcrScorer.shouldRunEnhancedPass(pass1Ocr, pass1Parsed)) {
                return@withContext Result.success(pass1Ocr)
            }

            enhancedBitmap = withContext(Dispatchers.Default) {
                ReceiptBitmapPreprocessor.enhanceBitmapForOcr(
                    source = naturalBitmap,
                    skewAngleDegrees = pass1Ocr.skewAngleDegrees
                )
            }
            if (enhancedBitmap !== naturalBitmap) {
                naturalBitmap.recycle()
                naturalBitmap = null
            }

            return@withContext try {
                val pass2Input = InputImage.fromBitmap(enhancedBitmap, 0)
                val visionText2 = recognizer.process(pass2Input).awaitCancellable()
                val pass2Ocr = mapVisionTextToOcrResult(visionText2, enhancedBitmap.width, enhancedBitmap.height)
                val pass2Parsed = withContext(Dispatchers.Default) {
                    ReceiptGeometryParser.parse(pass2Ocr)
                }
                Result.success(
                    ReceiptOcrScorer.selectBetterResult(
                        pass1Ocr = pass1Ocr,
                        pass1Parsed = pass1Parsed,
                        pass2Ocr = pass2Ocr,
                        pass2Parsed = pass2Parsed
                    )
                )
            } catch (e: Exception) {
                if (e is CancellationException) {
                    throw e
                }
                Result.success(pass1Ocr)
            }
        } catch (e: Exception) {
            if (e is CancellationException) {
                throw e // Coroutine iptal mekanizmasının yutulmaması şarttır
            }
            Result.failure(e)
        } finally {
            naturalBitmap?.let { if (!it.isRecycled) it.recycle() }
            enhancedBitmap?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    private fun mapCornerPoints(points: Array<Point>?): List<OcrPoint> {
        if (points == null || points.isEmpty()) return emptyList()
        return points.map { OcrPoint(x = it.x, y = it.y) }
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
                val lineElements = line.elements.map { element ->
                    val elBox = element.boundingBox?.let {
                        OcrBox(left = it.left, top = it.top, right = it.right, bottom = it.bottom)
                    }
                    OcrElement(
                        text = element.text,
                        box = elBox,
                        angleDegrees = element.angle.takeIf { it.isFinite() },
                        confidence = ReceiptOcrScorer.normalizeMlKitConfidence(element.confidence),
                        cornerPoints = mapCornerPoints(element.cornerPoints)
                    )
                }
                val ocrLine = OcrLine(
                    text = line.text,
                    box = lineBox,
                    angleDegrees = line.angle.takeIf { it.isFinite() },
                    confidence = ReceiptOcrScorer.normalizeMlKitConfidence(line.confidence),
                    cornerPoints = mapCornerPoints(line.cornerPoints),
                    elements = lineElements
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
                    box = blockBox,
                    cornerPoints = mapCornerPoints(block.cornerPoints)
                )
            )
        }

        val confidences = allLines.mapNotNull { it.confidence }
        val meanConfidence = if (confidences.isNotEmpty()) {
            confidences.average().toFloat()
        } else {
            null
        }
        val skewAngleDegrees = ReceiptOcrScorer.estimateSkewAngleDegrees(allLines)

        return OcrResult(
            fullText = visionText.text,
            blocks = blocks,
            lines = allLines,
            imageWidth = postRotationWidth,
            imageHeight = postRotationHeight,
            meanConfidence = meanConfidence,
            skewAngleDegrees = skewAngleDegrees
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

