package com.example.paysnap.ui.split.history

import com.example.paysnap.data.local.room.persistence.headerEntity
import com.example.paysnap.data.local.room.persistence.itemEntities
import com.example.paysnap.data.local.room.persistence.participantEntities
import com.example.paysnap.data.local.room.persistence.restoreBillHistory
import com.example.paysnap.data.local.room.persistence.shareEntities
import com.example.paysnap.domain.calculator.BillAdjustment
import com.example.paysnap.domain.calculator.DiscountPolicy
import com.example.paysnap.domain.calculator.ItemAllocation
import com.example.paysnap.domain.history.HistoryAmounts
import com.example.paysnap.domain.model.ConfirmedReceipt
import com.example.paysnap.domain.model.ReceiptItem
import com.example.paysnap.domain.people.ManagedPerson
import com.example.paysnap.domain.people.Person
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.domain.receiptsplit.ConfirmedReceiptSplitAdapter
import com.example.paysnap.ui.split.items.ItemSplitUiState
import com.example.paysnap.ui.split.receipt.ReceiptImportSession
import com.example.paysnap.ui.split.receipt.ReceiptSplitDelivery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptDiscountHistoryIntegrationTest {
    private val directory = PeopleManagementState(
        listOf(
            ManagedPerson(Person("a", "Ahmet")),
            ManagedPerson(Person("b", "Ayşe"))
        )
    )

    private fun migrosConfirmedReceipt() = ConfirmedReceipt(
        items = listOf(
            ReceiptItem("1", "CALVE IKILI SET", 1, 14995L),
            ReceiptItem("2", "DUDOMI KORILI NOODLE", 1, 8450L),
            ReceiptItem("3", "% 30 % INDIRIM", 1, -2535L),
            ReceiptItem("4", "MIGROS PLASTIK POSET", 1, 100L),
            ReceiptItem("5", "PARLIAMENT MIDNIGHT", 1, 12500L)
        ),
        merchantName = "MIGROS",
        calculatedTotalKurus = 33510L,
        detectedTotalKurus = 33510L,
        isTotalMatched = true
    )

    @Test
    fun migrosReceiptEndToEndCalculateHistoryAndRoomMappingPreservesAmounts() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(migrosConfirmedReceipt())
        val offered = ReceiptImportSession.empty().offer(
            ItemSplitUiState.empty(),
            ReceiptSplitDelivery("migros-e2e", snapshot)
        )
        assertTrue(offered.applied)

        var draft = offered.draft.withSelection(offered.draft.selection.withPeople(directory, listOf("a", "b")))
        draft = draft
            .assign(directory, "1", ItemAllocation.Shared(listOf("a", "b")))
            .assign(directory, "2", ItemAllocation.Whole("a"))
            .assign(directory, "4", ItemAllocation.Whole("b"))
            .assign(directory, "5", ItemAllocation.Whole("b"))
            .calculate(directory)

        val summary = draft.financialResultFor(directory)!!
        assertEquals(36045L, summary.totals.grossKurus)
        assertEquals(2535L, summary.totals.discountKurus)
        assertEquals(0L, summary.totals.tipKurus)
        assertEquals(33510L, summary.totals.netKurus)
        assertEquals(33510L, summary.personShares.sumOf { it.amounts.netKurus })

        val saveRequest = BillHistorySaveRequest.items(draft, directory)!!
        val record = saveRequest.snapshot("migros-bill-1", 1_700_000_000_000L)
        assertEquals("Fişten bölüştürme", record.title)
        assertEquals(HistoryAmounts(36045L, 2535L, 0L, 33510L), record.totals)
        assertEquals(DiscountPolicy(BillAdjustment.Fixed("ui-discount", 2535L)), record.discountPolicy)
        assertEquals(36045L, record.items.sumOf { it.lineTotalKurus })

        val restored = restoreBillHistory(
            record.headerEntity(),
            record.participantEntities(),
            record.itemEntities(),
            record.shareEntities()
        )
        assertEquals(record.totals, restored.totals)
        assertEquals(record.discountPolicy, restored.discountPolicy)
        assertEquals(record.participants, restored.participants)
        assertEquals(record.items.map { it.id }, restored.items.map { it.id })
    }

    @Test
    fun deletingImportedItemsBelowPrepopulatedDiscountReportsClearValidationError() {
        val snapshot = ConfirmedReceiptSplitAdapter.adapt(migrosConfirmedReceipt())
        val imported = ItemSplitUiState.fromReceipt(ReceiptSplitDelivery("migros-del", snapshot))
            .withSelection(ItemSplitUiState.empty().selection.withPeople(directory, listOf("a")))
        // Delete high-value items leaving only MIGROS PLASTIK POSET (100 kurus < 2535 kurus discount)
        val reduced = imported
            .removeProduct("1")
            .removeProduct("2")
            .removeProduct("5")
            .assign(directory, "4", ItemAllocation.Whole("a"))

        assertEquals("İndirim ürünler ara toplamını aşamaz.", reduced.validation(directory))
        assertNull(reduced.calculate(directory).financialResultFor(directory))
    }
}
