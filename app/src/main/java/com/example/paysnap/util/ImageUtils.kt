package com.example.paysnap.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import java.io.File
import java.io.IOException
import kotlin.math.max

object ImageUtils {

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
     * Fiş OCR doğruluğunu artırmak için görseli EXIF yönelimine göre döndürür,
     * en fazla 2048px'e ölçekler, gri tonlama + kontrast artırımı uygular.
     * Ön işleme başarısız olursa güvenli biçimde ham [getInputImageFromUri] sonucuna düşer.
     */
    @Throws(IOException::class)
    fun getPreprocessedInputImageFromUri(context: Context, uri: Uri): InputImage {
        val preparedBitmap = prepareOcrBitmap(context, uri) ?: return getInputImageFromUri(context, uri)
        return InputImage.fromBitmap(preparedBitmap, 0)
    }

    private fun prepareOcrBitmap(context: Context, uri: Uri): Bitmap? {
        return try {
            val resolver = context.contentResolver
            val maxDimension = 2048

            val orientation = resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL

            val rotationDegrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            val maxOriginalDim = max(bounds.outWidth, bounds.outHeight)
            if (maxOriginalDim <= 0) return null

            var sampleSize = 1
            while (maxOriginalDim / (sampleSize * 2) >= maxDimension) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return null

            val currentMax = max(decoded.width, decoded.height)
            val scaled = if (currentMax > maxDimension) {
                val scale = maxDimension.toFloat() / currentMax.toFloat()
                val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it != decoded) decoded.recycle()
                }
            } else {
                decoded
            }

            val oriented = if (rotationDegrees != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDegrees) }
                Bitmap.createBitmap(scaled, 0, 0, scaled.width, scaled.height, matrix, true).also {
                    if (it != scaled) scaled.recycle()
                }
            } else {
                scaled
            }

            // Silik termal fiş yazıları için gri tonlama + hafif kontrast artırımı
            val enhanced = Bitmap.createBitmap(oriented.width, oriented.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(enhanced)
            val contrast = 1.35f
            val translate = (-0.5f * contrast + 0.5f) * 255f
            val grayMatrix = ColorMatrix().apply { setSaturation(0f) }
            val contrastMatrix = ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, translate,
                    0f, contrast, 0f, 0f, translate,
                    0f, 0f, contrast, 0f, translate,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            grayMatrix.postConcat(contrastMatrix)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(grayMatrix)
            }
            canvas.drawBitmap(oriented, 0f, 0f, paint)
            oriented.recycle()
            enhanced
        } catch (_: Exception) {
            null
        }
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

        outputFile.outputStream().use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, out)
        }
    }
}

