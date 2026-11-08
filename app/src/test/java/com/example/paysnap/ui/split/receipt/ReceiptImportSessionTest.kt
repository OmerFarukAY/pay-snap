package com.example.paysnap.ui.split.receipt

import com.example.paysnap.domain.calculator.*
import com.example.paysnap.domain.model.*
import com.example.paysnap.domain.people.*
import com.example.paysnap.domain.receiptsplit.*
import com.example.paysnap.ui.split.adjustments.BillAdjustmentUiState
import com.example.paysnap.ui.split.history.BillHistorySaveRequest
import com.example.paysnap.ui.split.items.ItemSplitUiState
import org.junit.Assert.*
import org.junit.Test

class ReceiptImportSessionTest {
    private val directory = PeopleManagementState(listOf(ManagedPerson(Person("a", "Ahmet")), ManagedPerson(Person("b", "Ayşe"))))

    @Test fun completeImportKeepsOrderIdentityQuantityAndLineTotals() {
        val update = ReceiptImportSession.empty().offer(ItemSplitUiState.empty(), delivery())
        assertTrue(update.applied)
        assertEquals(listOf("z", "a"), update.draft.items.map { it.id })
        assertEquals(listOf(3, 2), update.draft.items.map { it.quantity })
        assertEquals(listOf(100L, 200L), update.draft.items.map { it.totalPriceKurus })
        assertEquals(300L, update.draft.receiptInfo!!.totalKurus)
        assertTrue(update.draft.allocations.isEmpty())
        assertTrue(update.draft.selection.selectedPersonIds.isEmpty())
        assertEquals(BillAdjustmentUiState(), update.draft.adjustments)
        assertNull(update.draft.resultFor(directory))
    }

    @Test fun existingResultIsInvalidatedOnlyAfterExplicitConfirmation() {
        val original = manual()
        val offered = ReceiptImportSession.empty().offer(original, delivery())
        assertSame(original, offered.draft)
        assertFalse(offered.applied)
        val accepted = offered.session.confirm(offered.draft)
        assertTrue(accepted.applied)
        assertNull(accepted.draft.financialResultFor(directory))
        assertTrue(accepted.draft.allocations.isEmpty())
        assertTrue(accepted.draft.selection.selectedPersonIds.isEmpty())
    }

    @Test fun cancellingPreservesTheExactDraftAndSaveCalculationIdentity() {
        val original = manual()
        val key = BillHistorySaveRequest.items(original, directory)!!.calculation
        val offered = ReceiptImportSession.empty().offer(original, delivery())
        val cancelled = offered.session.cancel(offered.draft)
        assertSame(original, cancelled.draft)
        assertSame(key, BillHistorySaveRequest.items(cancelled.draft, directory)!!.calculation)
        assertEquals(ReceiptDeliveryOutcome.CANCELLED, cancelled.session.lastResult!!.outcome)
    }

    @Test fun emptyOrInconsistentPayloadFailsAtomicallyWithoutSuccess() {
        for (source in listOf(badSnapshot(emptyList(), 0), badSnapshot(listOf(SplitLineItem("x", "Ürün", 1)), 2))) {
            val original = manual()
            val update = ReceiptImportSession.empty().offer(original, ReceiptSplitDelivery("bad", source))
            assertSame(original, update.draft)
            assertFalse(update.applied)
            assertNotNull(update.session.error)
            assertEquals(ReceiptDeliveryOutcome.FAILED, update.session.lastResult!!.outcome)
        }
    }

    @Test fun duplicateProductIdsAndOverflowCannotProducePartialImports() {
        for (lines in listOf(listOf(SplitLineItem("x", "A", 1), SplitLineItem("x", "B", 1)),
            listOf(SplitLineItem("x", "A", Long.MAX_VALUE), SplitLineItem("y", "B", 1)))) {
            val original = manual()
            val update = ReceiptImportSession.empty().offer(original, ReceiptSplitDelivery("bad", badSnapshot(lines, 2)))
            assertSame(original, update.draft)
            assertNotNull(update.session.error)
            assertFalse(update.applied)
        }
    }

    @Test fun inconsistentWarningMetadataFailsInsteadOfClaimingCertainData() {
        val source = ReceiptSplitSnapshot(listOf(SplitLineItem("x", "A", 1)), 1, 5, false, emptyList(), emptyList(), null, null)
        val update = ReceiptImportSession.empty().offer(ItemSplitUiState.empty(), ReceiptSplitDelivery("bad", source))
        assertFalse(update.applied)
        assertNotNull(update.session.error)
    }

