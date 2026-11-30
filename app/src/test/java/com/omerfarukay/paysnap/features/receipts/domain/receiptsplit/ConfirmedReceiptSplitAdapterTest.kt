package com.omerfarukay.paysnap.features.receipts.domain.receiptsplit

import com.omerfarukay.paysnap.features.receipts.domain.calculator.BillAdjustment
import com.omerfarukay.paysnap.features.receipts.domain.calculator.BillAdjustmentCalculator
import com.omerfarukay.paysnap.features.receipts.domain.calculator.DiscountPolicy
import com.omerfarukay.paysnap.features.receipts.domain.calculator.ItemAssignmentCalculator
import com.omerfarukay.paysnap.features.receipts.domain.calculator.ItemAssignmentState
import com.omerfarukay.paysnap.features.receipts.domain.calculator.SplitLineItem
import com.omerfarukay.paysnap.features.receipts.domain.calculator.SplitParticipant
import com.omerfarukay.paysnap.features.receipts.domain.model.ConfirmedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import org.junit.Assert.*
import org.junit.Test

class ConfirmedReceiptSplitAdapterTest {
    @Test fun singleProductKeepsAllNumericAndTextFields() {
        val snapshot = adapt(listOf(item("ürün", "ÇİĞ KÖFTE – ıhlamur", 12345, 7)))
        assertEquals(listOf(SplitLineItem("ürün", "ÇİĞ KÖFTE – ıhlamur", 12345, 7)), snapshot.lineItems)
        assertEquals(12345L, snapshot.totalKurus)
    }

    @Test fun multipleProductsKeepSourceOrderAndCaseSensitiveIdentity() {
        val snapshot = adapt(listOf(item("z", "Çay", 10), item("A", "Çay", 20), item("a", "Çay", 30)))
        assertEquals(listOf("z", "A", "a"), snapshot.lineItems.map { it.id })
        assertEquals(listOf(10L, 20L, 30L), snapshot.lineItems.map { it.totalPriceKurus })
        assertEquals(60L, snapshot.totalKurus)
    }

    @Test fun threeUnitsAndOneHundredKurusStayOneHundredKurus() {
        val snapshot = adapt(listOf(item(price = 100, quantity = 3)))
        assertEquals(3, snapshot.lineItems.single().quantity)
        assertEquals(100L, snapshot.lineItems.single().totalPriceKurus)
        assertEquals(100L, snapshot.totalKurus)
    }

    @Test fun zeroPriceIsAValidProduct() {
        val snapshot = adapt(listOf(item(price = 0)))
        assertEquals(0L, snapshot.totalKurus)
        assertEquals(0L, snapshot.toUnassignedState().totalKurus)
    }

    @Test fun zeroAndPositiveProductsRemainSeparate() {
        val snapshot = adapt(listOf(item("free", price = 0), item("paid", price = 1)))
        assertEquals(2, snapshot.lineItems.size)
        assertEquals(1L, snapshot.totalKurus)
    }

    @Test fun longMaximumAndLargestPositiveQuantityArePreserved() {
        val snapshot = adapt(listOf(item(price = Long.MAX_VALUE, quantity = Int.MAX_VALUE)))
        assertEquals(Long.MAX_VALUE, snapshot.totalKurus)
        assertEquals(Int.MAX_VALUE, snapshot.lineItems.single().quantity)
        assertEquals(Long.MAX_VALUE, snapshot.toUnassignedState().unassignedTotalKurus)
    }

    @Test fun exactLongMaximumAcrossMultipleLinesIsAccepted() {
        assertEquals(Long.MAX_VALUE, adapt(listOf(item("a", price = Long.MAX_VALUE - 1), item("b", price = 1))).totalKurus)
    }

    @Test fun overflowIsRejectedBeforeReturningAnySnapshot() {
        val receipt = receipt(listOf(item("a", price = Long.MAX_VALUE), item("b", price = 1)), calculated = Long.MIN_VALUE)
        assertThrows(ArithmeticException::class.java) { ConfirmedReceiptSplitAdapter.adapt(receipt) }
    }

    @Test fun emptyProductListIsRejectedEvenWithAnOfficialTotal() {
        assertThrows(IllegalArgumentException::class.java) {
            ConfirmedReceiptSplitAdapter.adapt(receipt(emptyList(), calculated = 0, detected = 100))
        }
    }

    @Test fun blankIdsAreRejected() {
        for (id in listOf("", " ", "\t")) assertInvalid(item(id = id))
    }

