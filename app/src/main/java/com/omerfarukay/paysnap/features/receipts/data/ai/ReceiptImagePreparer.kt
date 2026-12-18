package com.omerfarukay.paysnap.features.receipts.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.omerfarukay.paysnap.features.receipts.util.ImageUtils
import com.omerfarukay.paysnap.features.receipts.util.TargetDimensions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Fiş görselini bulut servisine göndermeden önce optimize eden ve temizleyen yardımcı.
 * Kural: Asla tam çözünürlüklü görsel gönderilmez; kısa kenar max 1280px, uzun kenar max 3600px ve
 * toplam piksel bütçesi 3.6 MP içinde tutularak uzun dikey fişlerde yazı netliği korunur,
 * EXIF yönlendirmesi uygulanır ve konum/cihaz üstverileri (metadata) tamamen sıyrılır.
 */
object ReceiptImagePreparer {

    private const val MAX_SHORT_EDGE = 1280
    private const val MAX_LONG_EDGE = 3600
    private const val MAX_TOTAL_PIXELS = 3_600_000L
    private const val JPEG_QUALITY = 82

    internal fun computeTargetDimensions(origWidth: Int, origHeight: Int): TargetDimensions {
        if (origWidth <= 0 || origHeight <= 0) return TargetDimensions(0, 0)

        val shortEdge = min(origWidth, origHeight)
        val longEdge = max(origWidth, origHeight)

        var scale = 1.0f
        if (shortEdge > MAX_SHORT_EDGE) {
            scale = min(scale, MAX_SHORT_EDGE.toFloat() / shortEdge.toFloat())
        }
        if (longEdge * scale > MAX_LONG_EDGE) {
            scale = min(scale, MAX_LONG_EDGE.toFloat() / longEdge.toFloat())
        }

        val scaledPixels = (origWidth.toDouble() * scale) * (origHeight.toDouble() * scale)
        if (scaledPixels > MAX_TOTAL_PIXELS) {
            scale *= sqrt(MAX_TOTAL_PIXELS.toDouble() / scaledPixels).toFloat()
        }

        return TargetDimensions(
            width = max(1, (origWidth * scale).roundToInt()),
            height = max(1, (origHeight * scale).roundToInt()),
        )
    }

    suspend fun prepareImageBytes(context: Context, imageUri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        var currentBitmap: Bitmap? = null
        try {
            val contentResolver = context.contentResolver

            // 1. EXIF rotasyon ve çevirme (flip) dönüşümünü oku (tüm 8 EXIF yönelimi desteklenir)
            val orientation = contentResolver.openInputStream(imageUri)?.use { stream ->
                val exif = ExifInterface(stream)
                exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
            val exifTransform = ImageUtils.exifOrientationToTransform(orientation)

            // 2. Boyutları öğren ve sampleSize belirle
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(imageUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, options)
            }
            if (options.outWidth <= 0 || options.outHeight <= 0) return@withContext null

            val target = computeTargetDimensions(options.outWidth, options.outHeight)
            if (target.width <= 0 || target.height <= 0) return@withContext null

            var sampleSize = ImageUtils.computeInSampleSize(
                origWidth = options.outWidth,
                origHeight = options.outHeight,
                targetWidth = target.width,
                targetHeight = target.height,
            )
            while ((options.outWidth / sampleSize).toLong() * (options.outHeight / sampleSize) > 8_000_000L) {
                sampleSize *= 2
            }

            // 3. Bitmap'i decode et
            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            currentBitmap = contentResolver.openInputStream(imageUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return@withContext null

            // 4. Hedef boyutlara küçült (yalnızca downscale; upscale yapılmaz)
            val decoded = currentBitmap
            if (decoded.width > target.width || decoded.height > target.height) {
                val scaled = Bitmap.createScaledBitmap(decoded, target.width, target.height, true)
                if (scaled !== decoded && !decoded.isRecycled) decoded.recycle()
                currentBitmap = scaled
            }

            // 5. EXIF Rotasyon ve Flip uygula (önce rotate, sonra horizontal flip)
            if (exifTransform.rotationDegrees != 0f || exifTransform.flipHorizontal) {
                val src = currentBitmap
                val matrix = Matrix().apply {
                    if (exifTransform.rotationDegrees != 0f) {
                        postRotate(exifTransform.rotationDegrees)
                    }
                    if (exifTransform.flipHorizontal) {
                        postScale(-1f, 1f)
                    }
                }
                val transformed = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
                if (transformed !== src && !src.isRecycled) src.recycle()
                currentBitmap = transformed
            }

            // 6. JPEG kalitesi 82 olarak sıkıştır (EXIF/GPS üstverileri bu işlemle tamamen sıyrılır)
            val outputStream = ByteArrayOutputStream()
            currentBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, outputStream)
            outputStream.toByteArray()
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        } finally {
            if (currentBitmap != null && !currentBitmap.isRecycled) {
                currentBitmap.recycle()
            }
        }
    }
}
