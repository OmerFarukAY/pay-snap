package com.omerfarukay.paysnap.features.receipts.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import com.omerfarukay.paysnap.features.receipts.util.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * Fiş görselini bulut servisine göndermeden önce optimize eden ve temizleyen yardımcı.
 * Kural: Asla tam çözünürlüklü görsel gönderilmez; uzun kenar ~1600px'e küçültülür,
 * EXIF yönlendirmesi uygulanır ve konum/cihaz üstverileri (metadata) tamamen sıyrılır.
 */
object ReceiptImagePreparer {

    private const val MAX_DIMENSION = 1600
    private const val JPEG_QUALITY = 80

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

            val maxOriginalDim = max(options.outWidth, options.outHeight)
            var sampleSize = 1
            while (maxOriginalDim / (sampleSize * 2) >= MAX_DIMENSION) {
                sampleSize *= 2
            }

            // 3. Bitmap'i decode et
            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            currentBitmap = contentResolver.openInputStream(imageUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return@withContext null

            // 4. Boyutlandırma (Uzun kenar max 1600px)
            val decoded = currentBitmap
            val currentMaxDim = max(decoded.width, decoded.height)
            if (currentMaxDim > MAX_DIMENSION) {
                val scale = MAX_DIMENSION.toFloat() / currentMaxDim.toFloat()
                val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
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

            // 6. JPEG kalitesi 80 olarak sıkıştır (EXIF/GPS üstverileri bu işlemle tamamen sıyrılır)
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