    @Test fun untrimmedAndControlCharacterIdsAreRejectedRatherThanRewritten() {
        for (id in listOf(" a", "a ", "a\nb", "a\u0000b")) assertInvalid(item(id = id))
    }

    @Test fun duplicateIdsAreRejectedInsteadOfReplacingAProduct() {
        assertThrows(IllegalArgumentException::class.java) { adapt(listOf(item("same"), item("same", price = 200))) }
    }

    @Test fun blankNamesAreRejected() {
        for (name in listOf("", " ", "\t")) assertInvalid(item(name = name))
    }

    @Test fun untrimmedAndControlCharacterNamesAreRejectedRatherThanRepaired() {
        for (name in listOf(" Çay", "Çay ", "Çay\nSüt", "Çay\u0000Süt")) assertInvalid(item(name = name))
    }

    @Test fun manualUiNameLengthBoundaryIsKept() {
        assertEquals("ç".repeat(160), adapt(listOf(item(name = "ç".repeat(160)))).lineItems.single().name)
        assertInvalid(item(name = "ç".repeat(161)))
    }

    @Test fun zeroAndNegativeQuantitiesAreRejected() {
        for (quantity in listOf(0, -1, Int.MIN_VALUE)) assertInvalid(item(quantity = quantity))
    }

    @Test fun negativeLinePricesAreRejected() {
        for (price in listOf(-1L, Long.MIN_VALUE)) assertInvalid(item(price = price))
    }

    @Test fun calculatedTotalInconsistencyIsStructuralNotAnOfficialTotalWarning() {
        assertThrows(IllegalArgumentException::class.java) {
            ConfirmedReceiptSplitAdapter.adapt(receipt(listOf(item(price = 100)), calculated = 101, detected = 101, matched = true))
        }
    }

    @Test fun negativeCalculatedTotalCannotDescribeValidProducts() {
        assertThrows(IllegalArgumentException::class.java) {
            ConfirmedReceiptSplitAdapter.adapt(receipt(listOf(item(price = 0)), calculated = -1))
        }
    }

    @Test fun laterSourceListReplacementAdditionAndClearCannotChangeTheSnapshot() {
        val source = mutableListOf(item("first", price = 100, warning = true), item("second", price = 200))
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(receipt(source, calculated = 300))
        source[0] = item("replacement", price = 999)
        source.add(item("third", price = 500))
        source.clear()
        assertEquals(listOf("first", "second"), snapshot.lineItems.map { it.id })
        assertEquals(listOf(100L, 200L), snapshot.lineItems.map { it.totalPriceKurus })
        assertEquals(listOf("first"), snapshot.confidenceWarningItemIds)
        assertEquals(300L, snapshot.totalKurus)
    }

    @Test fun exposedProductListCannotBeMutatedThroughJavaOrMutableCasts() {
        val snapshot = adapt(listOf(item("a"), item("b")))
        val mutable = snapshot.lineItems as MutableList<SplitLineItem>
        assertThrows(UnsupportedOperationException::class.java) { mutable.add(SplitLineItem("c", "Yeni", 1)) }
        assertThrows(UnsupportedOperationException::class.java) { mutable[0] = SplitLineItem("c", "Yeni", 1) }
        assertThrows(UnsupportedOperationException::class.java) { mutable.clear() }
        val iterator = mutable.listIterator()
        iterator.next()
        assertThrows(UnsupportedOperationException::class.java) { iterator.remove() }
        assertEquals(listOf("a", "b"), snapshot.lineItems.map { it.id })
    }

