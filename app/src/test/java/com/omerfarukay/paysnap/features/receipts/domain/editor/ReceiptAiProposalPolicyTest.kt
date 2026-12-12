package com.omerfarukay.paysnap.features.receipts.domain.editor

import com.omerfarukay.paysnap.features.receipts.domain.ai.model.AiCorrectionResult
import com.omerfarukay.paysnap.features.receipts.domain.editor.ReceiptAiProposalPolicy.Decision
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import org.junit.Assert.assertEquals
import org.junit.Test

class ReceiptAiProposalPolicyTest {
    @Test fun identicalReceiptWithRegeneratedIdsDoesNotPretendToBeACorrection() {
        val current = ReceiptEditorState(items = listOf(item("KAHVE", 100)), detectedTotalKurus = 100)
        val proposal = AiCorrectionResult(items = listOf(item("KAHVE", 100)), aiDetectedTotalKurus = 100)
        assertEquals(Decision.NO_CHANGE, ReceiptAiProposalPolicy.evaluate(current, proposal))
    }

    @Test fun conflictingGeminiTotalCannotReplaceAnAlreadyBalancedReceipt() {
        val current = ReceiptEditorState(items = listOf(item("KAHVE", 100)), detectedTotalKurus = 100)
        val proposal = AiCorrectionResult(items = listOf(item("KAHVE", 110)), aiDetectedTotalKurus = 110)
        assertEquals(Decision.UNSAFE, ReceiptAiProposalPolicy.evaluate(current, proposal))
    }

    @Test fun aProposalThatClosesTheKnownGapCanBeReviewed() {
        val current = ReceiptEditorState(items = listOf(item("KAHVE", 90)), detectedTotalKurus = 100)
        val proposal = AiCorrectionResult(items = listOf(item("KAHVE", 100)), aiDetectedTotalKurus = 100)
        assertEquals(Decision.SHOW_PREVIEW, ReceiptAiProposalPolicy.evaluate(current, proposal))
    }

    @Test fun missingOcrTotalDoesNotMakeAnInconsistentAiTotalTrustworthy() {
        val proposal = AiCorrectionResult(items = listOf(item("KAHVE", 90)), aiDetectedTotalKurus = 100)
        assertEquals(Decision.UNSAFE, ReceiptAiProposalPolicy.evaluate(ReceiptEditorState(), proposal))
    }

    @Test fun droppedFreeItemsAreNotSilentlyLost() {
        val current = ReceiptEditorState(items = listOf(item("KAHVE", 100), item("POŞET", 0)))
        val proposal = AiCorrectionResult(items = listOf(item("KAHVE", 100)), aiDetectedTotalKurus = 100)
        assertEquals(Decision.UNSAFE, ReceiptAiProposalPolicy.evaluate(current, proposal))
    }

    @Test fun sumOverflowAndNegativeNetAreUnsafe() {
        val current = ReceiptEditorState()
        val overflow = AiCorrectionResult(items = listOf(item("KAHVE", Long.MAX_VALUE), item("SU", 1)))
        val negative = AiCorrectionResult(items = listOf(item("İNDİRİM", -100)))
        assertEquals(Decision.UNSAFE, ReceiptAiProposalPolicy.evaluate(current, overflow))
        assertEquals(Decision.UNSAFE, ReceiptAiProposalPolicy.evaluate(current, negative))
    }

    @Test fun compensatingPriceAndDiscountChangesCannotDisguiseKnownDiscount() {
        val current = ReceiptEditorState(
            items = listOf(item("Tea", 1500), item("Discount", -300)),
            detectedTotalKurus = 1200,
        )
        val proposal = AiCorrectionResult(
            items = listOf(item("Tea", 1800), item("Discount", -600)),
            aiDetectedTotalKurus = 1200,
        )
        assertEquals(Decision.UNSAFE, ReceiptAiProposalPolicy.evaluate(current, proposal))
    }

    private fun item(name: String, price: Long) = ReceiptItem(name = name, quantity = 1, totalPriceKurus = price)
}
