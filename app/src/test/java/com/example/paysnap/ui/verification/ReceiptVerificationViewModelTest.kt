package com.example.paysnap.ui.verification

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import com.example.paysnap.data.ai.CloudAiConsentManager
import com.example.paysnap.domain.ai.ReceiptAiService
import com.example.paysnap.domain.ai.model.AiCorrectionResult
import com.example.paysnap.domain.model.ParsedReceipt
import com.example.paysnap.domain.model.ReceiptItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ReceiptVerificationViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeAiService: FakeReceiptAiService
    private lateinit var fakeConsentManager: FakeConsentManager

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeAiService = FakeReceiptAiService()
        fakeConsentManager = FakeConsentManager()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        savedStateHandle: SavedStateHandle = SavedStateHandle()
    ): ReceiptVerificationViewModel {
        return ReceiptVerificationViewModel(
            application = Application(),
            savedStateHandle = savedStateHandle,
            aiService = fakeAiService,
            consentManager = fakeConsentManager
        )
    }

    @Test
    fun initialize_loadsInitialReceiptCorrectly() {
        val vm = createViewModel()
        val parsed = ParsedReceipt(
            merchantName = "Mekan A",
            detectedTotalKurus = 5000L,
            items = listOf(ReceiptItem(id = "1", name = "Çay", quantity = 2, totalPriceKurus = 4000L))
        )

        vm.initialize(parsed, "content://test/uri")

        val state = vm.editorState.value
        assertEquals("Mekan A", state.merchantName)
        assertEquals(5000L, state.detectedTotalKurus)
        assertEquals(1, state.items.size)
        assertEquals("content://test/uri", vm.imageUriString.value)
    }

    @Test
    fun requestAiRepair_whenConsentNotGranted_showsConsentDialog_zeroServiceCalls() = runTest {
        val vm = createViewModel()
        vm.initialize(ParsedReceipt(merchantName = "Mekan"), null)

        fakeConsentManager.consentGranted = false

        vm.requestAiRepair(null, "ocr text")
        advanceUntilIdle()

        assertTrue(vm.showConsentDialog.value)
        assertEquals(0, fakeAiService.repairCallsCount)
    }

    @Test
    fun declineConsent_closesDialog_zeroServiceCalls() = runTest {
        val vm = createViewModel()
        vm.initialize(ParsedReceipt(merchantName = "Mekan"), null)

        vm.requestAiRepair(null, "ocr text")
        assertTrue(vm.showConsentDialog.value)

        vm.declineConsent()

        assertFalse(vm.showConsentDialog.value)
        assertEquals(0, fakeAiService.repairCallsCount)
        assertFalse(fakeConsentManager.isConsented())
    }

    @Test
    fun grantConsentAndStartRepair_recordsConsent_andCallsService() = runTest {
        val vm = createViewModel()
        vm.initialize(ParsedReceipt(merchantName = "Mekan"), null)

        val aiResult = AiCorrectionResult(
            merchantName = "AI Mekan",
            items = listOf(ReceiptItem(id = "ai-1", name = "Kebap", quantity = 1, totalPriceKurus = 20000L)),
            aiDetectedTotalKurus = 20000L
        )
        fakeAiService.repairResultToReturn = Result.success(aiResult)

        vm.grantConsentAndStartRepair(null, "ocr text")
        advanceUntilIdle()

        assertTrue(fakeConsentManager.isConsented())
        assertTrue(vm.isConsentGranted.value)
        assertFalse(vm.showConsentDialog.value)
        assertEquals(1, fakeAiService.repairCallsCount)
        assertNotNull(vm.aiPreviewResult.value)
        assertEquals("AI Mekan", vm.aiPreviewResult.value?.merchantName)
    }

    @Test
    fun requestAiRepair_concurrentCallsBlockedByMutex() = runTest {
        val vm = createViewModel()
        vm.initialize(ParsedReceipt(merchantName = "Mekan"), null)
        fakeConsentManager.consentGranted = true

        fakeAiService.delayMs = 2000L // Gecikmeli servis

        vm.requestAiRepair(null, "ocr text 1")
        // Hemen ardından ikinci çağrıyı yap (loading devam ederken)
        vm.requestAiRepair(null, "ocr text 2")

        advanceUntilIdle()

        // Eşzamanlı istek mutex tarafından engellendiği için yalnızca 1 servis çağrısı yapılmalı
        assertEquals(1, fakeAiService.repairCallsCount)
    }

    @Test
    fun cancelAiRepair_cancelsJob_andClearsLoading() = runTest {
        val vm = createViewModel()
        vm.initialize(ParsedReceipt(merchantName = "Mekan"), null)
        fakeConsentManager.consentGranted = true

        fakeAiService.delayMs = 5000L

        vm.requestAiRepair(null, "ocr text")
        assertTrue(vm.isAiLoading.value)

        vm.cancelAiRepair()
        advanceUntilIdle()

        assertFalse(vm.isAiLoading.value)
    }

    @Test
    fun revokeConsent_resetsConsent_clearsPreview_andCancelsInFlight() = runTest {
        val vm = createViewModel()
        vm.initialize(ParsedReceipt(merchantName = "Mekan"), null)
        fakeConsentManager.consentGranted = true

        // Preview var olsun
        val aiResult = AiCorrectionResult(
            merchantName = "AI Mekan",
            items = listOf(ReceiptItem(id = "1", name = "Item", totalPriceKurus = 100L))
        )
        fakeAiService.repairResultToReturn = Result.success(aiResult)

        vm.requestAiRepair(null, "ocr")
        advanceUntilIdle()
        assertNotNull(vm.aiPreviewResult.value)

        // İzni geri al
        vm.revokeConsent()

        assertFalse(fakeConsentManager.isConsented())
        assertFalse(vm.isConsentGranted.value)
        assertNull(vm.aiPreviewResult.value)
    }

    @Test
    fun acceptAiPreview_appliesItems_preservesDetectedTotal_andGeneratesInsight() = runTest {
        val vm = createViewModel()
        val originalParsed = ParsedReceipt(
            merchantName = "Eski Mekan",
            detectedTotalKurus = 50000L, // Resmi toplam
            items = listOf(ReceiptItem(id = "1", name = "Eski Kalem", totalPriceKurus = 1000L))
        )
        vm.initialize(originalParsed, null)
        fakeConsentManager.consentGranted = true

        val aiResult = AiCorrectionResult(
            merchantName = "Yeni AI Mekan",
            items = listOf(ReceiptItem(id = "ai-1", name = "Karışık Pizza", quantity = 1, totalPriceKurus = 45000L)),
            aiDetectedTotalKurus = 45000L
        )
        fakeAiService.repairResultToReturn = Result.success(aiResult)

        vm.requestAiRepair(null, "ocr")
        advanceUntilIdle()

        vm.acceptAiPreview()

        val state = vm.editorState.value
        assertEquals("Yeni AI Mekan", state.merchantName)
        assertEquals(1, state.items.size)
        assertEquals("Karışık Pizza", state.items[0].name)
        // Kural: detectedTotalKurus korunur!
        assertEquals(50000L, state.detectedTotalKurus)
        assertNull(vm.aiPreviewResult.value)
        assertTrue(state.canUndoAi)
        assertNotNull(state.aiInsightNote)
    }

    @Test
    fun rejectAiPreview_clearsPreview_leavesEditorUnchanged() = runTest {
        val vm = createViewModel()
        val original = ParsedReceipt(merchantName = "Orijinal", items = listOf(ReceiptItem(name = "A", totalPriceKurus = 100L)))
        vm.initialize(original, null)
        fakeConsentManager.consentGranted = true

        fakeAiService.repairResultToReturn = Result.success(
            AiCorrectionResult(merchantName = "AI", items = listOf(ReceiptItem(name = "B", totalPriceKurus = 200L)))
        )

        vm.requestAiRepair(null, "ocr")
        advanceUntilIdle()
        assertNotNull(vm.aiPreviewResult.value)

        vm.rejectAiPreview()

        assertNull(vm.aiPreviewResult.value)
        assertEquals("Orijinal", vm.editorState.value.merchantName)
        assertEquals("A", vm.editorState.value.items[0].name)
    }

    @Test
    fun undoAiRequested_whenDirty_showsConfirmation_andRevertsOnConfirm() = runTest {
        val vm = createViewModel()
        vm.initialize(ParsedReceipt(merchantName = "Orijinal", items = listOf(ReceiptItem(id = "1", name = "A", totalPriceKurus = 100L))), null)
        fakeConsentManager.consentGranted = true

        fakeAiService.repairResultToReturn = Result.success(
            AiCorrectionResult(items = listOf(ReceiptItem(id = "ai-1", name = "AI Item", totalPriceKurus = 500L)))
        )

        vm.requestAiRepair(null, "ocr")
        advanceUntilIdle()
        vm.acceptAiPreview()

        // El ile düzenleme yap
        vm.addItem("Kullanıcı Ekledi", 1, 300L)
        assertTrue(vm.editorState.value.isPreAiStateDirty)

        // Geri al iste
        vm.onUndoAiRequested()
        assertTrue(vm.showAiUndoConfirmation.value)

        // Onayla
        vm.confirmUndoAi()
        assertFalse(vm.showAiUndoConfirmation.value)
        assertEquals(1, vm.editorState.value.items.size)
        assertEquals("A", vm.editorState.value.items[0].name)
    }

    private class FakeReceiptAiService : ReceiptAiService {
        var repairResultToReturn: Result<AiCorrectionResult> = Result.success(AiCorrectionResult(items = emptyList()))
        var insightResultToReturn: Result<String> = Result.success("Masa harcama notu")
        var repairCallsCount = 0
        var delayMs: Long = 0

        override suspend fun repairReceipt(imageBytes: ByteArray?, rawOcrText: String): Result<AiCorrectionResult> {
            repairCallsCount++
            if (delayMs > 0) delay(delayMs)
            return repairResultToReturn
        }

        override suspend fun generateShortInsight(items: List<ReceiptItem>, totalKurus: Long, merchantName: String?): Result<String> {
            return insightResultToReturn
        }
    }

    private class FakeConsentManager : CloudAiConsentManager(Application()) {
        var consentGranted = false
        override fun isConsented(): Boolean = consentGranted
        override fun setConsent(granted: Boolean) { consentGranted = granted }
        override fun revokeConsent() { consentGranted = false }
    }
}

