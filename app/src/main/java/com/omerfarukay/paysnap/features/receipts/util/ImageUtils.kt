package com.omerfarukay.paysnap.features.receipts.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import kotlin.math.ceil
import kotlin.math.floor
import com.google.mlkit.vision.common.InputImage
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal const val RECEIPT_MIN_SHORT_EDGE = 1280
internal const val RECEIPT_MAX_SHORT_EDGE = 1600
internal const val RECEIPT_MAX_LONG_EDGE = 3600
internal const val RECEIPT_MAX_TOTAL_PIXELS = 6_000_000L
internal const val RECEIPT_MAX_UPSCALE_FACTOR = 2.0f

data class TargetDimensions(val width: Int, val height: Int)

data class ExifTransform(
    val rotationDegrees: Float,
    val flipHorizontal: Boolean = false
)

object ImageUtils {

    /**
     * Uzun ve dar termal fişlerde harf yüksekliğini (>=16-24px) korumak için
     * kısa kenarı [1280..1600] px bandında hedefleyen, uzun kenarı <= 3600px ve
     * toplam piksel sayısını <= 6 MP ile sınırlayan saf Kotlin hedef boyut hesabı.
     */
    fun computeReceiptTargetDimensions(origWidth: Int, origHeight: Int): TargetDimensions {
        if (origWidth <= 0 || origHeight <= 0) return TargetDimensions(0, 0)

        val shortEdge = min(origWidth, origHeight)
        val longEdge = max(origWidth, origHeight)

        var scale = when {
            shortEdge > RECEIPT_MAX_SHORT_EDGE -> RECEIPT_MAX_SHORT_EDGE.toFloat() / shortEdge.toFloat()
            shortEdge < RECEIPT_MIN_SHORT_EDGE -> min(
                RECEIPT_MIN_SHORT_EDGE.toFloat() / shortEdge.toFloat(),
                RECEIPT_MAX_UPSCALE_FACTOR
            )
            else -> 1.0f
        }

        if (longEdge * scale > RECEIPT_MAX_LONG_EDGE) {
            scale = RECEIPT_MAX_LONG_EDGE.toFloat() / longEdge.toFloat()
        }

        val scaledPixels = (origWidth.toDouble() * scale) * (origHeight.toDouble() * scale)
        if (scaledPixels > RECEIPT_MAX_TOTAL_PIXELS) {
            scale *= sqrt(RECEIPT_MAX_TOTAL_PIXELS.toDouble() / scaledPixels).toFloat()
        }

        return TargetDimensions(
            width = max(1, (origWidth * scale).roundToInt()),
            height = max(1, (origHeight * scale).roundToInt())
        )
    }

    /**
     * Hedef boyutların altına düşmeyecek en büyük 2'nin kuvveti inSampleSize değerini hesaplar.
     */
    fun computeInSampleSize(
        origWidth: Int,
        origHeight: Int,
        targetWidth: Int,
        targetHeight: Int
    ): Int {
        if (origWidth <= 0 || origHeight <= 0 || targetWidth <= 0 || targetHeight <= 0) {
            return 1
        }
        var sample = 1
        while ((origWidth / (sample * 2)) >= targetWidth &&
            (origHeight / (sample * 2)) >= targetHeight
        ) {
            sample *= 2
        }
        return sample
    }

