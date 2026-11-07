package com.example.paysnap.ui.split.adjustments

import com.example.paysnap.domain.calculator.*
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.split.items.ItemSplitUiState
import com.example.paysnap.ui.split.SplitSelectionMode
import org.junit.Assert.*
import org.junit.Test

class ItemSplitAdjustmentsTest {
    private val people = PeopleManagementState(listOf(ManagedPerson(Person("a", "Ahmet")), ManagedPerson(Person("b", "Ayşe"))),
        listOf(PersonGroup("g", "Grup", listOf("b", "a"))))
    private fun source(price: String = "100") = ItemSplitUiState.empty().let {
        it.withSelection(it.selection.withPeople(people, listOf("a", "b")))
    }.saveProduct("i", "Ürün", price, "1").assign(people, "i", ItemAllocation.Shared(listOf("a", "b")))
    private fun summary(discount: String = "", tip: String = "", price: String = "100") =
        requireNotNull(source(price).withAdjustments(BillAdjustmentUiState(discount, tip)).calculate(people).financialResultFor(people))

    @Test fun emptyInputsKeepOriginalResult() {
        val result = summary()
        assertEquals(10000L, result.totals.netKurus)
        assertEquals(listOf(5000L, 5000L), result.personShares.map { it.amounts.netKurus })
    }
    @Test fun discountOnlyMatchesRealEngine() { assertEngine("10", "") }
    @Test fun tipOnlyMatchesRealEngine() { assertEngine("", "10") }
    @Test fun discountAndTipMatchRealEngine() { assertEngine("10", "5") }
    @Test fun unequalProductSharesGetProportionalAdjustments() {
        val state = source().assign(people, "i", ItemAllocation.Whole("a"))
            .saveProduct("j", "Diğer", "200", "1").assign(people, "j", ItemAllocation.Whole("b"))
            .withAdjustments(BillAdjustmentUiState("30", "27")).calculate(people)
        val result = state.financialResultFor(people)!!
        assertEquals(listOf(1000L, 2000L), result.personShares.map { it.amounts.discountKurus })
        assertEquals(listOf(900L, 1800L), result.personShares.map { it.amounts.tipKurus })
        assertConserved(result)
    }
    @Test fun indivisibleKurusKeepDomainLargestRemainderOrder() {
        val result = summary("0,01", "0,01", "0,03")
        assertEquals(listOf(1L, 0L), result.personShares.map { it.amounts.discountKurus })
        assertEquals(listOf(1L, 0L), result.personShares.map { it.amounts.tipKurus })
        assertConserved(result)
    }
    @Test fun zeroPriceAssignedProductIsValidWithZeroAdjustments() {
        assertEquals(0L, summary("0", "0", "0").totals.netKurus)
    }
    @Test fun positiveTipOnZeroBaseIsRejected() {
        val state = source("0").withAdjustments(BillAdjustmentUiState(tipInput = "0,01"))
        assertTrue(state.validation(people)!!.contains("sıfırken"))
        assertNull(state.calculate(people).financialResultFor(people))
    }
    @Test fun fullDiscountAndPositiveFixedTipAreRejectedByAfterDiscountPolicy() {
        val state = source().withAdjustments(BillAdjustmentUiState("100", "1"))
        assertNull(state.calculate(people).financialResultFor(people))
        assertNotNull(state.calculate(people).problem)
    }
    @Test fun fullDiscountWithoutTipProducesZeroPayment() {
        assertEquals(0L, summary("100").totals.netKurus)
    }
    @Test fun discountAboveGrossIsNotClamped() {
        val state = source().withAdjustments(BillAdjustmentUiState("100,01"))
        assertEquals("İndirim ürünler ara toplamını aşamaz.", state.validation(people))
        assertNull(state.calculate(people).resultFor(people))
    }
    @Test fun negativeAndMalformedInputsAreRejected() {
        listOf("-1", "1.23", "2,345", "abc", " ", "\n").forEach { invalid ->
            for (input in listOf(BillAdjustmentUiState(invalid, ""), BillAdjustmentUiState("", invalid))) {
                val state = source().withAdjustments(input)
                assertNotNull(invalid, state.validation(people))
                assertNull(state.calculate(people).financialResultFor(people))
            }
        }
    }
    @Test fun tooLargeInputAndPayableOverflowAreRejected() {
        assertNotNull(source().withAdjustments(BillAdjustmentUiState(tipInput = "92.233.720.368.547.758,08")).validation(people))
        val state = source("92.233.720.368.547.758,07").withAdjustments(BillAdjustmentUiState(tipInput = "0,01"))
        assertTrue(state.validation(people)!!.contains("sınırını"))
        assertNull(state.calculate(people).financialResultFor(people))
    }
    @Test fun longMaxWithDiscountHeadroomRemainsExact() {
        val result = summary("0,01", "0,01", "92.233.720.368.547.758,07")
        assertEquals(Long.MAX_VALUE, result.totals.netKurus)
        assertConserved(result)
    }
    @Test fun incompleteQuantityCannotBecomeFinalEvenWhenFree() {
        val state = source("0").saveProduct("i", "Ürün", "0", "2")
            .assign(people, "i", ItemAllocation.Quantities(mapOf("a" to 1)))
        assertNull(state.calculate(people).financialResultFor(people))
        assertThrows(IllegalArgumentException::class.java) { BillAdjustmentUiState().calculate(state.preview(people)!!) }
    }
    @Test fun unassignedProductCannotBeHiddenByDiscount() {
        val state = source().clearAssignment("i").withAdjustments(BillAdjustmentUiState("100"))
        assertNull(state.calculate(people).financialResultFor(people))
    }
    @Test fun typingOrRemovingAdjustmentInvalidatesOldResult() {
        val state = source().withAdjustments(BillAdjustmentUiState("10", "5")).calculate(people)
        assertNull(state.withAdjustments(BillAdjustmentUiState("11", "5")).financialResultFor(people))
        val cleared = state.withAdjustments(BillAdjustmentUiState()).calculate(people)
        assertEquals(10000L, cleared.financialResultFor(people)!!.totals.netKurus)
    }
    @Test fun productEditAndParticipantChangeInvalidateFinancialResult() {
        val state = source().calculate(people)
        assertNull(state.saveProduct("i", "Ürün", "90", "1").financialResultFor(people))
        val changed = state.withSelection(state.selection.withPeople(people, listOf("b")))
        assertNull(changed.financialResultFor(people))
        assertNull(changed.calculate(people).financialResultFor(people))
    }
    @Test fun externalNamesAndPassiveStatusInvalidateFinancialResult() {
        val state = source().calculate(people)
        val renamed = PeopleManagementState(listOf(ManagedPerson(Person("a", "Yeni isim")), people.people[1]))
        assertNull(state.financialResultFor(renamed))
        val inactive = PeopleManagementState(people.people.map { if (it.person.id == "a") it.copy(isActive = false) else it })
        assertNull(state.financialResultFor(inactive))
    }
    @Test fun groupReorderInvalidatesAndPreservesRemainderPolicy() {
        val state = source("0,03").let { it.withSelection(it.selection.withMode(SplitSelectionMode.GROUP).withGroup(people, "g")) }
            .withAdjustments(BillAdjustmentUiState("0,01")).calculate(people)
        assertEquals(listOf("b", "a"), state.financialResultFor(people)!!.personShares.map { it.participant.id })
        val changed = PeopleManagementState(people.people, listOf(PersonGroup("g", "Grup", listOf("a", "b"))))
        assertNull(state.financialResultFor(changed))
    }
    @Test fun recalculationAlwaysUsesOriginalProductsNotPreviousNet() {
        var state = source().withAdjustments(BillAdjustmentUiState("10", "5"))
        repeat(5) { state = state.calculate(people); assertEquals(9500L, state.financialResultFor(people)!!.totals.netKurus) }
        assertEquals(10000L, state.items.single().totalPriceKurus)
    }
    @Test fun restorePreservesAdjustmentDraftButNeverFinancialResult() {
        val state = source().withAdjustments(BillAdjustmentUiState("10", "5")).calculate(people)
        val restored = ItemSplitUiState.restoreDraft(state.saveDraft())
        assertEquals(state.adjustments, restored.adjustments)
        assertNull(restored.financialResultFor(people))
        assertEquals(9500L, restored.calculate(people).financialResultFor(people)!!.totals.netKurus)
    }
    @Test fun stage73SavedDraftRemainsReadable() {
        val tokens = source().saveDraft().dropLast(2).toMutableList().apply { this[0] = "1" }
        val restored = ItemSplitUiState.restoreDraft(tokens)
        assertEquals(BillAdjustmentUiState(), restored.adjustments)
        assertEquals(10000L, restored.calculate(people).financialResultFor(people)!!.totals.netKurus)
    }
    @Test fun failedRecalculationDoesNotKeepPreviousFinancialResult() {
        val state = source().calculate(people).withAdjustments(BillAdjustmentUiState("101")).calculate(people)
        assertNull(state.financialResultFor(people))
        assertNotNull(state.problem)
    }
    private fun assertEngine(discount: String, tip: String) {
        val original = source().preview(people)!!
        val expected = BillAdjustmentCalculator.calculate(original,
            DiscountPolicy(BillAdjustment.Fixed("expected-discount", if (discount.isEmpty()) 0 else com.example.paysnap.ui.split.TurkishMoney.parse(discount))),
            TipPolicy(BillAdjustment.Fixed("expected-tip", if (tip.isEmpty()) 0 else com.example.paysnap.ui.split.TurkishMoney.parse(tip))))
        val actual = summary(discount, tip)
        assertEquals(expected.personShares, actual.personShares)
        assertEquals(expected.totals, actual.totals)
        assertConserved(actual)
    }
    private fun assertConserved(summary: FinancialSplitSummary) {
        assertEquals(summary.totals.netKurus, summary.personShares.fold(0L) { total, share -> Math.addExact(total, share.amounts.netKurus) })
        assertTrue(summary.personShares.all { it.amounts.netKurus >= 0 })
    }
}
