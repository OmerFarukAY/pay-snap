package com.omerfarukay.paysnap.features.receipts.domain.receiptsplit

import com.omerfarukay.paysnap.features.receipts.domain.editor.ReceiptEditor
import com.omerfarukay.paysnap.features.receipts.domain.editor.ReceiptEditorState
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptHandoffPolicyTest {
    private val product = ReceiptItem(name = "Ürün", quantity = 3, totalPriceKurus = 78_299)
    private val discount = ReceiptItem(name = "İndirim", totalPriceKurus = -10_000)

    @Test fun signedDiscountAndQuantityKeepThePrintedNet() {
        assertTrue(ReceiptHandoffPolicy.hasValidNet(receipt(listOf(product, discount), 68_299)))
    }

    @Test fun printedMismatchBlocksHandoffRegardlessOfEngine() {
        assertFalse(ReceiptHandoffPolicy.hasValidNet(receipt(listOf(product, discount), 68_300)))
    }

    @Test fun missingPrintedTotalKeepsCalculatedNetForExplicitReview() {
        assertTrue(ReceiptHandoffPolicy.hasValidNet(receipt(listOf(product, discount), null)))
        assertFalse(ReceiptHandoffPolicy.hasValidNet(receipt(listOf(discount), null)))
    }

    @Test fun rejectsUnsafeGrossAndZeroNet() {
        val huge = product.copy(totalPriceKurus = Long.MAX_VALUE)
        assertFalse(ReceiptHandoffPolicy.hasValidNet(receipt(listOf(huge, product, discount), null)))
        assertFalse(ReceiptHandoffPolicy.hasValidNet(receipt(listOf(product, discount.copy(totalPriceKurus = -78_299)), 0)))
    }

    private fun receipt(items: List<ReceiptItem>, printed: Long?) =
        ReceiptEditor(ReceiptEditorState(items = items, detectedTotalKurus = printed)).toConfirmedReceipt()
}
