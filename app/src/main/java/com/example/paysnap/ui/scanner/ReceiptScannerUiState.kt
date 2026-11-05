package com.example.paysnap.ui.scanner

import android.net.Uri
import com.example.paysnap.domain.model.OcrResult

sealed interface ReceiptScannerUiState {
    /** Henüz bir görsel seçilmedi veya sıfırlandı */
    data object Idle : ReceiptScannerUiState

    /** Görsel seçildi/çekildi, OCR başlatılmayı bekliyor */
    data class ImageSelected(val uri: Uri) : ReceiptScannerUiState

    /** ML Kit OCR analizi çalışıyor */
    data class Processing(val uri: Uri) : ReceiptScannerUiState

    /** OCR tamamlandı ve en az 1 satır metin başarıyla tespit edildi */
    data class Success(val uri: Uri, val ocrResult: OcrResult) : ReceiptScannerUiState

    /** Görsel analiz edildi ancak hiçbir metin satırı okunamadı (boş veya çok karanlık/bulanık fiş) */
    data class EmptyResult(val uri: Uri) : ReceiptScannerUiState

    /** Beklenmedik bir hata veya geçersiz görsel durumu */
    data class Error(val message: String, val uri: Uri?) : ReceiptScannerUiState
}

