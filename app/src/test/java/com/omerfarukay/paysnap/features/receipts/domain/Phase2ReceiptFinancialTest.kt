package com.omerfarukay.paysnap.features.receipts.domain

import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.features.receipts.domain.editor.PriceInputValidator
import com.omerfarukay.paysnap.features.receipts.domain.model.ConfirmedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ConfirmedReceiptSplitAdapter
import com.omerfarukay.paysnap.features.receipts.presentation.scaleKurusToCurrencyMinor
import com.omerfarukay.paysnap.features.receipts.presentation.scaleSnapshotForCurrency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase2ReceiptFinancialTest {

    @Test
    fun formatKurus_preservesMinusSignForSubLiraNegativesAndAvoidsDoubleDot() {
        assertEquals("-0.50 ₺", ReceiptItem.formatKurus(-50L))
        assertEquals("-0.01 ₺", ReceiptItem.formatKurus(-1L))
        assertEquals("-12.05 ₺", ReceiptItem.formatKurus(-1205L))
        assertEquals("1,250.50 ₺", ReceiptItem.formatKurus(125050L))
    }

    @Test
    fun priceInputValidator_rejectsOcrLettersThreeDecimalsAndNegativeOfficialTotals() {
        assertFalse(PriceInputValidator.validate("15s").isValid)
        assertFalse(PriceInputValidator.validate("10o").isValid)
        assertFalse(PriceInputValidator.validate("12,500").isValid)
        assertFalse(PriceInputValidator.validate("--50").isValid)
        assertFalse(PriceInputValidator.validate("-50.00", allowNegative = false).isValid)

        val validDiscount = PriceInputValidator.validate("-15,50", allowNegative = true)
        assertTrue(validDiscount.isValid)
        assertEquals(-1550L, validDiscount.kurus)

        val validPositive = PriceInputValidator.validate("280.50", allowNegative = false)
        assertTrue(validPositive.isValid)
        assertEquals(28050L, validPositive.kurus)
    }

    @Test
    fun scaleSnapshotForCurrency_prevents100xInflationForZeroDecimalJpy() {
        val confirmed = ConfirmedReceipt(
            items = listOf(
                ReceiptItem(id = "i1", name = "Ramen", quantity = 1, totalPriceKurus = 500_00L),
                ReceiptItem(id = "d1", name = "Coupon", quantity = 1, totalPriceKurus = -50_00L),
            ),
            calculatedTotalKurus = 450_00L,
            detectedTotalKurus = 450_00L,
            isTotalMatched = true,
            merchantName = "Tokyo Ramen",
        )
        val rawSnapshot = ConfirmedReceiptSplitAdapter.adapt(confirmed)
        val jpySnapshot = scaleSnapshotForCurrency(rawSnapshot, Currency.jpyCurrency)

        assertEquals(500L, scaleKurusToCurrencyMinor(500_00L, Currency.jpyCurrency))
        assertEquals(500L, jpySnapshot.grossTotalKurus)
        assertEquals(50L, jpySnapshot.discountKurus)
        assertEquals(450L, jpySnapshot.totalKurus)
        assertEquals(450L, jpySnapshot.detectedTotalKurus)
        assertEquals(500L, jpySnapshot.lineItems.single().totalPriceKurus)
    }
}
