package com.example.paysnap.ui.scanner

import android.app.Application
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.example.paysnap.data.ocr.ReceiptOcrService
import com.example.paysnap.domain.model.ParsedReceipt
import com.example.paysnap.domain.parser.ReceiptGeometryParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReceiptScannerViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    private val ocrService = ReceiptOcrService()

    private val _uiState = MutableStateFlow<ReceiptScannerUiState>(ReceiptScannerUiState.Idle)
    val uiState: StateFlow<ReceiptScannerUiState> = _uiState.asStateFlow()

    // Bounding-box çiziminin görünürlüğü ayrı bir akış olarak yönetilir
    private val _showOverlay = MutableStateFlow(true)
    val showOverlay: StateFlow<Boolean> = _showOverlay.asStateFlow()

    // Çözümlenen ParsedReceipt türetilmiş durumdur (IPC boyut sınırını aşmamak için SavedStateHandle'da saklanmaz)
    private val _parsedReceipt = MutableStateFlow<ParsedReceipt?>(null)
    val parsedReceipt: StateFlow<ParsedReceipt?> = _parsedReceipt.asStateFlow()

    // Çözümlenen kalemlerin listelendiği alt sayfanın (BottomSheet) görünürlüğü
    private val _showSummarySheet = MutableStateFlow(false)
    val showSummarySheet: StateFlow<Boolean> = _showSummarySheet.asStateFlow()

    init {
        // Ekran döndürme veya süreç yenilenmesinde kayıtlı Uri'yi geri yükle
        savedStateHandle.get<String>(KEY_SELECTED_URI)?.let { uriString ->
            val uri = uriString.toUri()
            _uiState.value = ReceiptScannerUiState.ImageSelected(uri)
        }
    }

    fun onImageSelected(uri: Uri?) {
        if (uri == null) {
            _uiState.value = ReceiptScannerUiState.Error("Geçersiz veya bozuk görsel seçildi.", null)
            return
        }

        savedStateHandle[KEY_SELECTED_URI] = uri.toString()
        _parsedReceipt.value = null
        _showSummarySheet.value = false
        _uiState.value = ReceiptScannerUiState.ImageSelected(uri)
    }

    fun onProcessReceiptClick() {
        val currentUri = when (val state = _uiState.value) {
            is ReceiptScannerUiState.ImageSelected -> state.uri
            is ReceiptScannerUiState.EmptyResult -> state.uri
            is ReceiptScannerUiState.Error -> state.uri
            is ReceiptScannerUiState.Success -> state.uri
            else -> savedStateHandle.get<String>(KEY_SELECTED_URI)?.toUri()
        }

        if (currentUri == null) {
            _uiState.value = ReceiptScannerUiState.Error("İşlenecek fiş görseli bulunamadı.", null)
            return
        }

        _uiState.value = ReceiptScannerUiState.Processing(currentUri)

        viewModelScope.launch {
            val result = ocrService.processImage(getApplication(), currentUri)
            result.onSuccess { ocrResult ->
                if (ocrResult.lines.isEmpty()) {
                    _parsedReceipt.value = null
                    _uiState.value = ReceiptScannerUiState.EmptyResult(currentUri)
                } else {
                    // Geometrik kümeleme ve regex ayrıştırma Dispatchers.Default üzerinde çalıştırılır
                    val parsed = withContext(Dispatchers.Default) {
                        ReceiptGeometryParser.parse(ocrResult)
                    }
                    _parsedReceipt.value = parsed
                    _uiState.value = ReceiptScannerUiState.Success(currentUri, ocrResult)
                }
            }.onFailure { error ->
                _parsedReceipt.value = null
                _uiState.value = ReceiptScannerUiState.Error(
                    message = error.localizedMessage ?: "Fiş okunurken bir hata oluştu.",
                    uri = currentUri
                )
            }
        }
    }

    fun onToggleOverlay(visible: Boolean) {
        _showOverlay.value = visible
    }

    fun onShowSummarySheet(visible: Boolean) {
        _showSummarySheet.value = visible
    }

    fun onReset() {
        savedStateHandle.remove<String>(KEY_SELECTED_URI)
        _parsedReceipt.value = null
        _showSummarySheet.value = false
        _uiState.value = ReceiptScannerUiState.Idle
    }

    override fun onCleared() {
        super.onCleared()
        ocrService.close()
    }

    companion object {
        private const val KEY_SELECTED_URI = "key_selected_receipt_uri"
    }
}
