package com.example.paysnap.ui.verification

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import com.example.paysnap.domain.editor.ReceiptEditor
import com.example.paysnap.domain.editor.ReceiptEditorState
import com.example.paysnap.domain.model.ConfirmedReceipt
import com.example.paysnap.domain.model.ParsedReceipt
import com.example.paysnap.domain.model.ReceiptItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class ReceiptVerificationViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    private var editor = ReceiptEditor(ReceiptEditorState())

    private val _editorState = MutableStateFlow(editor.state)
    val editorState: StateFlow<ReceiptEditorState> = _editorState.asStateFlow()

    private val _imageUriString = MutableStateFlow<String?>(savedStateHandle[KEY_IMAGE_URI])
    val imageUriString: StateFlow<String?> = _imageUriString.asStateFlow()

    private var isInitialized = false

    /**
     * Doğrulama ekranı ilk açıldığında taranan fiş verisini ve görsel adresini yükler.
     * Süreç yenilenmesinde (process death) SavedStateHandle'daki veriler önceliklidir.
     * OCR yeniden çalıştırıldığında yeni initialReceipt verilirse üzerine yazar.
     */
    fun initialize(receipt: ParsedReceipt, imageUri: String?) {
        if (isInitialized) return

        val savedItemsJson: String? = savedStateHandle[KEY_ITEMS]
        val savedMerchantName: String? = savedStateHandle[KEY_MERCHANT_NAME]
        val savedDetectedTotal: Long? = savedStateHandle[KEY_DETECTED_TOTAL]
        val savedImageUri: String? = savedStateHandle[KEY_IMAGE_URI]

        val initialItems = if (savedItemsJson != null) {
            deserializeItems(savedItemsJson)
        } else {
            receipt.items
        }
        val initialMerchant = savedMerchantName ?: receipt.merchantName
        val initialTotal = savedDetectedTotal ?: receipt.detectedTotalKurus
        val initialUri = savedImageUri ?: imageUri

        editor = ReceiptEditor(
            ReceiptEditorState(
                items = initialItems,
                merchantName = initialMerchant,
                detectedTotalKurus = initialTotal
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

    private fun persistState() {
        savedStateHandle[KEY_ITEMS] = serializeItems(editor.state.items)
        savedStateHandle[KEY_MERCHANT_NAME] = editor.state.merchantName
        savedStateHandle[KEY_DETECTED_TOTAL] = editor.state.detectedTotalKurus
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
    }
}