    @Test fun invalidDeliveryIdsShowFailureAndKeepTheCurrentDraft() {
        for (id in listOf("", " a", "a\n", "x".repeat(161))) {
            val original = manual()
            val update = ReceiptImportSession.empty().offer(original, delivery(id))
            assertSame(original, update.draft)
            assertNotNull(update.session.error)
            assertFalse(update.applied)
        }
    }

    @Test fun repeatedAppliedIdDoesNotOverwriteEditedProducts() {
        val first = ReceiptImportSession.empty().offer(ItemSplitUiState.empty(), delivery())
        val edited = first.draft.saveProduct("z", "Kullanıcı düzenlemesi", "0,99", "3")
        val replay = first.session.offer(edited, delivery())
        assertSame(edited, replay.draft)
        assertSame(first.session, replay.session)
        assertFalse(replay.applied)
    }

    @Test fun sameIdWithAnotherPayloadStillCannotReplaceTheFirstDelivery() {
        val first = ReceiptImportSession.empty().offer(ItemSplitUiState.empty(), delivery())
        val replay = first.session.offer(first.draft, ReceiptSplitDelivery("ticket", snapshot("other")))
        assertSame(first.draft, replay.draft)
        assertEquals("z", replay.draft.items.first().id)
    }

    @Test fun replayOfCancelledIdDoesNotPromptAgain() {
        val offered = ReceiptImportSession.empty().offer(manual(), delivery())
        val cancelled = offered.session.cancel(offered.draft)
        val replay = cancelled.session.offer(cancelled.draft, delivery())
        assertNull(replay.session.pendingId)
        assertSame(cancelled.draft, replay.draft)
        assertFalse(replay.applied)
    }

    @Test fun failedIdRequiresANewDeliveryRatherThanRepairingPayloadUnderTheSameId() {
        val failed = ReceiptImportSession.empty().offer(ItemSplitUiState.empty(), ReceiptSplitDelivery("ticket", badSnapshot(emptyList(), 0)))
        val replay = failed.session.offer(failed.draft, delivery())
        assertFalse(replay.applied)
        val next = failed.session.offer(failed.draft, delivery("new-ticket"))
        assertTrue(next.applied)
    }

    @Test fun equalContentWithDifferentDeliveryIdsCanStartSeparateReceipts() {
        val first = ReceiptImportSession.empty().offer(ItemSplitUiState.empty(), delivery("one"))
        val second = first.session.offer(first.draft, delivery("two"))
        val accepted = second.session.confirm(second.draft)
        assertTrue(accepted.applied)
        assertEquals("two", accepted.draft.receiptInfo!!.deliveryId)
        assertEquals(first.draft.items, accepted.draft.items)
        assertEquals(listOf("one", "two"), accepted.session.handledIds)
    }

    @Test fun newReceiptNeverInheritsPeopleAssignmentsOrAdjustments() {
        val original = allocated(ItemSplitUiState.fromReceipt(delivery("one"))).withAdjustments(BillAdjustmentUiState("0,10", "0,05")).calculate(directory)
        val offered = ReceiptImportSession.empty().offer(original, delivery("two"))
        val accepted = offered.session.confirm(original)
        assertTrue(accepted.draft.allocations.isEmpty())
        assertTrue(accepted.draft.selection.selectedPersonIds.isEmpty())
        assertEquals(BillAdjustmentUiState(), accepted.draft.adjustments)
        assertNull(accepted.draft.financialResultFor(directory))
    }

    @Test fun repeatedPendingIdKeepsTheOriginalPendingPayload() {
        val first = ReceiptImportSession.empty().offer(manual(), delivery())
        val repeat = first.session.offer(first.draft, ReceiptSplitDelivery("ticket", snapshot("different")))
        assertSame(first.session, repeat.session)
        assertEquals("z", repeat.session.pending!!.snapshot.lineItems.first().id)
    }

    @Test fun secondDeliveryCannotSilentlyReplaceAPendingConfirmation() {
        val first = ReceiptImportSession.empty().offer(manual(), delivery("one"))
        val second = first.session.offer(first.draft, delivery("two"))
        assertEquals("one", second.session.pendingId)
        assertEquals("two", second.session.lastResult!!.deliveryId)
        assertEquals(ReceiptDeliveryOutcome.FAILED, second.session.lastResult!!.outcome)
        assertSame(first.draft, second.draft)
    }

