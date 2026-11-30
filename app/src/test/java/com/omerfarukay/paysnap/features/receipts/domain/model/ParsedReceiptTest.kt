package com.omerfarukay.paysnap.features.receipts.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParsedReceiptTest {

    @Test
    fun receiptItem_computesUnitPriceCorrectly() {
        val item = ReceiptItem(
            name = "Lahmacun",
            quantity = 3,
            totalPriceKurus = 42000L // 420.00 TL
        )

        assertEquals(14000L, item.unitPriceKurus) // 140.00 TL
    }

    @Test
    fun parsedReceipt_calculatesTotalAndMatchesCorrectly() {
        val item1 = ReceiptItem(name = "Pizza", quantity = 1, totalPriceKurus = 28000L)
        val item2 = ReceiptItem(name = "Kola", quantity = 2, totalPriceKurus = 10000L)

        val receiptMatched = ParsedReceipt(
            merchantName = "Test Restoran",
            items = listOf(item1, item2),
            detectedTotalKurus = 38000L // 380.00 TL
        )

        assertEquals(38000L, receiptMatched.calculatedTotalKurus)
        assertTrue(receiptMatched.isTotalMatched)

        val receiptMismatched = receiptMatched.copy(detectedTotalKurus = 35000L)
        assertFalse(receiptMismatched.isTotalMatched)

        val receiptNullDetected = receiptMatched.copy(detectedTotalKurus = null)
        assertFalse(receiptNullDetected.isTotalMatched)
    }
}

