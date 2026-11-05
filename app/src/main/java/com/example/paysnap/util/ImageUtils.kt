package com.example.paysnap.util

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import java.io.File
import java.io.IOException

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
}