    @Test fun doubleConfirmationAppliesOnce() {
        val pending = ReceiptImportSession.empty().offer(manual(), delivery())
        val once = pending.session.confirm(pending.draft)
        val twice = once.session.confirm(once.draft)
        assertSame(once.draft, twice.draft)
        assertEquals(listOf("ticket"), twice.session.handledIds)
        assertFalse(twice.applied)
    }

    @Test fun emptyOpenEditorCanExplicitlyRequireConfirmation() {
        val empty = ItemSplitUiState.empty()
        val offered = ReceiptImportSession.empty().offer(empty, delivery(), requireConfirmation = true)
        assertFalse(offered.applied)
        assertSame(empty, offered.session.cancel(empty).draft)
    }

    @Test fun personOnlyAndAdjustmentOnlyDraftsAreProtected() {
        val empty = ItemSplitUiState.empty()
        for (original in listOf(empty.withSelection(empty.selection.withPeople(directory, listOf("a"))),
            empty.withAdjustments(BillAdjustmentUiState("1", "")))) {
            val offered = ReceiptImportSession.empty().offer(original, delivery())
            assertFalse(offered.applied)
            assertSame(original, offered.draft)
            assertNotNull(offered.session.pending)
        }
    }

    @Test fun confidenceAndTotalWarningsRemainAfterEditingAndDeletion() {
        val original = ItemSplitUiState.fromReceipt(delivery())
        val edited = original.saveProduct("z", "Düzeltilmiş ürün", "0,50", "2").removeProduct("z")
        assertSame(original.receiptInfo, edited.receiptInfo)
        assertEquals(listOf("z"), edited.receiptInfo!!.confidenceWarningItemIds)
        assertEquals(listOf(ReceiptTotalWarning.DETECTED_TOTAL_MISMATCH), edited.receiptInfo!!.totalWarnings)
        assertEquals(300L, edited.receiptInfo!!.totalKurus)
    }

    @Test fun importedDraftRestoresEditsAllocationsAndWarningsButNotCalculatedResult() {
        val calculated = allocated(ItemSplitUiState.fromReceipt(delivery())).calculate(directory)
        val restored = ItemSplitUiState.restoreDraft(calculated.saveDraft())
        assertEquals(calculated.items, restored.items)
        assertEquals(calculated.allocations, restored.allocations)
        assertEquals(calculated.receiptInfo!!.totalWarnings, restored.receiptInfo!!.totalWarnings)
        assertTrue(restored.receiptInfo!!.restoredDraft)
        assertNull(restored.financialResultFor(directory))
        assertEquals(300L, restored.calculate(directory).financialResultFor(directory)!!.totals.netKurus)
    }

    @Test fun metadataSurvivesDeletingAFlaggedSourceProduct() {
        val edited = ItemSplitUiState.fromReceipt(delivery()).removeProduct("z")
        val restored = ItemSplitUiState.restoreDraft(edited.saveDraft())
        assertEquals(listOf("a"), restored.items.map { it.id })
        assertEquals(listOf("z"), restored.receiptInfo!!.confidenceWarningItemIds)
        assertEquals(2, restored.receiptInfo!!.itemCount)
    }

    @Test fun sessionSaverContainsIdsOnlyNotPendingReceiptOrProductData() {
        val offered = ReceiptImportSession.empty().offer(manual(), delivery())
        val tokens = offered.session.saveDraft()
        assertFalse(tokens.contains("Çay"))
        assertFalse(tokens.contains("Mekan"))
        val restored = ReceiptImportSession.restoreDraft(tokens)
        assertEquals("ticket", restored.pendingId)
        assertNull(restored.pending)
    }

    @Test fun restoredPendingDeliveryCannotPretendToBeRecovered() {
        val old = manual()
        val offered = ReceiptImportSession.empty().offer(old, delivery())
        val restored = ReceiptImportSession.restoreDraft(offered.session.saveDraft())
        val confirm = restored.confirm(old)
        assertFalse(confirm.applied)
        assertSame(old, confirm.draft)
        assertNull(confirm.session.lastResult)
    }

    @Test fun redeliveryReattachesPendingPayloadWithoutOverwritingDraftUntilConfirmed() {
        val old = manual()
        val offered = ReceiptImportSession.empty().offer(old, delivery())
        val restored = ReceiptImportSession.restoreDraft(offered.session.saveDraft())
        val resent = restored.offer(old, delivery())
        assertFalse(resent.applied)
        assertSame(old, resent.draft)
        assertTrue(resent.session.confirm(old).applied)
    }