    @Test fun warningCollectionsCannotBeMutated() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(receipt(listOf(item(warning = true)), detected = null))
        assertThrows(UnsupportedOperationException::class.java) { (snapshot.totalWarnings as MutableList<*>).clear() }
        assertThrows(UnsupportedOperationException::class.java) { (snapshot.confidenceWarningItemIds as MutableList<*>).clear() }
        assertEquals(listOf("i"), snapshot.confidenceWarningItemIds)
        assertEquals(listOf(ReceiptTotalWarning.MISSING_DETECTED_TOTAL), snapshot.totalWarnings)
    }

    @Test fun matchedOfficialTotalHasNoTotalWarning() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(receipt(listOf(item()), detected = 100, matched = true))
        assertTrue(snapshot.totalWarnings.isEmpty())
        assertTrue(snapshot.sourceIsTotalMatched)
    }

    @Test fun missingOfficialTotalIsPreservedAsAWarning() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(receipt(listOf(item()), detected = null))
        assertNull(snapshot.detectedTotalKurus)
        assertEquals(listOf(ReceiptTotalWarning.MISSING_DETECTED_TOTAL), snapshot.totalWarnings)
        assertEquals(100L, snapshot.totalKurus)
    }

    @Test fun differentOfficialTotalDoesNotReplaceTheProductTotal() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(receipt(listOf(item()), detected = 99))
        assertEquals(99L, snapshot.detectedTotalKurus)
        assertEquals(100L, snapshot.totalKurus)
        assertEquals(listOf(ReceiptTotalWarning.DETECTED_TOTAL_MISMATCH), snapshot.totalWarnings)
    }

    @Test fun largerOfficialTotalIsAlsoOnlyAWarning() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(receipt(listOf(item()), detected = 101))
        assertEquals(listOf(ReceiptTotalWarning.DETECTED_TOTAL_MISMATCH), snapshot.totalWarnings)
        assertEquals(100L, snapshot.totalKurus)
    }

    @Test fun extremeOfficialTotalCannotOverflowADifferenceCalculation() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(receipt(listOf(item(price = Long.MAX_VALUE)),
            calculated = Long.MAX_VALUE, detected = Long.MIN_VALUE))
        assertEquals(Long.MIN_VALUE, snapshot.detectedTotalKurus)
        assertEquals(Long.MAX_VALUE, snapshot.totalKurus)
        assertEquals(listOf(ReceiptTotalWarning.DETECTED_TOTAL_MISMATCH), snapshot.totalWarnings)
    }

    @Test fun inconsistentTrueMatchFlagIsRetainedAndFlagged() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(receipt(listOf(item()), detected = 101, matched = true))
        assertTrue(snapshot.sourceIsTotalMatched)
        assertEquals(listOf(ReceiptTotalWarning.DETECTED_TOTAL_MISMATCH, ReceiptTotalWarning.INCONSISTENT_MATCH_FLAG), snapshot.totalWarnings)
    }

    @Test fun missingTotalWithTrueMatchFlagIsNotPresentedAsCertain() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(receipt(listOf(item()), detected = null, matched = true))
        assertEquals(listOf(ReceiptTotalWarning.MISSING_DETECTED_TOTAL, ReceiptTotalWarning.INCONSISTENT_MATCH_FLAG), snapshot.totalWarnings)
    }

    @Test fun inconsistentFalseMatchFlagIsNotSilentlyChanged() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(receipt(listOf(item()), detected = 100, matched = false))
        assertFalse(snapshot.sourceIsTotalMatched)
        assertEquals(listOf(ReceiptTotalWarning.INCONSISTENT_MATCH_FLAG), snapshot.totalWarnings)
    }

    @Test fun confidenceFlagsRemainOrderedEvenWhenTotalsMatch() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(receipt(listOf(item("z", warning = true), item("a"), item("b", warning = true)),
            calculated = 300, detected = 300, matched = true))
        assertEquals(listOf("z", "b"), snapshot.confidenceWarningItemIds)
        assertTrue(snapshot.totalWarnings.isEmpty())
        assertTrue(snapshot.sourceIsTotalMatched)
    }

    @Test fun receiptTextMetadataIsKeptWithoutGeneratingNewFields() {
        val source = receipt(listOf(item())).copy(merchantName = "Mekan İ", aiInsightNote = "A'nın mevcut notu")
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(source)
        assertEquals(source.merchantName, snapshot.merchantName)
        assertEquals(source.aiInsightNote, snapshot.aiInsightNote)
    }

    @Test fun initialEngineStateHasNoPeopleOrAssignments() {
        val snapshot = adapt(listOf(item(quantity = 3)))
        val initial = snapshot.toUnassignedState()
        assertTrue(initial.participants.isEmpty())
        assertTrue(initial.assignments.isEmpty())
        assertTrue(initial.allocations.isEmpty())
        assertEquals(100L, initial.unassignedTotalKurus)
        assertEquals(0L, initial.assignedTotalKurus)
        assertEquals(listOf("i"), initial.unassignedItems.map { it.id })
    }

    @Test fun existingEngineCanAssignLaterWithoutChangingTheImportOrApplyingHiddenAdjustments() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(receipt(listOf(item(quantity = 3)), detected = 999))
        val selected = ItemAssignmentState(listOf(SplitParticipant("person")), snapshot.lineItems)
        val allocated = ItemAssignmentCalculator.assign(selected, "i", "person")
        val summary = BillAdjustmentCalculator.calculate(allocated)
        assertEquals(100L, summary.totals.grossKurus)
        assertEquals(100L, summary.totals.netKurus)
        assertEquals(0L, summary.totals.discountKurus)
        assertEquals(0L, summary.totals.tipKurus)
        assertTrue(snapshot.toUnassignedState().allocations.isEmpty())
    }

    @Test fun repeatedAdaptationProducesTheSameOrderedValuesWithoutChangingTheSource() {
        val source = receipt(listOf(item("b", warning = true), item("a")), calculated = 200, detected = 250)
        val first = ConfirmedReceiptSplitAdapter.adapt(source)
        val second = ConfirmedReceiptSplitAdapter.adapt(source)
        assertEquals(first.lineItems, second.lineItems)
        assertEquals(first.totalKurus, second.totalKurus)
        assertEquals(first.totalWarnings, second.totalWarnings)
        assertEquals(first.confidenceWarningItemIds, second.confidenceWarningItemIds)
        assertEquals(listOf("b", "a"), source.items.map { it.id })
        assertEquals(250L, source.detectedTotalKurus)
    }

    @Test fun migrosDiscountedReceiptPartitionsPositiveItemsAndDiscountCleanly() {
        val migros = ConfirmedReceipt(
            items = listOf(
                item("1", "CALVE IKILI SET", price = 14995L, quantity = 1),
                item("2", "DUDOMI KORILI NOODLE", price = 8450L, quantity = 1),
                item("3", "% 30 % INDIRIM", price = -2535L, quantity = 1),
                item("4", "MIGROS PLASTIK POSET", price = 100L, quantity = 1),
                item("5", "PARLIAMENT MIDNIGHT", price = 12500L, quantity = 1)
            ),
            merchantName = "MIGROS",
            calculatedTotalKurus = 33510L,
            detectedTotalKurus = 33510L,
            isTotalMatched = true
        )
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(migros)
        assertEquals(listOf("1", "2", "4", "5"), snapshot.lineItems.map { it.id })
        assertEquals(36045L, snapshot.grossTotalKurus)
        assertEquals(2535L, snapshot.discountKurus)
        assertEquals("% 30 % INDIRIM", snapshot.discountLabel)
        assertEquals(33510L, snapshot.totalKurus)
        assertEquals(36045L, snapshot.toUnassignedState().totalKurus)
        assertTrue(snapshot.totalWarnings.isEmpty())
        assertTrue(snapshot.confidenceWarningItemIds.isEmpty())

        val selected = ItemAssignmentState(listOf(SplitParticipant("person")), snapshot.lineItems)
        var assigned = selected
        for (line in snapshot.lineItems) {
            assigned = ItemAssignmentCalculator.assign(assigned, line.id, "person")
        }
        val summary = BillAdjustmentCalculator.calculate(
            assigned,
            DiscountPolicy(BillAdjustment.Fixed("ui-discount", snapshot.discountKurus))
        )
        assertEquals(36045L, summary.totals.grossKurus)
        assertEquals(2535L, summary.totals.discountKurus)
        assertEquals(33510L, summary.totals.netKurus)
    }

    @Test fun multipleDiscountLinesAreSummedAndLabelsJoined() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(
            receipt(
                items = listOf(
                    item("a", "Kahve", price = 5000L),
                    item("d1", "% 10 İndirim", price = -500L),
                    item("b", "Pasta", price = 5000L),
                    item("d2", "Kupon", price = -1000L)
                ),
                calculated = 8500L,
                detected = 8500L,
                matched = true
            )
        )
        assertEquals(listOf("a", "b"), snapshot.lineItems.map { it.id })
        assertEquals(10000L, snapshot.grossTotalKurus)
        assertEquals(1500L, snapshot.discountKurus)
        assertEquals("% 10 İndirim, Kupon", snapshot.discountLabel)
        assertEquals(8500L, snapshot.totalKurus)
        assertTrue(snapshot.totalWarnings.isEmpty())
    }

    @Test fun fullHundredPercentDiscountProducesZeroNetTotal() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(
            receipt(
                items = listOf(item("a", "Kahve", price = 1000L), item("d", "Tam İndirim", price = -1000L)),
                calculated = 0L,
                detected = 0L,
                matched = true
            )
        )
        assertEquals(1000L, snapshot.grossTotalKurus)
        assertEquals(1000L, snapshot.discountKurus)
        assertEquals(0L, snapshot.totalKurus)
        assertTrue(snapshot.totalWarnings.isEmpty())
    }

    @Test fun discountExceedingGrossProductTotalIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ConfirmedReceiptSplitAdapter.adapt(
                receipt(listOf(item("a", price = 100L), item("d", "İndirim", price = -101L)), calculated = -1L)
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            ConfirmedReceiptSplitAdapter.adapt(
                receipt(listOf(item("a", price = 100L), item("d", "İndirim", price = Long.MIN_VALUE)), calculated = 0L)
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            ConfirmedReceiptSplitAdapter.adapt(
                receipt(
                    listOf(
                        item("a", price = 1000L),
                        item("d1", "İndirim 1", price = Long.MIN_VALUE + 1L),
                        item("d2", "İndirim 2", price = -2000L)
                    ),
                    calculated = 0L
                )
            )
        }
    }

    @Test fun negativeOnlyReceiptsAreRejectedWithIllegalArgumentException() {
        assertThrows(IllegalArgumentException::class.java) {
            ConfirmedReceiptSplitAdapter.adapt(
                receipt(listOf(item("d1", "İndirim 1", price = -50L), item("d2", "İndirim 2", price = -50L)), calculated = -100L)
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            ConfirmedReceiptSplitAdapter.adapt(
                receipt(listOf(item("d", "İndirim", price = Long.MIN_VALUE)), calculated = Long.MIN_VALUE)
            )
        }
    }

    @Test fun discountLineMetadataIsValidatedAndConfidenceWarningDoesNotLeakIntoLineItemIds() {
        assertThrows(IllegalArgumentException::class.java) {
            ConfirmedReceiptSplitAdapter.adapt(
                receipt(listOf(item("dup", price = 500L), item("dup", "İndirim", price = -100L)), calculated = 400L)
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            ConfirmedReceiptSplitAdapter.adapt(
                receipt(listOf(item("a", price = 500L), item(" ", "İndirim", price = -100L)), calculated = 400L)
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            ConfirmedReceiptSplitAdapter.adapt(
                receipt(listOf(item("a", price = 500L), item("d", " İndirim", price = -100L)), calculated = 400L)
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            ConfirmedReceiptSplitAdapter.adapt(
                receipt(listOf(item("a", price = 500L), item("d", "ç".repeat(161), price = -100L)), calculated = 400L)
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            ConfirmedReceiptSplitAdapter.adapt(
                receipt(listOf(item("a", price = 500L), item("d", "İndirim", price = -100L, quantity = 0)), calculated = 400L)
            )
        }

        val flaggedDiscount = ConfirmedReceiptSplitAdapter.adapt(
            receipt(
                listOf(item("a", price = 500L, warning = true), item("d", "İndirim", price = -100L, warning = true)),
                calculated = 400L,
                detected = 400L,
                matched = true
            )
        )
        assertEquals(listOf("a"), flaggedDiscount.confidenceWarningItemIds)
        assertEquals(400L, flaggedDiscount.totalKurus)
    }

    @Test fun detectedTotalWarningComparesAgainstNetTotalNotGrossTotal() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(
            receipt(
                items = listOf(item("a", price = 1000L), item("d", "İndirim", price = -200L)),
                calculated = 800L,
                detected = 1000L,
                matched = false
            )
        )
        assertEquals(1000L, snapshot.grossTotalKurus)
        assertEquals(200L, snapshot.discountKurus)
        assertEquals(800L, snapshot.totalKurus)
        assertEquals(listOf(ReceiptTotalWarning.DETECTED_TOTAL_MISMATCH), snapshot.totalWarnings)
    }

    private fun item(id: String = "i", name: String = "Ürün", price: Long = 100,
                     quantity: Int = 1, warning: Boolean = false) = ReceiptItem(id, name, quantity, price, warning)

    private fun receipt(items: List<ReceiptItem>, calculated: Long = 100,
                        detected: Long? = null, matched: Boolean = false) =
        ConfirmedReceipt(items, null, calculated, detected, matched)

    private fun adapt(items: List<ReceiptItem>): ReceiptSplitSnapshot =
        ConfirmedReceiptSplitAdapter.adapt(receipt(items, items.fold(0L) { total, item -> Math.addExact(total, item.totalPriceKurus) }))

    private fun assertInvalid(item: ReceiptItem) {
        assertThrows(IllegalArgumentException::class.java) {
            ConfirmedReceiptSplitAdapter.adapt(receipt(listOf(item), calculated = item.totalPriceKurus))
        }
    }
}
