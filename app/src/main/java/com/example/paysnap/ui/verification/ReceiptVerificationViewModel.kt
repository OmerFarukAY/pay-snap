package com.example.paysnap.ui.verification

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.example.paysnap.BuildConfig
import com.example.paysnap.data.ai.CloudAiConsentManager
import com.example.paysnap.data.ai.GeminiReceiptServiceImpl
import com.example.paysnap.data.ai.ReceiptImagePreparer
import com.example.paysnap.domain.ai.ReceiptAiService
import com.example.paysnap.domain.ai.ReceiptInsightCalculator
import com.example.paysnap.domain.ai.model.AiCorrectionResult
import com.example.paysnap.domain.editor.ReceiptEditor
import com.example.paysnap.domain.editor.ReceiptEditorState
import com.example.paysnap.domain.model.ConfirmedReceipt
import com.example.paysnap.domain.model.ParsedReceipt
import com.example.paysnap.domain.model.ReceiptItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import org.json.JSONArray
import org.json.JSONObject

/**
 * Adisyon doğrulama, düzenleme ve yapay zeka fallback işlemlerini yöneten ViewModel.
 *
 * Mimari ve Yaşam Döngüsü Notları:
 * - isAiLoading ve aiPreviewResult durumları ekran döndürmelerinde (configuration change) korunur.
 * - Devam eden (in-flight) AI ağ istekleri ve henüz onaylanmamış önizlemeler sistem tarafından
 *   sürecin sonlandırılması (process death) durumunda kaybedilir; onaylanmış veriler SavedStateHandle ile korunur.
 * - Eşzamanlı istekleri engellemek için thread-safe Mutex kilidi kullanılır.
 */