    /**
     * 8 standart EXIF yönelim değerini döndürme ve yatay çevirme dönüşümüne eşler.
     */
    fun exifOrientationToTransform(orientation: Int): ExifTransform {
        return when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> ExifTransform(90f, false)
            ExifInterface.ORIENTATION_ROTATE_180 -> ExifTransform(180f, false)
            ExifInterface.ORIENTATION_ROTATE_270 -> ExifTransform(270f, false)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> ExifTransform(0f, true)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> ExifTransform(180f, true)
            ExifInterface.ORIENTATION_TRANSPOSE -> ExifTransform(90f, true)
            ExifInterface.ORIENTATION_TRANSVERSE -> ExifTransform(270f, true)
            else -> ExifTransform(0f, false)
        }
    }

    /**
     * Kamera çekiminde full-res fotoğrafı kaydetmek için cache dizininde geçici bir dosya ve
     * buna karşılık gelen FileProvider Uri'sini üretir.
     */
    fun createTempReceiptImageUri(context: Context): Uri {
        val receiptsDir = File(context.cacheDir, "receipts").apply {
            if (!exists()) {
                mkdirs()
            }
        }
        val tempFile = File.createTempFile("receipt_${System.currentTimeMillis()}", ".jpg", receiptsDir)
        val authority = "${context.packageName}.fileprovider"
        return FileProvider.getUriForFile(context, authority, tempFile)
    }

    /**
     * Verilen Uri'den EXIF yönelimini (orientation) otomatik olarak okuyup
     * ML Kit için hazır InputImage nesnesi üretir.
     */
    @Throws(IOException::class)
    fun getInputImageFromUri(context: Context, uri: Uri): InputImage {
        return InputImage.fromFilePath(context, uri)
    }

    /**
     * Fiş OCR doğruluğunu artırmak için görseli EXIF yönelimine göre döndürür ve
     * kısa kenarı fiş-güvenli hedef çözünürlüğe ([1280..1600] px, maks uzun kenar 3600px)
     * doğal RGB renk uzayında ölçekler.
     * Ön işleme başarısız olursa güvenli biçimde ham [getInputImageFromUri] sonucuna düşer.
     */
    @Throws(IOException::class)
    fun getPreprocessedInputImageFromUri(context: Context, uri: Uri): InputImage {
        val preparedBitmap = prepareNaturalOcrBitmap(context, uri) ?: return getInputImageFromUri(context, uri)
        return InputImage.fromBitmap(preparedBitmap, 0)
    }

    /**
     * Pass-1 doğal RGB OCR bitmap'i üretir. Gri tonlama veya agresif kontrast kaybı uygulamaz;
     * böylece ML Kit'in kendi nöral metin algılayıcısı anti-aliased kenar gradyanlarını korur.
     */
    fun prepareNaturalOcrBitmap(context: Context, uri: Uri): Bitmap? {
        return try {
            val resolver = context.contentResolver

            val orientation = resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL

            val exifTransform = exifOrientationToTransform(orientation)

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val target = computeReceiptTargetDimensions(bounds.outWidth, bounds.outHeight)
            if (target.width <= 0 || target.height <= 0) return null

            var sampleSize = computeInSampleSize(
                origWidth = bounds.outWidth,
                origHeight = bounds.outHeight,
                targetWidth = target.width,
                targetHeight = target.height
            )

            while ((bounds.outWidth / sampleSize).toLong() * (bounds.outHeight / sampleSize) > 8_000_000L) {
                sampleSize *= 2
            }
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return null

            var current: Bitmap = decoded
            try {
                if (current.width != target.width || current.height != target.height) {
                    val resized = Bitmap.createScaledBitmap(current, target.width, target.height, true)
                    if (resized !== current) current.recycle()
                    current = resized
                }

                if (exifTransform.flipHorizontal || exifTransform.rotationDegrees != 0f) {
                    val matrix = Matrix().apply {
                        // EXIF standard: rotate first, then apply horizontal flip (fixes TRANSPOSE / TRANSVERSE)
                        if (exifTransform.rotationDegrees != 0f) {
                            postRotate(exifTransform.rotationDegrees)
                        }
                        if (exifTransform.flipHorizontal) {
                            postScale(-1f, 1f)
                        }
                    }
                    val rotated = Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
                    if (rotated !== current) current.recycle()
                    current = rotated
                }
                current
            } catch (e: Exception) {
                if (!current.isRecycled) current.recycle()
                throw e
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Re-decodes only the region when the source was meaningfully downsampled. The requested
     * bounds are in upright OCR coordinates. Unsupported formats fall back to the working image.
     */
    internal fun readOriginalOcrRegion(
        context: Context,
        uri: Uri,
        ocrWidth: Int,
        ocrHeight: Int,
        region: OcrBox,
        requireDetailGain: Boolean = true,
    ): Bitmap? {
        if (ocrWidth <= 0 || ocrHeight <= 0 || region.width <= 0 || region.height <= 0) return null
        val resolver = context.contentResolver
        return try {
            val orientation = resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: return null
            val transform = exifOrientationToTransform(orientation)
            resolver.openInputStream(uri)?.use { stream ->
                @Suppress("DEPRECATION")
                val decoder = BitmapRegionDecoder.newInstance(stream, false) ?: return null
                try {
                    val orientationMatrix = Matrix().apply {
                        postRotate(transform.rotationDegrees)
                        if (transform.flipHorizontal) postScale(-1f, 1f)
                    }
                    val upright = RectF(0f, 0f, decoder.width.toFloat(), decoder.height.toFloat())
                    orientationMatrix.mapRect(upright)
                    if (requireDetailGain && (upright.width() < ocrWidth * 1.2f || upright.height() < ocrHeight * 1.2f)) {
                        return null
                    }
                    val xs = upright.width() / ocrWidth
                    val ys = upright.height() / ocrHeight
                    val requested = RectF(
                        upright.left + region.left * xs, upright.top + region.top * ys,
                        upright.left + region.right * xs, upright.top + region.bottom * ys,
                    )
                    val inverse = Matrix()
                    if (!orientationMatrix.invert(inverse)) return null
                    inverse.mapRect(requested)
                    val rawBounds = Rect(
                        floor(requested.left).toInt().coerceIn(0, decoder.width),
                        floor(requested.top).toInt().coerceIn(0, decoder.height),
                        ceil(requested.right).toInt().coerceIn(0, decoder.width),
                        ceil(requested.bottom).toInt().coerceIn(0, decoder.height),
                    )
                    if (rawBounds.isEmpty) return null
                    var sample = 1
                    while ((rawBounds.width() / sample).toLong() * (rawBounds.height() / sample) > 2_000_000L ||
                        max(rawBounds.width(), rawBounds.height()) / sample > 2048
                    ) sample *= 2
                    val bitmap = decoder.decodeRegion(rawBounds, BitmapFactory.Options().apply {
                        inSampleSize = sample
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }) ?: return null
                    try {
                        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height,
                            orientationMatrix, true)
                        if (rotated !== bitmap) bitmap.recycle()
                        rotated
                    } catch (failure: Throwable) {
                        bitmap.recycle()
                        throw failure
                    }
                } finally {
                    decoder.recycle()
                }
            }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * Bitmap'i verilen açı kadar döndürür. Açı ihmal edilebilir düzeydeyse orijinal referansı döndürür;
     * çağıran taraf yalnızca `result !== source` durumunda [source]'u recycle etmelidir.
     */
    fun rotateBitmap(source: Bitmap, degrees: Float): Bitmap {
        if (!degrees.isFinite() || abs(degrees) < 0.01f) {
            return source
        }
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    /**
     * Örnek fiş görselini cache'e kopyalayıp FileProvider Uri'si üretir.
     * Kullanıcı veya jüri/hoca doğrudan denemek istediğinde anında test imkanı sunar.
     * Eğer asset yoksa, standart bir Türk restoran adisyonu bitmap'i oluşturup kaydeder.
     */
    fun loadSampleReceiptUri(context: Context): Uri? {
        return try {
            val receiptsDir = File(context.cacheDir, "receipts").apply {
                if (!exists()) mkdirs()
            }
            val sampleFile = File(receiptsDir, "sample_receipt.jpg")

            var loadedFromAssets = false
            try {
                context.assets.open("sample_receipt.jpg").use { input ->
                    sampleFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                    loadedFromAssets = true
                }
            } catch (_: Exception) { }

            if (!loadedFromAssets || !sampleFile.exists() || sampleFile.length() == 0L) {
                generateSampleReceiptBitmap(sampleFile)
            }

            val authority = "${context.packageName}.fileprovider"
            FileProvider.getUriForFile(context, authority, sampleFile)
        } catch (_: Exception) {
            null
        }
    }

    private fun generateSampleReceiptBitmap(outputFile: File) {
        val width = 800
        val height = 1200
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)

        // Arka plan: Temiz beyaz kağıt
        val bgPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.rgb(252, 252, 250)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Çerçeve
        val borderPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.rgb(210, 215, 225)
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRect(24f, 24f, (width - 24).toFloat(), (height - 24).toFloat(), borderPaint)

        val textPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.rgb(20, 25, 35)
            textSize = 34f
            isAntiAlias = true
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
        }

        val centerPaint = android.graphics.Paint(textPaint).apply {
            textAlign = android.graphics.Paint.Align.CENTER
        }

        val rightPaint = android.graphics.Paint(textPaint).apply {
            textAlign = android.graphics.Paint.Align.RIGHT
        }

        val dividerPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.rgb(180, 185, 195)
            strokeWidth = 2f
        }

        var y = 110f
        canvas.drawText("KÖŞEBAŞI RESTORAN", (width / 2).toFloat(), y, centerPaint)
        y += 45f
        centerPaint.textSize = 24f
        canvas.drawText("BEŞİKTAŞ / İSTANBUL", (width / 2).toFloat(), y, centerPaint)
        y += 40f
        canvas.drawText("TARİH: 05.11.2026  SAAT: 19:42", (width / 2).toFloat(), y, centerPaint)
        y += 35f
        canvas.drawLine(60f, y, (width - 60).toFloat(), y, dividerPaint)
        y += 55f

        textPaint.textSize = 30f
        rightPaint.textSize = 30f

        val items = listOf(
            Triple("2 AD", "LAHMACUN", "160,00"),
            Triple("1 AD", "ADANA KEBAP", "340,00"),
            Triple("2 AD", "AYRAN", "60,00"),
            Triple("1 AD", "KÜNEFE", "150,00"),
            Triple("3 AD", "ÇAY", "75,00")
        )

        for ((qty, name, price) in items) {
            canvas.drawText("$qty $name", 60f, y, textPaint)
            canvas.drawText(price, (width - 60).toFloat(), y, rightPaint)
            y += 60f
        }

        y += 20f
        canvas.drawLine(60f, y, (width - 60).toFloat(), y, dividerPaint)
        y += 65f

        val totalPaint = android.graphics.Paint(textPaint).apply {
            textSize = 40f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
        }
        val totalRightPaint = android.graphics.Paint(rightPaint).apply {
            textSize = 40f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
        }

        canvas.drawText("TOPLAM", 60f, y, totalPaint)
        canvas.drawText("785,00", (width - 60).toFloat(), y, totalRightPaint)

        y += 60f
        canvas.drawLine(60f, y, (width - 60).toFloat(), y, dividerPaint)
        y += 55f

        centerPaint.textSize = 22f
        canvas.drawText("KDV DAHİLDİR - AFİYET OLSUN", (width / 2).toFloat(), y, centerPaint)

        try {
            outputFile.outputStream().use { out ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, out)
            }
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    /**
     * Reads the upright (EXIF-normalized) dimensions of [uri] without allocating pixel memory.
     */
    fun readUprightImageDimensions(context: Context, uri: Uri): TargetDimensions? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val exif = readExifTransform(context, uri)
            val isRotated90or270 = exif.rotationDegrees == 90f || exif.rotationDegrees == 270f
            if (isRotated90or270) {
                TargetDimensions(width = bounds.outHeight, height = bounds.outWidth)
            } else {
                TargetDimensions(width = bounds.outWidth, height = bounds.outHeight)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Crops [sourceUri] using [cropRect] in upright image coordinates and writes a fresh JPEG
     * to cache so Coil and OCR see a brand-new URI without stale cache entries.
     */
    fun cropAndSaveReceiptImage(
        context: Context,
        sourceUri: Uri,
        cropRect: NormalizedCropRect,
    ): Uri? {
        if (cropRect.isFullFrame) return sourceUri
        val upright = decodeUprightBitmap(context, sourceUri) ?: return null
        var cropped: Bitmap? = null
        return try {
            val bounds = cropRect.toPixelBounds(upright.width, upright.height)
            cropped = Bitmap.createBitmap(
                upright,
                bounds.left,
                bounds.top,
                bounds.width,
                bounds.height,
            )
            saveBitmapToTempReceiptUri(context, cropped)
        } catch (_: Exception) {
            null
        } finally {
            if (cropped != null && cropped !== upright && !cropped.isRecycled) {
                cropped.recycle()
            }
            if (!upright.isRecycled) {
                upright.recycle()
            }
        }
    }

    /**
     * Rotates [sourceUri] by [degrees] clockwise in upright coordinates and writes a fresh JPEG.
     */
    fun rotateAndSaveReceiptImage(
        context: Context,
        sourceUri: Uri,
        degrees: Float = 90f,
    ): Uri? {
        val upright = decodeUprightBitmap(context, sourceUri) ?: return null
        var rotated: Bitmap? = null
        return try {
            rotated = rotateBitmap(upright, degrees)
            saveBitmapToTempReceiptUri(context, rotated)
        } catch (_: Exception) {
            null
        } finally {
            if (rotated != null && rotated !== upright && !rotated.isRecycled) {
                rotated.recycle()
            }
            if (!upright.isRecycled) {
                upright.recycle()
            }
        }
    }

    private fun readExifTransform(context: Context, uri: Uri): ExifTransform {
        val orientation = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        return exifOrientationToTransform(orientation)
    }

    private fun decodeUprightBitmap(context: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val maxDim = max(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (maxDim / sampleSize > 4096) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(input, null, decodeOpts)
        } ?: return null

        val exif = readExifTransform(context, uri)
        if (exif.rotationDegrees == 0f && !exif.flipHorizontal) {
            return raw
        }
        val matrix = Matrix().apply {
            if (exif.flipHorizontal) postScale(-1f, 1f)
            if (exif.rotationDegrees != 0f) postRotate(exif.rotationDegrees)
        }
        return try {
            val transformed = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
            if (transformed !== raw && !raw.isRecycled) raw.recycle()
            transformed
        } catch (t: Throwable) {
            if (!raw.isRecycled) raw.recycle()
            throw t
        }
    }

    /**
     * Stitches multi-page document scanner captures vertically into a single upright receipt JPEG
     * normalized to a common width and capped at 7200px total height.
     */
    fun stitchReceiptPagesVertically(context: Context, pageUris: List<Uri>): Uri? {
        if (pageUris.isEmpty()) return null
        if (pageUris.size == 1) return pageUris.first()

        val decodedPages = mutableListOf<Bitmap>()
        var stitched: Bitmap? = null
        return try {
            for (uri in pageUris) {
                val page = decodeUprightBitmap(context, uri)
                if (page != null) decodedPages.add(page)
            }
            if (decodedPages.isEmpty()) return null
            if (decodedPages.size == 1) return pageUris.first()

            var targetWidth = decodedPages.minOf { it.width }.coerceIn(900, 1440)
            val rawHeights = decodedPages.map {
                max(1, (it.height.toLong() * targetWidth / max(1, it.width)).toInt())
            }
            var totalHeight = rawHeights.sum()
            if (totalHeight > 7200) {
                val downScale = 7200.0 / totalHeight.toDouble()
                targetWidth = max(480, (targetWidth * downScale).roundToInt())
            }
            val scaledHeights = decodedPages.map {
                max(1, (it.height.toLong() * targetWidth / max(1, it.width)).toInt())
            }
            totalHeight = scaledHeights.sum().coerceAtLeast(1)

            val output = Bitmap.createBitmap(targetWidth, totalHeight, Bitmap.Config.ARGB_8888)
            stitched = output
            val canvas = android.graphics.Canvas(output)
            canvas.drawColor(android.graphics.Color.WHITE)

            var yOffset = 0f
            for (i in decodedPages.indices) {
                val page = decodedPages[i]
                val h = scaledHeights[i]
                val destRect = RectF(0f, yOffset, targetWidth.toFloat(), yOffset + h.toFloat())
                canvas.drawBitmap(page, null, destRect, null)
                yOffset += h.toFloat()
            }

            saveBitmapToTempReceiptUri(context, output)
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        } finally {
            if (stitched != null && !stitched.isRecycled) {
                stitched.recycle()
            }
            for (page in decodedPages) {
                if (!page.isRecycled) page.recycle()
            }
        }
    }

    private fun saveBitmapToTempReceiptUri(context: Context, bitmap: Bitmap): Uri {
        val receiptsDir = File(context.cacheDir, "receipts").apply {
            if (!exists()) mkdirs()
        }
        val file = File(receiptsDir, "receipt_edit_${System.currentTimeMillis()}.jpg")
        file.outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
        }
        val authority = "${context.packageName}.fileprovider"
        return FileProvider.getUriForFile(context, authority, file)
    }
}