    @Test fun handledIdsRoundTripAndPreventReimportAfterRestoration() {
        val first = ReceiptImportSession.empty().offer(ItemSplitUiState.empty(), delivery())
        val restored = ReceiptImportSession.restoreDraft(first.session.saveDraft())
        val replay = restored.offer(first.draft, delivery())
        assertFalse(replay.applied)
        assertSame(first.draft, replay.draft)
        assertEquals(ReceiptDeliveryOutcome.APPLIED, restored.lastResult!!.outcome)
    }

    @Test fun corruptSavedImportSessionShowsAnErrorInsteadOfSuccess() {
        val restored = ReceiptImportSession.restoreDraft(listOf("bad"))
        assertNotNull(restored.error)
        assertNull(restored.lastResult)
    }

    @Test fun manualDraftKeepsTheExistingVersionTwoFormatAndCalculation() {
        val original = manual()
        assertEquals("2", original.saveDraft().first())
        val restored = ItemSplitUiState.restoreDraft(original.saveDraft())
        assertNull(restored.receiptInfo)
        assertEquals(original.items, restored.items)
        assertEquals(original.financialResultFor(directory)!!.totals, restored.calculate(directory).financialResultFor(directory)!!.totals)
    }

    @Test fun legacyVersionOneWithoutAdjustmentTokensStillRestores() {
        val tokens = manual().saveDraft().dropLast(2).toMutableList().also { it[0] = "1" }
        val restored = ItemSplitUiState.restoreDraft(tokens)
        assertNull(restored.problem)
        assertNull(restored.receiptInfo)
        assertEquals(BillAdjustmentUiState(), restored.adjustments)
    }

    @Test fun importedAndManualHistoryTitlesRemainDistinct() {
        val imported = allocated(ItemSplitUiState.fromReceipt(delivery())).calculate(directory)
        assertEquals("Fişten bölüştürme", BillHistorySaveRequest.items(imported, directory)!!.snapshot("r", 1).title)
        assertEquals("Ürün bazlı bölüştürme", BillHistorySaveRequest.items(manual(), directory)!!.snapshot("r", 1).title)
    }

    @Test fun zeroPriceReceiptIsStillImportable() {
        val source = ConfirmedReceiptSplitAdapter.adapt(ConfirmedReceipt(listOf(ReceiptItem("zero", "İkram", 2, 0)), null, 0, 0, true))
        assertEquals(0L, ItemSplitUiState.fromReceipt(ReceiptSplitDelivery("zero-ticket", source)).receiptInfo!!.totalKurus)
    }

    @Test fun partialImportedQuantitiesRemainUnassignedUntilFullyDistributed() {
        val imported = ItemSplitUiState.fromReceipt(delivery())
        val selected = imported.withSelection(imported.selection.withPeople(directory, listOf("a", "b")))
        val partial = selected.assign(directory, "z", ItemAllocation.Whole("a"))
            .assign(directory, "a", ItemAllocation.Quantities(mapOf("b" to 1)))
        assertEquals(listOf("a"), partial.preview(directory)!!.unassignedItems.map { it.id })
        assertNotNull(partial.validation(directory))
        assertNull(partial.calculate(directory).financialResultFor(directory))
        val complete = partial.assign(directory, "a", ItemAllocation.Quantities(mapOf("a" to 1, "b" to 1))).calculate(directory)
        assertEquals(300L, complete.financialResultFor(directory)!!.totals.netKurus)
        assertEquals(imported.receiptInfo!!.totalWarnings, complete.receiptInfo!!.totalWarnings)
    }

    private fun snapshot(firstId: String = "z") = ConfirmedReceiptSplitAdapter.adapt(ConfirmedReceipt(
        listOf(ReceiptItem(firstId, "Çay", 3, 100, true), ReceiptItem("a", "Kahve", 2, 200)), "Mekan", 300, 400, false))
    private fun delivery(id: String = "ticket") = ReceiptSplitDelivery(id, snapshot())
    private fun badSnapshot(lines: List<SplitLineItem>, total: Long) =
        ReceiptSplitSnapshot(lines, total, total, true, emptyList(), emptyList(), null, null)
    private fun allocated(draft: ItemSplitUiState): ItemSplitUiState {
        var next = draft.withSelection(draft.selection.withPeople(directory, listOf("a", "b")))
        for (item in next.items) next = next.assign(directory, item.id, ItemAllocation.Shared(listOf("a", "b")))
        return next
    }
    private fun manual() = ItemSplitUiState.empty().let { it.withSelection(it.selection.withPeople(directory, listOf("a", "b"))) }
        .saveProduct("manual", "Manuel", "10", "1").assign(directory, "manual", ItemAllocation.Shared(listOf("a", "b"))).calculate(directory)
}
