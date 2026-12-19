package com.omerfarukay.paysnap.features.receipts.presentation

import android.app.Application
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.omerfarukay.paysnap.features.receipts.data.local.ReceiptArchiveRepository
import com.omerfarukay.paysnap.features.receipts.data.ocr.ReceiptOcrService
import com.omerfarukay.paysnap.features.receipts.data.ocr.createReceiptPreviewEngine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.parser.ReceiptGeometryParser
import com.omerfarukay.paysnap.features.receipts.domain.parser.PaddlePreviewPolicy
import com.omerfarukay.paysnap.features.receipts.domain.parser.ReceiptHybridLab
import com.omerfarukay.paysnap.features.receipts.util.ImageUtils
import com.omerfarukay.paysnap.features.receipts.util.NormalizedCropRect
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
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
    data class Success(
        val uri: Uri,
        val ocrResult: OcrResult,
        val paddleFallback: Boolean = false,
        val advancedRequested: Boolean = false,
        val advancedApplied: Boolean = false,
    ) : ReceiptScannerUiState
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

    private val _isEditingImage = MutableStateFlow(false)
    val isEditingImage: StateFlow<Boolean> = _isEditingImage.asStateFlow()

    private val previewEngine = createReceiptPreviewEngine(application, ocrService)
    internal val hasOcrPreview = previewEngine != null
    private var ocrJob: Job? = null

    override fun onCleared() {
        ocrJob?.cancel()
        ocrJob = null
        previewEngine?.close()
        ReceiptArchiveRepository.cleanupTransientTempCameraFiles(getApplication())
        ReceiptArchiveRepository.cleanupStaleTempCameraFiles(getApplication())
        super.onCleared()
    }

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

    fun onProcessReceiptClick(usePaddlePreview: Boolean = false, useAdvanced: Boolean = false) {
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

        _parsedReceipt.value = null
        _showSummarySheet.value = false
        _uiState.value = ReceiptScannerUiState.Processing(currentUri)

        ocrJob = viewModelScope.launch {
            try {
                val offlineRequested = usePaddlePreview || useAdvanced
                val preview = when {
                    useAdvanced -> previewEngine?.readAdvanced(currentUri)
                    usePaddlePreview -> previewEngine?.read(currentUri)
                    else -> null
                }
                coroutineContext.ensureActive()
                if (preview != null) {
                    _parsedReceipt.value = preview.parsed
                    _uiState.value = ReceiptScannerUiState.Success(
                        currentUri,
                        preview.ocr,
                        advancedRequested = useAdvanced,
                        advancedApplied = preview.advancedApplied,
                    )
                    _showSummarySheet.value = true
                    return@launch
                }
                val result = ocrService.processImage(getApplication(), currentUri)
                coroutineContext.ensureActive()
                result.onSuccess { ocrResult ->
                    if (ocrResult.lines.isEmpty()) {
                        _parsedReceipt.value = null
                        _uiState.value = ReceiptScannerUiState.EmptyResult(currentUri)
                    } else {
                        val parsed = withContext(Dispatchers.Default) {
                            if (offlineRequested && hasOcrPreview) {
                                val fallback = ReceiptHybridLab.inspect(ocrResult)
                                PaddlePreviewPolicy.annotate(fallback, fallback.receipt)
                            } else {
                                ReceiptGeometryParser.parse(ocrResult)
                            }
                        }
                        _parsedReceipt.value = parsed
                        coroutineContext.ensureActive()
                        _uiState.value = ReceiptScannerUiState.Success(
                            currentUri, ocrResult, paddleFallback = offlineRequested, advancedRequested = useAdvanced,
                        )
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

    fun onCancelScan() {
        val processing = _uiState.value as? ReceiptScannerUiState.Processing ?: return
        ocrJob?.cancel()
        ocrJob = null
        ReceiptArchiveRepository.cleanupTransientTempCameraFiles(
            getApplication(),
            keepFileName = processing.uri.lastPathSegment,
        )
        ReceiptArchiveRepository.cleanupStaleTempCameraFiles(getApplication())
        _uiState.value = ReceiptScannerUiState.ImageSelected(processing.uri)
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
        ReceiptArchiveRepository.cleanupTransientTempCameraFiles(getApplication())
        ReceiptArchiveRepository.cleanupStaleTempCameraFiles(getApplication())
        _uiState.value = ReceiptScannerUiState.Idle
    }

    fun onCropImage(cropRect: NormalizedCropRect) {
        if (cropRect.isFullFrame || _isEditingImage.value) return
        val currentUri = currentActiveUri() ?: return
        ocrJob?.cancel()
        ocrJob = null
        viewModelScope.launch {
            _isEditingImage.value = true
            try {
                val croppedUri = withContext(Dispatchers.IO) {
                    ImageUtils.cropAndSaveReceiptImage(getApplication(), currentUri, cropRect)
                }
                if (croppedUri != null) {
                    onImageSelected(croppedUri)
                }
            } finally {
                _isEditingImage.value = false
            }
        }
    }

    fun onImagesSelected(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (uris.size == 1) {
            onImageSelected(uris.first())
            return
        }
        ocrJob?.cancel()
        ocrJob = null
        viewModelScope.launch {
            _isEditingImage.value = true
            try {
                val stitched = withContext(Dispatchers.IO) {
                    ImageUtils.stitchReceiptPagesVertically(getApplication(), uris)
                }
                onImageSelected(stitched ?: uris.first())
            } finally {
                _isEditingImage.value = false
            }
        }
    }

    fun onRotateImage(degrees: Float = 90f) {
        if (_isEditingImage.value) return
        val currentUri = currentActiveUri() ?: return
        ocrJob?.cancel()
        ocrJob = null
        viewModelScope.launch {
            _isEditingImage.value = true
            try {
                val rotatedUri = withContext(Dispatchers.IO) {
                    ImageUtils.rotateAndSaveReceiptImage(getApplication(), currentUri, degrees)
                }
                if (rotatedUri != null) {
                    onImageSelected(rotatedUri)
                }
            } finally {
                _isEditingImage.value = false
            }
        }
    }

    private fun currentActiveUri(): Uri? = when (val state = _uiState.value) {
        is ReceiptScannerUiState.ImageSelected -> state.uri
        is ReceiptScannerUiState.Success -> state.uri
        is ReceiptScannerUiState.EmptyResult -> state.uri
        is ReceiptScannerUiState.Error -> state.uri
        is ReceiptScannerUiState.Processing, ReceiptScannerUiState.Idle -> null
    }

    companion object {
        private const val KEY_SELECTED_URI = "key_selected_receipt_uri"
    }
}
