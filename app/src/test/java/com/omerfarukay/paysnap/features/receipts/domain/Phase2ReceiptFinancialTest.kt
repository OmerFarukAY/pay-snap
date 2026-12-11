package com.omerfarukay.paysnap.features.receipts.domain

import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.features.receipts.domain.calculator.BillAdjustment
import com.omerfarukay.paysnap.features.receipts.domain.calculator.BillAdjustmentCalculator
import com.omerfarukay.paysnap.features.receipts.domain.calculator.DiscountPolicy
import com.omerfarukay.paysnap.features.receipts.domain.calculator.ItemAllocation
import com.omerfarukay.paysnap.features.receipts.domain.calculator.ItemAssignmentState
import com.omerfarukay.paysnap.features.receipts.domain.calculator.SplitParticipant
import com.omerfarukay.paysnap.features.receipts.domain.calculator.TipPolicy
import com.omerfarukay.paysnap.features.receipts.domain.editor.PriceInputValidator
import com.omerfarukay.paysnap.features.receipts.domain.model.ConfirmedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ConfirmedReceiptSplitAdapter
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.parseReceiptTipMinor
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.scaleKurusToCurrencyMinor
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.scaleSnapshotForCurrency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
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
        assertEquals(500L, jpySnapshot.grossMinor)
        assertEquals(50L, jpySnapshot.discountMinor)
        assertEquals(450L, jpySnapshot.totalMinor)
        assertEquals(450L, jpySnapshot.detectedTotalMinor)
        assertEquals(500L, jpySnapshot.lineItems.single().totalPriceKurus)
    }

    @Test
    fun scaleSnapshotForCurrency_preservesFreeLineAndDetectedTotal() {
        val raw = snapshot(
            ReceiptItem(id = "paid", name = "Ramen", quantity = 3, totalPriceKurus = 100L),
            ReceiptItem(id = "free", name = "Water", quantity = 1, totalPriceKurus = 0L),
            calculated = 100L,
            detected = 100L,
        )

        val scaled = scaleSnapshotForCurrency(raw, Currency.jpyCurrency)

        assertEquals(listOf(1L, 0L), scaled.lineItems.map { it.totalPriceKurus })
        assertEquals(3, scaled.lineItems.first().quantity)
        assertEquals(1L, scaled.grossMinor)
        assertEquals(1L, scaled.totalMinor)
        assertEquals(1L, scaled.detectedTotalMinor)
    }

    @Test
    fun scaleKurusToCurrencyMinor_rejectsInexactValuesWithoutWrappingAtLongLimit() {
        val largestAlignedValue = Long.MAX_VALUE - Long.MAX_VALUE % 100L
        assertEquals(largestAlignedValue / 100L, scaleKurusToCurrencyMinor(largestAlignedValue, Currency.jpyCurrency))
        assertThrows(ArithmeticException::class.java) {
            scaleKurusToCurrencyMinor(Long.MAX_VALUE, Currency.jpyCurrency)
        }
        assertThrows(ArithmeticException::class.java) {
            scaleKurusToCurrencyMinor(137L, Currency.jpyCurrency)
        }
    }

    @Test
    fun scaleSnapshotForCurrency_rejectsInexactLineOrDetectedTotalEvenWhenNetIsExact() {
        val fractionalLines = snapshot(
            ReceiptItem(id = "a", name = "Food", quantity = 1, totalPriceKurus = 149L),
            ReceiptItem(id = "b", name = "Water", quantity = 1, totalPriceKurus = 51L),
            calculated = 200L,
            detected = 200L,
        )
        val fractionalDetected = snapshot(
            ReceiptItem(id = "a", name = "Food", quantity = 1, totalPriceKurus = 200L),
            calculated = 200L,
            detected = 199L,
        )

        for (raw in listOf(fractionalLines, fractionalDetected)) {
            assertThrows(ArithmeticException::class.java) { scaleSnapshotForCurrency(raw, Currency.jpyCurrency) }
        }
    }

    @Test
    fun scaleSnapshotForCurrency_detectsAggregateOverflowWithIndividuallyValidLines() {
        val lineAmount = Long.MAX_VALUE / 20L + 1L
        val raw = snapshot(
            ReceiptItem(id = "a", name = "Food", quantity = 1, totalPriceKurus = lineAmount),
            ReceiptItem(id = "b", name = "Water", quantity = 1, totalPriceKurus = lineAmount),
            calculated = lineAmount * 2,
            detected = null,
        )

        assertEquals(lineAmount * 10L, scaleKurusToCurrencyMinor(lineAmount, Currency.fromCode("KWD")))
        assertThrows(ArithmeticException::class.java) { scaleSnapshotForCurrency(raw, Currency.fromCode("KWD")) }
    }

    @Test
    fun scaleSnapshotForCurrency_keepsNominalAmountsAcrossTwoDecimalSelections() {
        val raw = snapshot(
            ReceiptItem(id = "a", name = "Food", quantity = 3, totalPriceKurus = 100L),
            ReceiptItem(id = "d", name = "Coupon", quantity = 1, totalPriceKurus = -20L),
            calculated = 80L,
            detected = 90L,
        )

        for (currency in listOf(Currency.tryCurrency, Currency.usdCurrency, Currency.eurCurrency)) {
            val scaled = scaleSnapshotForCurrency(raw, currency)
            assertEquals(currency.code, scaled.currency.code)
            assertEquals(3, scaled.lineItems.single().quantity)
            assertEquals(100L, scaled.lineItems.single().totalPriceKurus)
            assertEquals(20L, scaled.discountMinor)
            assertEquals(80L, scaled.totalMinor)
            assertEquals(90L, scaled.detectedTotalMinor)
            assertEquals(Long.MAX_VALUE, scaleKurusToCurrencyMinor(Long.MAX_VALUE, currency))
        }
    }

    @Test
    fun scaleSnapshotForCurrency_preservesDiscountAndSharesWithThreeDecimalCurrency() {
        val raw = snapshot(
            ReceiptItem(id = "a", name = "Food", quantity = 3, totalPriceKurus = 100L),
            ReceiptItem(id = "b", name = "Water", quantity = 1, totalPriceKurus = 0L),
            ReceiptItem(id = "d", name = "Coupon", quantity = 1, totalPriceKurus = -20L),
            calculated = 80L,
            detected = null,
        )
        val currency = Currency.fromCode("KWD")
        assertEquals(3, currency.minorUnitDigits)
        val scaled = scaleSnapshotForCurrency(raw, currency)
        val assignments = ItemAssignmentState(
            participants = listOf(SplitParticipant("u1"), SplitParticipant("u2"), SplitParticipant("u3")),
            lineItems = scaled.lineItems,
            allocations = mapOf(
                "a" to ItemAllocation.Shared(listOf("u1", "u2", "u3")),
                "b" to ItemAllocation.Whole("u1"),
            ),
        )
        val tip = checkNotNull(parseReceiptTipMinor("0.051", currency))
        val summary = BillAdjustmentCalculator.calculate(
            state = assignments,
            discount = DiscountPolicy(adjustment = BillAdjustment.Fixed("discount", scaled.discountMinor)),
            tip = TipPolicy(adjustment = BillAdjustment.Fixed("tip", tip)),
        )

        assertEquals(listOf(1000L, 0L), scaled.lineItems.map { it.totalPriceKurus })
        assertEquals(3, scaled.lineItems.first().quantity)
        assertNull(scaled.detectedTotalMinor)
        assertEquals(1000L, summary.totals.grossKurus)
        assertEquals(200L, summary.totals.discountKurus)
        assertEquals(scaled.totalMinor, summary.totals.afterDiscountKurus)
        assertEquals(51L, summary.totals.tipKurus)
        assertEquals(851L, summary.totals.netKurus)
        assertEquals(851L, summary.personShares.sumOf { it.amounts.netKurus })
    }

    @Test
    fun scaleSnapshotForCurrency_rejectsInexactDiscountAndKeepsSupportedJPYSelection() {
        val raw = snapshot(
            ReceiptItem(id = "a", name = "Food", quantity = 1, totalPriceKurus = 200L),
            ReceiptItem(id = "d", name = "Coupon", quantity = 1, totalPriceKurus = -150L),
            calculated = 50L,
            detected = null,
        )

        assertEquals(50L, scaleSnapshotForCurrency(raw, Currency.tryCurrency).totalMinor)
        assertThrows(ArithmeticException::class.java) { scaleSnapshotForCurrency(raw, Currency.jpyCurrency) }
        assertEquals(50L, scaleSnapshotForCurrency(raw, Currency.eurCurrency).totalMinor)
    }

    @Test
    fun scaleKurusToCurrencyMinor_checksTheThreeDecimalLongLimit() {
        val currency = Currency.fromCode("KWD")
        val largestRepresentableInput = Long.MAX_VALUE / 10L

        assertEquals(largestRepresentableInput * 10L, scaleKurusToCurrencyMinor(largestRepresentableInput, currency))
        assertThrows(ArithmeticException::class.java) {
            scaleKurusToCurrencyMinor(largestRepresentableInput + 1L, currency)
        }
    }

    @Test
    fun parseReceiptTipMinor_rejectsTruncationAndOverflowAfterCurrencySelection() {
        assertEquals(0L, parseReceiptTipMinor("", Currency.jpyCurrency))
        assertEquals(12L, parseReceiptTipMinor("12,00", Currency.jpyCurrency))
        assertEquals(1234L, parseReceiptTipMinor("12,34", Currency.eurCurrency))
        assertNull(parseReceiptTipMinor("12,34", Currency.jpyCurrency))
        assertNull(parseReceiptTipMinor("12.345", Currency.eurCurrency))
        assertNull(parseReceiptTipMinor("12..00", Currency.eurCurrency))
        assertNull(parseReceiptTipMinor("-0.01", Currency.eurCurrency))
        assertNull(parseReceiptTipMinor("92233720368547758.08", Currency.eurCurrency))
    }

    private fun snapshot(vararg items: ReceiptItem, calculated: Long, detected: Long?) =
        ConfirmedReceiptSplitAdapter.adapt(
            ConfirmedReceipt(
                items = items.toList(),
                calculatedTotalKurus = calculated,
                detectedTotalKurus = detected,
                isTotalMatched = detected == calculated,
                merchantName = "Market",
            ),
        )
}
