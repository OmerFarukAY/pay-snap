package com.omerfarukay.paysnap.features.receipts.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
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
        try {
            val contentResolver = context.contentResolver

            // 1. EXIF rotasyonunu oku
            val orientation = contentResolver.openInputStream(imageUri)?.use { stream ->
                val exif = ExifInterface(stream)
                exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL

            val rotationDegrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }

            // 2. Boyutları öğren ve sampleSize belirle
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(imageUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, options)
            }

            val maxOriginalDim = max(options.outWidth, options.outHeight)
            var sampleSize = 1
            while (maxOriginalDim / (sampleSize * 2) >= MAX_DIMENSION) {
                sampleSize *= 2
            }

            // 3. Bitmap'i decode et
            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decodedBitmap = contentResolver.openInputStream(imageUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return@withContext null

            // 4. Boyutlandırma (Uzun kenar max 1600px)
            val currentMaxDim = max(decodedBitmap.width, decodedBitmap.height)
            val scaledBitmap = if (currentMaxDim > MAX_DIMENSION) {
                val scale = MAX_DIMENSION.toFloat() / currentMaxDim.toFloat()
                val targetW = (decodedBitmap.width * scale).toInt().coerceAtLeast(1)
                val targetH = (decodedBitmap.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decodedBitmap, targetW, targetH, true).also {
                    if (it != decodedBitmap) decodedBitmap.recycle()
                }
            } else {
                decodedBitmap
            }

            // 5. EXIF Rotasyonu uygula
            val finalBitmap = if (rotationDegrees != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDegrees) }
                Bitmap.createBitmap(scaledBitmap, 0, 0, scaledBitmap.width, scaledBitmap.height, matrix, true).also {
                    if (it != scaledBitmap) scaledBitmap.recycle()
                }
            } else {
                scaledBitmap
            }

            // 6. JPEG kalitesi 80 olarak sıkıştır (EXIF/GPS üstverileri bu işlemle doğal olarak sıyrılır)
            val outputStream = ByteArrayOutputStream()
            finalBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, outputStream)
            finalBitmap.recycle()

            outputStream.toByteArray()
        } catch (_: Exception) {
            null
        }
    }
}

