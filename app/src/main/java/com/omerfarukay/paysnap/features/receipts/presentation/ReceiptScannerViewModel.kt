package com.omerfarukay.paysnap.features.receipts.presentation

import android.app.Application
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.omerfarukay.paysnap.features.receipts.data.ocr.ReceiptOcrService
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.parser.ReceiptGeometryParser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface ReceiptScannerUiState {
    data object Idle : ReceiptScannerUiState
    data class ImageSelected(val uri: Uri) : ReceiptScannerUiState
    data class Processing(val uri: Uri) : ReceiptScannerUiState
    data class Success(val uri: Uri, val ocrResult: OcrResult) : ReceiptScannerUiState
    data class EmptyResult(val uri: Uri) : ReceiptScannerUiState
    data class Error(val message: String, val uri: Uri?) : ReceiptScannerUiState
}

@HiltViewModel
class ReceiptScannerViewModel @Inject constructor(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
    private val ocrService: ReceiptOcrService,
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow<ReceiptScannerUiState>(ReceiptScannerUiState.Idle)
    val uiState: StateFlow<ReceiptScannerUiState> = _uiState.asStateFlow()

    private val _showOverlay = MutableStateFlow(true)
    val showOverlay: StateFlow<Boolean> = _showOverlay.asStateFlow()

    private val _parsedReceipt = MutableStateFlow<ParsedReceipt?>(null)
    val parsedReceipt: StateFlow<ParsedReceipt?> = _parsedReceipt.asStateFlow()

    private val _showSummarySheet = MutableStateFlow(false)
    val showSummarySheet: StateFlow<Boolean> = _showSummarySheet.asStateFlow()

    private var ocrJob: Job? = null

    init {
        savedStateHandle.get<String>(KEY_SELECTED_URI)?.let { uriString ->
            _uiState.value = ReceiptScannerUiState.ImageSelected(uriString.toUri())
        }
    }

    fun onImageSelected(uri: Uri?) {
        ocrJob?.cancel()
        ocrJob = null
        if (uri == null) {
            _uiState.value = ReceiptScannerUiState.Error("Invalid image selected.", null)
            return
        }
        savedStateHandle[KEY_SELECTED_URI] = uri.toString()
        _parsedReceipt.value = null
        _showSummarySheet.value = false
        _uiState.value = ReceiptScannerUiState.ImageSelected(uri)
    }

    fun onProcessReceiptClick() {
        if (ocrJob?.isActive == true) return
        val currentUri = when (val state = _uiState.value) {
            is ReceiptScannerUiState.ImageSelected -> state.uri
            is ReceiptScannerUiState.EmptyResult -> state.uri
            is ReceiptScannerUiState.Error -> state.uri
            is ReceiptScannerUiState.Success -> state.uri
            else -> savedStateHandle.get<String>(KEY_SELECTED_URI)?.toUri()
        }
        if (currentUri == null) {
            _uiState.value = ReceiptScannerUiState.Error("No receipt image selected.", null)
            return
        }

        _uiState.value = ReceiptScannerUiState.Processing(currentUri)

        ocrJob = viewModelScope.launch {
            try {
                val result = ocrService.processImage(getApplication(), currentUri)
                result.onSuccess { ocrResult ->
                    if (ocrResult.lines.isEmpty()) {
                        _parsedReceipt.value = null
                        _uiState.value = ReceiptScannerUiState.EmptyResult(currentUri)
                    } else {
                        val parsed = withContext(Dispatchers.Default) {
                            ReceiptGeometryParser.parse(ocrResult)
                        }
                        _parsedReceipt.value = parsed
                        _uiState.value = ReceiptScannerUiState.Success(currentUri, ocrResult)
                        _showSummarySheet.value = true
                    }
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    _parsedReceipt.value = null
                    _uiState.value = ReceiptScannerUiState.Error(
                        message = error.localizedMessage ?: "Failed to analyze receipt.",
                        uri = currentUri,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (ocrJob == coroutineContext[Job]) {
                    ocrJob = null
                }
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
        ocrJob?.cancel()
        ocrJob = null
        savedStateHandle.remove<String>(KEY_SELECTED_URI)
        _parsedReceipt.value = null
        _showSummarySheet.value = false
        _uiState.value = ReceiptScannerUiState.Idle
    }

    companion object {
        private const val KEY_SELECTED_URI = "key_selected_receipt_uri"
    }
}