class ReceiptVerificationViewModel @JvmOverloads constructor(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
    private val aiService: ReceiptAiService = GeminiReceiptServiceImpl(application),
    private val consentManager: CloudAiConsentManager = CloudAiConsentManager(application)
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

    // Ekran rotasyonunda tekrar tetiklenmemesi için one-shot hata event akışı
    private val _aiErrorEvent = Channel<String>(Channel.BUFFERED)
    val aiErrorEvent: Flow<String> = _aiErrorEvent.receiveAsFlow()

    private val aiRequestMutex = Mutex()
    private var inFlightAiJob: Job? = null
    private var isInitialized = false

    val isApiKeyAvailable: Boolean
        get() = BuildConfig.GEMINI_API_KEY.trim().isNotBlank()

    /**
     * Doğrulama ekranı ilk açıldığında taranan fiş verisini ve görsel adresini yükler.
     * Süreç yenilenmesinde (process death) SavedStateHandle'daki veriler önceliklidir.
     */
    fun initialize(receipt: ParsedReceipt, imageUri: String?) {
        if (isInitialized) return

        val savedItemsJson: String? = savedStateHandle[KEY_ITEMS]
        val savedMerchantName: String? = savedStateHandle[KEY_MERCHANT_NAME]
        val savedDetectedTotal: Long? = savedStateHandle[KEY_DETECTED_TOTAL]
        val savedImageUri: String? = savedStateHandle[KEY_IMAGE_URI]
        val savedInsightNote: String? = savedStateHandle[KEY_AI_INSIGHT_NOTE]

        val initialItems = if (savedItemsJson != null) {
            deserializeItems(savedItemsJson)
        } else {
            receipt.items
        }
        val initialMerchant = savedMerchantName ?: receipt.merchantName
        val initialTotal = savedDetectedTotal ?: receipt.detectedTotalKurus
        val initialUri = savedImageUri ?: imageUri
        val initialInsight = savedInsightNote ?: receipt.aiInsightNote

        editor = ReceiptEditor(
            ReceiptEditorState(
                items = initialItems,
                merchantName = initialMerchant,
                detectedTotalKurus = initialTotal,
                aiInsightNote = initialInsight
            )
        )

        _editorState.value = editor.state
        _imageUriString.value = initialUri
        savedStateHandle[KEY_IMAGE_URI] = initialUri
        persistState()

        isInitialized = true
    }

    fun updateItem(item: ReceiptItem) {
        editor = editor.updateItem(item)
        _editorState.value = editor.state
        persistState()
    }

    fun deleteItem(itemId: String) {
        editor = editor.deleteItem(itemId)
        _editorState.value = editor.state
        persistState()
    }

    fun undoDelete() {
        editor = editor.undoDelete()
        _editorState.value = editor.state
        persistState()
    }

    fun addItem(name: String, quantity: Int, priceKurus: Long) {
        editor = editor.addItem(name, quantity, priceKurus)
        _editorState.value = editor.state
        persistState()
    }

    fun setDetectedTotal(kurus: Long?) {
        editor = editor.setDetectedTotal(kurus)
        _editorState.value = editor.state
        persistState()
    }

    fun setMerchantName(name: String?) {
        editor = editor.setMerchantName(name)
        _editorState.value = editor.state
        persistState()
    }

    fun getConfirmedReceipt(): ConfirmedReceipt {
        return editor.toConfirmedReceipt()
    }

    // --- YAPAY ZEKA FALLBACK VE İÇGÖRÜ İŞLEMLERİ ---

    /**
     * Gemini onarım akışını başlatır.
     * Rıza yoksa açık rıza penceresi açar; eşzamanlı ikinci çağrıyı engeller.
     */
    fun requestAiRepair(imageUriString: String?, rawOcrText: String) {
        if (!isApiKeyAvailable) {
            _aiErrorEvent.trySend("AI için API anahtarı tanımlı değil (local.properties).")
            return
        }

        if (!consentManager.isConsented()) {
            _showConsentDialog.value = true
            return
        }

        if (!aiRequestMutex.tryLock()) {
            // Zaten devam eden bir istek var, eşzamanlı ikinci isteği yok say
            return
        }

        _isAiLoading.value = true

        inFlightAiJob = viewModelScope.launch {
            try {
                val imageBytes = imageUriString?.let { uriStr ->
                    try {
                        val uri = Uri.parse(uriStr)
                        ReceiptImagePreparer.prepareImageBytes(getApplication(), uri)
                    } catch (_: Exception) {
                        null
                    }
                }

                if (imageBytes == null && rawOcrText.isBlank()) {
                    _aiErrorEvent.send("AI onarımı için görsel veya OCR metni yüklenemedi.")
                    return@launch
                }

                val result = aiService.repairReceipt(imageBytes, rawOcrText)
                result.fold(
                    onSuccess = { correction ->
                        _aiPreviewResult.value = correction
                    },
                    onFailure = { error ->
                        if (error !is CancellationException) {
                            _aiErrorEvent.send(error.message ?: "Yapay zeka onarımı sırasında hata oluştu.")
                        }
                    }
                )
            } catch (e: CancellationException) {
                // Kullanıcı iptali, hata basma
                throw e
            } catch (e: Exception) {
                _aiErrorEvent.send(e.message ?: "Beklenmeyen bir hata oluştu.")
            } finally {
                _isAiLoading.value = false
                if (aiRequestMutex.isLocked) {
                    aiRequestMutex.unlock()
                }
            }
        }
    }

    fun cancelAiRepair() {
        inFlightAiJob?.cancel()
        _isAiLoading.value = false
    }

    fun grantConsentAndStartRepair(imageUriString: String?, rawOcrText: String) {
        consentManager.setConsent(true)
        _isConsentGranted.value = true
        _showConsentDialog.value = false
        requestAiRepair(imageUriString, rawOcrText)
    }

    fun declineConsent() {
        _showConsentDialog.value = false
        // Rıza verilmedi: Sıfır ağ çağrısı
    }

    fun revokeConsent() {
        consentManager.revokeConsent()
        _isConsentGranted.value = false
        cancelAiRepair()
        _aiPreviewResult.value = null
    }

    fun acceptAiPreview() {
        val preview = _aiPreviewResult.value ?: return
        editor = editor.applyAiCorrection(preview)
        _editorState.value = editor.state
        persistState()
        _aiPreviewResult.value = null

        // Başarılı uygulamada deterministik harcama içgörüsünü otomatik türet
        val insight = ReceiptInsightCalculator.generateSpendingInsight(
            items = editor.state.items,
            totalKurus = editor.state.calculatedTotalKurus
        )
        if (insight != null) {
            editor = editor.setAiInsightNote(insight)
            _editorState.value = editor.state
            persistState()
        }
    }

    fun rejectAiPreview() {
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
        _editorState.value = editor.state
        persistState()
    }

    fun generateDeterministicInsight() {
        val insight = ReceiptInsightCalculator.generateSpendingInsight(
            items = editor.state.items,
            totalKurus = editor.state.calculatedTotalKurus
        )
        editor = editor.setAiInsightNote(insight)
        _editorState.value = editor.state
        persistState()
    }

    fun clearInsightNote() {
        editor = editor.setAiInsightNote(null)
        _editorState.value = editor.state
        persistState()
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
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("name", item.name)
            obj.put("quantity", item.quantity)
            obj.put("totalPriceKurus", item.totalPriceKurus)
            obj.put("confidenceWarning", item.confidenceWarning)
            array.put(obj)
        }
        return array.toString()
    }

    private fun deserializeItems(json: String): List<ReceiptItem> {
        return try {
            val array = JSONArray(json)
            val list = mutableListOf<ReceiptItem>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    ReceiptItem(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        quantity = obj.getInt("quantity"),
                        totalPriceKurus = obj.getLong("totalPriceKurus"),
                        confidenceWarning = obj.optBoolean("confidenceWarning", false)
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val KEY_IMAGE_URI = "key_verification_image_uri"
        private const val KEY_ITEMS = "key_verification_items"
        private const val KEY_MERCHANT_NAME = "key_verification_merchant_name"
        private const val KEY_DETECTED_TOTAL = "key_verification_detected_total"
        private const val KEY_AI_INSIGHT_NOTE = "key_verification_ai_insight_note"
    }
}
