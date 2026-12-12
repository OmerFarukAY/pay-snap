package com.omerfarukay.paysnap.features.receipts.presentation

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import java.io.File
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.theme.AppThemeMode
import com.omerfarukay.paysnap.core.theme.DenkTheme
import com.omerfarukay.paysnap.features.receipts.data.ai.CloudAiConsentManager
import com.omerfarukay.paysnap.features.receipts.domain.ai.ReceiptAiFailure
import com.omerfarukay.paysnap.features.receipts.domain.ai.ReceiptAiService
import com.omerfarukay.paysnap.features.receipts.domain.ai.model.AiCorrectionResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReceiptAiRepairUiTest {
    @get:Rule val compose = createComposeRule()

    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val before = ParsedReceipt(
        items = listOf(ReceiptItem(id = "first", name = "Local item", totalPriceKurus = 5000)),
        detectedTotalKurus = 10000,
        rawOcrText = "Local item",
    )

    @Test
    fun scannerSummaryExplainsUnavailableAi() {
        compose.setContent {
            DenkTheme(themeMode = AppThemeMode.LIGHT) {
                ReceiptSummarySheet(
                    parsedReceipt = before,
                    aiAvailable = false,
                    onDismissRequest = {},
                    onRetake = {},
                    onProceedToVerify = {},
                    onRepairWithAi = { error("AI must remain inactive") },
                )
            }
        }
        checkUnavailable()
    }

    @Test
    fun verificationExplainsUnavailableAiAndSkipsAutoStart() {
        val service = FakeAi(configured = false)
        showVerification(service, autoTrigger = true)
        checkUnavailable()
        assertEquals(0, service.calls)
    }

    @Test
    fun runningRepairIsCancellableAndTimeoutKeepsTheEditor() {
        val service = FakeAi()
        val model = showVerification(service)
        requestAnonymizedRepair()
        node(R.string.receipt_ai_repairing).assertIsDisplayed()
        tap(R.string.common_cancel)
        node(R.string.receipt_ai_cancelled).assertIsDisplayed()
        assertEquals(before.items, model.editorState.value.items)

        requestAnonymizedRepair()
        service.response.complete(Result.failure(ReceiptAiFailure(ReceiptAiFailure.Reason.TIMEOUT)))
        compose.waitUntil(5000) { model.aiFeedback.value == R.string.receipt_ai_timeout }
        node(R.string.receipt_ai_timeout).assertIsDisplayed()
        assertEquals(before.items, model.editorState.value.items)
    }

    @Test
    fun previewRequiresApprovalAndCanBeUndone() {
        val service = FakeAi()
        val model = showVerification(service)
        requestAnonymizedRepair()
        val proposed = listOf(ReceiptItem(id = "repair", name = "Suggested item", totalPriceKurus = 10000))
        service.response.complete(Result.success(AiCorrectionResult(items = proposed)))
        compose.waitUntil(5000) { model.aiPreviewResult.value != null }
        node(R.string.receipt_ai_preview_title).assertIsDisplayed()
        assertEquals(before.items, model.editorState.value.items)

        tap(R.string.receipt_ai_apply)
        assertEquals(proposed, model.editorState.value.items)
        tap(R.string.receipt_ai_undo)
        assertEquals(before.items, model.editorState.value.items)
    }

    @Test
    fun manualEditDuringRepairRejectsTheStaleSuggestion() {
        val service = FakeAi()
        val model = showVerification(service)
        requestAnonymizedRepair()
        val edited = before.items.single().copy(name = "Manually edited")
        compose.runOnIdle { model.updateItem(edited) }
        service.response.complete(Result.success(AiCorrectionResult(
            items = listOf(ReceiptItem(name = "Stale suggestion", totalPriceKurus = 10000)),
        )))
        compose.waitUntil(5000) { model.aiFeedback.value == R.string.receipt_ai_stale_proposal }
        assertNull(model.aiPreviewResult.value)
        assertEquals(listOf(edited), model.editorState.value.items)
    }

    @Test
    fun uncertainReceiptRequiresExplicitVerificationBeforeProceeding() {
        var confirmations = 0
        showVerification(
            service = FakeAi(configured = false),
            receipt = before.copy(detectedTotalKurus = null, requiresOcrReview = true),
            onConfirm = { confirmations++ },
        )
        tap(R.string.receipt_confirm_and_split)
        node(R.string.receipt_ocr_confirm_title).assertIsDisplayed()
        assertEquals(0, confirmations)
        tap(R.string.common_confirm)
        assertEquals(1, confirmations)
    }

    private fun requestAnonymizedRepair() {
        tap(R.string.receipt_repair_with_ai)
        node(R.string.receipt_ai_consent_body).assertIsDisplayed()
        tap(R.string.receipt_ai_consent_accept)
    }

    private fun showVerification(
        service: FakeAi,
        autoTrigger: Boolean = false,
        receipt: ParsedReceipt = before,
        onConfirm: () -> Unit = {},
    ): ReceiptVerificationViewModel {
        val temp = File.createTempFile("synthetic-receipt", ".jpg", app.cacheDir)
        val bitmap = Bitmap.createBitmap(64, 96, Bitmap.Config.ARGB_8888)
        temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        val model = ReceiptVerificationViewModel(app, SavedStateHandle(), service,
            object : CloudAiConsentManager(app) {
                override fun isConsented() = true
            },
        )
        compose.setContent {
            DenkTheme(themeMode = AppThemeMode.LIGHT) {
                ReceiptVerificationScreen(
                    sessionId = "test-session",
                    initialReceipt = receipt,
                    imageUriString = Uri.fromFile(temp).toString(),
                    autoTriggerAi = autoTrigger,
                    onBack = {},
                    onConfirmReceipt = { _, _ -> onConfirm() },
                    viewModel = model,
                )
            }
        }
        return model
    }

    private fun checkUnavailable() {
        node(R.string.receipt_repair_with_ai).assertIsNotEnabled()
        node(R.string.receipt_ai_unavailable).assertIsDisplayed()
    }

    private fun tap(id: Int) = node(id).performClick()
    private fun node(id: Int) = compose.onNodeWithText(app.getString(id))

    private class FakeAi(configured: Boolean = true) : ReceiptAiService {
        override val isConfigured = configured
        val response = CompletableDeferred<Result<AiCorrectionResult>>()
        var calls = 0
            private set

        override suspend fun repairReceipt(imageBytes: ByteArray?, rawOcrText: String): Result<AiCorrectionResult> {
            check(imageBytes != null && rawOcrText.isEmpty())
            calls++
            return response.await()
        }

        override suspend fun generateShortInsight(items: List<ReceiptItem>, totalKurus: Long, merchantName: String?) =
            error("The UI must not call the insight service")
    }
}
