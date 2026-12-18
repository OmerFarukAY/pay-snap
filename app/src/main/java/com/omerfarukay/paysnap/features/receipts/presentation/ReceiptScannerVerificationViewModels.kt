package com.omerfarukay.paysnap.features.receipts.presentation

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.features.receipts.data.ai.CloudAiConsentManager
import com.omerfarukay.paysnap.features.receipts.data.ai.ReceiptImagePreparer
import com.omerfarukay.paysnap.features.receipts.domain.ai.ReceiptAiFailure
import com.omerfarukay.paysnap.features.receipts.domain.ai.ReceiptAiService
import com.omerfarukay.paysnap.features.receipts.domain.ai.ReceiptInsightCalculator
import com.omerfarukay.paysnap.features.receipts.domain.ai.model.AiCorrectionResult
import com.omerfarukay.paysnap.features.receipts.domain.editor.ReceiptEditor
import com.omerfarukay.paysnap.features.receipts.domain.editor.ReceiptEditorState
import com.omerfarukay.paysnap.features.receipts.domain.model.ConfirmedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptPreviewReview
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptHandoffPolicy
import dagger.hilt.android.lifecycle.HiltViewModel
import com.omerfarukay.paysnap.features.receipts.domain.editor.ReceiptAiProposalPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject

