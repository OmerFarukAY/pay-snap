package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptPreviewField
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptPreviewReview
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptPreviewReviewTest {
    private val product = ReceiptItem(id = "line", name = "Çay", totalPriceKurus = 78_299L)
    private val discount = ReceiptItem(id = "discount", name = "İndirim", totalPriceKurus = -10_000L)
    private val review = ReceiptPreviewReview(
        rowFields = mapOf(product.id to setOf(ReceiptPreviewField.ASSUMED_QUANTITY, ReceiptPreviewField.PRICE)),
        summaryFields = setOf(ReceiptPreviewField.TOTAL, ReceiptPreviewField.DISCOUNT),
    )

    @Test fun requiresBothRowAndSummaryReviewBeforeHandoff() {
        val lines = listOf(product, discount)
        assertFalse(review.canConfirm(lines, 68_299L, emptySet(), true))
        assertFalse(review.canConfirm(lines, 68_299L, setOf(product.id), false))
        assertTrue(review.canConfirm(lines, 68_299L, setOf(product.id), true))
    }

    @Test fun cannotAcknowledgeAwayMismatchOrOverflow() {
        val lines = listOf(product, discount)
        assertFalse(review.canConfirm(lines, 68_300L, setOf(product.id), true))
        val overflowing = listOf(product.copy(totalPriceKurus = Long.MAX_VALUE), discount.copy(totalPriceKurus = 1L))
        assertFalse(review.canConfirm(overflowing, Long.MAX_VALUE, setOf(product.id), true))
    }

    @Test fun absenceStaysUnknownAndNoFinancialNumberCanBeInferred() {
        val lines = listOf(product)
        assertFalse(review.canConfirm(lines, null, setOf(product.id), false))
        assertTrue(review.canConfirm(lines, null, setOf(product.id), true))
        assertFalse(review.canConfirm(emptyList(), null, emptySet(), true))
        assertFalse(review.canConfirm(listOf(discount), null, emptySet(), true))
    }

    @Test fun addedUnreviewedWarningIsNotCoveredByAnOlderReview() {
        val corrected = ReceiptItem(id = "new", name = "Ürün", totalPriceKurus = 1L, confidenceWarning = true)
        assertFalse(review.canConfirm(listOf(corrected), 1L, setOf(product.id), true))
        assertTrue(review.canConfirm(listOf(corrected), 1L, setOf(corrected.id), true))
    }
}