@HiltViewModel
class ReceiptVerificationViewModel @Inject constructor(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
    private val aiService: ReceiptAiService,
    private val consentManager: CloudAiConsentManager,
) : AndroidViewModel(application) {

    private var editor = ReceiptEditor(ReceiptEditorState())

    private val _editorState = MutableStateFlow(editor.state)
    val editorState: StateFlow<ReceiptEditorState> = _editorState.asStateFlow()

    private val _imageUriString = MutableStateFlow<String?>(savedStateHandle[KEY_IMAGE_URI])
    val imageUriString: StateFlow<String?> = _imageUriString.asStateFlow()

    private val _isAiLoading = MutableStateFlow(false)
    val isAiLoading: StateFlow<Boolean> = _isAiLoading.asStateFlow()

    private val _aiPreviewResult = MutableStateFlow<AiCorrectionResult?>(null)
    val aiPreviewResult: StateFlow<AiCorrectionResult?> = _aiPreviewResult.asStateFlow()

    private val _isConsentGranted = MutableStateFlow(consentManager.isConsented())
    val isConsentGranted: StateFlow<Boolean> = _isConsentGranted.asStateFlow()

    private val _showConsentDialog = MutableStateFlow(false)
    val showConsentDialog: StateFlow<Boolean> = _showConsentDialog.asStateFlow()

    private val _showAiUndoConfirmation = MutableStateFlow(false)
    val showAiUndoConfirmation: StateFlow<Boolean> = _showAiUndoConfirmation.asStateFlow()

    private val _aiFeedback = MutableStateFlow<Int?>(null)
    internal val aiFeedback = _aiFeedback.asStateFlow()

    private var inFlightAiJob: Job? = null
    private var previewBase: ReceiptEditor? = null
    private var activeSessionId: String? = null
    private var previewReview: ReceiptPreviewReview? = null
    private val _previewReviewedRows = MutableStateFlow<Set<String>>(emptySet())
    internal val previewReviewedRows = _previewReviewedRows.asStateFlow()
    private val _previewSummaryReviewed = MutableStateFlow(false)
    internal val previewSummaryReviewed = _previewSummaryReviewed.asStateFlow()

    internal fun markPreviewSummaryReviewed() {
        if (previewReview != null) _previewSummaryReviewed.value = true
    }

    internal fun confirmedForHandoff(): ConfirmedReceipt? {
        val review = previewReview
        if (review != null && !review.canConfirm(
                editor.state.items, editor.state.detectedTotalKurus,
                _previewReviewedRows.value, _previewSummaryReviewed.value,
            )
        ) return null
        return editor.toConfirmedReceipt().takeIf(ReceiptHandoffPolicy::hasValidNet)
    }

    val isApiKeyAvailable: Boolean
        get() = aiService.isConfigured

    fun initialize(sessionId: String, receipt: ParsedReceipt, imageUri: String?) {
        if (activeSessionId == sessionId) return
        cancelAiRepair()
        _aiFeedback.value = null
        activeSessionId = sessionId
        previewReview = receipt.previewReview
        _previewReviewedRows.value = emptySet()
        _previewSummaryReviewed.value = false

        val isSameSavedSession = savedStateHandle.get<String>(KEY_SESSION_ID) == sessionId
        val savedItemsJson: String? = if (isSameSavedSession) savedStateHandle[KEY_ITEMS] else null
        val restoredMerchantName: String? = if (isSameSavedSession && savedStateHandle.contains(KEY_MERCHANT_NAME)) {
            savedStateHandle[KEY_MERCHANT_NAME]
        } else {
            receipt.merchantName
        }
        val restoredDetectedTotal: Long? = if (isSameSavedSession && savedStateHandle.contains(KEY_DETECTED_TOTAL)) {
            savedStateHandle[KEY_DETECTED_TOTAL]
        } else {
            receipt.detectedTotalKurus
        }
        val savedImageUri: String? = if (isSameSavedSession) savedStateHandle[KEY_IMAGE_URI] else null
        val restoredInsightNote: String? = if (isSameSavedSession && savedStateHandle.contains(KEY_AI_INSIGHT_NOTE)) {
            savedStateHandle[KEY_AI_INSIGHT_NOTE]
        } else {
            receipt.aiInsightNote
        }

        editor = ReceiptEditor(
            ReceiptEditorState(
                items = savedItemsJson?.let(::deserializeItems) ?: receipt.items,
                merchantName = restoredMerchantName,
                detectedTotalKurus = restoredDetectedTotal,
                aiInsightNote = restoredInsightNote,
            )
        )
        _editorState.value = editor.state
        _imageUriString.value = savedImageUri ?: imageUri
        rejectAiPreview()
        _showConsentDialog.value = false
        _showAiUndoConfirmation.value = false

        savedStateHandle[KEY_SESSION_ID] = sessionId
        savedStateHandle[KEY_IMAGE_URI] = _imageUriString.value
        persistState()
    }

    fun updateItem(item: ReceiptItem) {
        editor = editor.updateItem(item)
        if (previewReview != null && editor.state.items.any { it.id == item.id }) {
            _previewReviewedRows.value = _previewReviewedRows.value + item.id
            _previewSummaryReviewed.value = false
        }
        _editorState.value = editor.state
        persistState()
    }

    fun deleteItem(itemId: String) {
        editor = editor.deleteItem(itemId)
        _previewReviewedRows.value = _previewReviewedRows.value - itemId
        _previewSummaryReviewed.value = false
        _editorState.value = editor.state
        persistState()
    }

    fun undoDelete() {
        editor = editor.undoDelete()
        _previewSummaryReviewed.value = false
        _editorState.value = editor.state
        persistState()
    }

    fun addItem(name: String, quantity: Int, priceKurus: Long) {
        editor = editor.addItem(name, quantity, priceKurus)
        _previewSummaryReviewed.value = false
        _editorState.value = editor.state
        persistState()
    }

    fun setDetectedTotal(kurus: Long?) {
        editor = editor.setDetectedTotal(kurus)
        _previewSummaryReviewed.value = false
        _editorState.value = editor.state
        persistState()
    }

    fun setMerchantName(name: String?) {
        editor = editor.setMerchantName(name)
        _editorState.value = editor.state
        persistState()
    }

    fun getConfirmedReceipt(): ConfirmedReceipt = editor.toConfirmedReceipt()

    fun requestAiRepair() {
        if (!isApiKeyAvailable) {
            _aiFeedback.value = R.string.receipt_ai_unavailable
            return
        }
        if (inFlightAiJob?.isActive == true) return
        _aiFeedback.value = null
        if (_imageUriString.value.isNullOrBlank()) {
            _aiFeedback.value = R.string.receipt_ai_missing_input
            return
        }
        // Confirmation applies to this photograph, even after earlier consent.
        _showConsentDialog.value = true
    }

    private fun startAiRepair(imageUriString: String) {
        if (inFlightAiJob?.isActive == true || !consentManager.isConsented()) return
        rejectAiPreview()
        val requestBase = editor
        _isAiLoading.value = true
        val launchedJob = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val imageBytes = imageUriString.let { uriStr ->
                    try {
                        ReceiptImagePreparer.prepareImageBytes(getApplication(), Uri.parse(uriStr))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
                if (imageBytes == null) {
                    _aiFeedback.value = R.string.receipt_ai_missing_input
                    return@launch
                }
                aiService.repairReceipt(imageBytes, rawOcrText = "").fold(
                    onSuccess = { correction ->
                        if (editor !== requestBase) {
                            _aiFeedback.value = R.string.receipt_ai_stale_proposal
                        } else {
                            when (ReceiptAiProposalPolicy.evaluate(requestBase.state, correction)) {
                                ReceiptAiProposalPolicy.Decision.SHOW_PREVIEW -> {
                                    previewBase = requestBase
                                    _aiPreviewResult.value = correction
                                }
                                ReceiptAiProposalPolicy.Decision.NO_CHANGE ->
                                    _aiFeedback.value = R.string.receipt_ai_no_change
                                ReceiptAiProposalPolicy.Decision.UNSAFE ->
                                    _aiFeedback.value = R.string.receipt_ai_unsafe_proposal
                            }
                        }
                    },
                    onFailure = { error ->
                        if (error !is CancellationException) {
                            _aiFeedback.value = aiFailureMessage(error)
                        }
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _aiFeedback.value = aiFailureMessage(e)
            } finally {
                if (inFlightAiJob == coroutineContext[Job]) {
                    inFlightAiJob = null
                    _isAiLoading.value = false
                }
            }
        }
        inFlightAiJob = launchedJob
        launchedJob.start()
    }

    fun cancelAiRepair() {
        val activeJob = inFlightAiJob
        inFlightAiJob = null
        activeJob?.cancel()
        _isAiLoading.value = false
        if (activeJob != null) _aiFeedback.value = R.string.receipt_ai_cancelled
    }

    private fun aiFailureMessage(error: Throwable): Int = when ((error as? ReceiptAiFailure)?.reason) {
        ReceiptAiFailure.Reason.NOT_CONFIGURED -> R.string.receipt_ai_unavailable
        ReceiptAiFailure.Reason.OFFLINE -> R.string.receipt_ai_offline
        ReceiptAiFailure.Reason.TIMEOUT -> R.string.receipt_ai_timeout
        ReceiptAiFailure.Reason.UNAUTHORIZED -> R.string.receipt_ai_unauthorized
        ReceiptAiFailure.Reason.QUOTA -> R.string.receipt_ai_quota
        ReceiptAiFailure.Reason.MODEL_UNAVAILABLE -> R.string.receipt_ai_model_unavailable
        ReceiptAiFailure.Reason.INVALID_RESPONSE -> R.string.receipt_ai_invalid_response
        ReceiptAiFailure.Reason.SERVICE_ERROR, null -> R.string.receipt_ai_service_error
    }

    fun grantConsentAndStartRepair() {
        if (!_showConsentDialog.value || !isApiKeyAvailable) return
        val image = _imageUriString.value ?: return
        consentManager.setConsent(true)
        _isConsentGranted.value = true
        _showConsentDialog.value = false
        startAiRepair(image)
    }

    fun declineConsent() {
        _showConsentDialog.value = false
    }

    fun revokeConsent() {
        consentManager.revokeConsent()
        _isConsentGranted.value = false
        cancelAiRepair()
        rejectAiPreview()
    }

    fun acceptAiPreview() {
        val preview = _aiPreviewResult.value ?: return
        if (editor !== previewBase) {
            rejectAiPreview()
            _aiFeedback.value = R.string.receipt_ai_stale_proposal
            return
        }
        editor = editor.applyAiCorrection(preview)
        _previewReviewedRows.value = emptySet()
        _previewSummaryReviewed.value = false
        val insight = ReceiptInsightCalculator.generateSpendingInsight(
            items = editor.state.items,
            totalKurus = editor.state.calculatedTotalKurus,
        )
        if (insight != null) {
            editor = editor.setAiInsightNote(insight)
        }
        _editorState.value = editor.state
        persistState()
        rejectAiPreview()
    }

    fun rejectAiPreview() {
        previewBase = null
        _aiPreviewResult.value = null
    }

    fun onUndoAiRequested() {
        if (editor.state.isPreAiStateDirty) {
            _showAiUndoConfirmation.value = true
        } else {
            executeUndoAi()
        }
    }

    fun confirmUndoAi() {
        _showAiUndoConfirmation.value = false
        executeUndoAi()
    }

    fun dismissUndoAiConfirmation() {
        _showAiUndoConfirmation.value = false
    }

    private fun executeUndoAi() {
        editor = editor.undoAiCorrection()
        _previewReviewedRows.value = emptySet()
        _previewSummaryReviewed.value = false
        _editorState.value = editor.state
        persistState()
    }

    fun clearInsightNote() {
        editor = editor.setAiInsightNote(null)
        _editorState.value = editor.state
        persistState()
    }

    fun clearAiFeedback() {
        _aiFeedback.value = null
    }

    private fun persistState() {
        savedStateHandle[KEY_ITEMS] = serializeItems(editor.state.items)
        savedStateHandle[KEY_MERCHANT_NAME] = editor.state.merchantName
        savedStateHandle[KEY_DETECTED_TOTAL] = editor.state.detectedTotalKurus
        savedStateHandle[KEY_AI_INSIGHT_NOTE] = editor.state.aiInsightNote
    }

    private fun serializeItems(items: List<ReceiptItem>): String {
        val array = JSONArray()
        for (item in items) {
            array.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("quantity", item.quantity)
                    put("totalPriceKurus", item.totalPriceKurus)
                    put("confidenceWarning", item.confidenceWarning)
                }
            )
        }
        return array.toString()
    }

    private fun deserializeItems(json: String): List<ReceiptItem> = runCatching {
        val array = JSONArray(json)
        buildList(array.length()) {
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                add(
                    ReceiptItem(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        quantity = obj.getInt("quantity"),
                        totalPriceKurus = obj.getLong("totalPriceKurus"),
                        confidenceWarning = obj.optBoolean("confidenceWarning", false),
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    companion object {
        private const val KEY_SESSION_ID = "key_verification_session_id"
        private const val KEY_IMAGE_URI = "key_verification_image_uri"
        private const val KEY_ITEMS = "key_verification_items"
        private const val KEY_MERCHANT_NAME = "key_verification_merchant_name"
        private const val KEY_DETECTED_TOTAL = "key_verification_detected_total"
        private const val KEY_AI_INSIGHT_NOTE = "key_verification_ai_insight_note"
    }
}
