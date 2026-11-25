package com.example.paysnap.ui.split.receipt

import androidx.lifecycle.SavedStateHandle
import com.example.paysnap.domain.model.ConfirmedReceipt
import com.example.paysnap.domain.model.ReceiptItem
import org.junit.Assert.*
import org.junit.Test

class ReceiptHandoffViewModelTest {
    @Test fun finalEditedItemsAreCopiedWithOrderQuantityAndLongLineTotals() {
        val source = arrayListOf(ReceiptItem("z", "Düzeltilmiş", 3, 100, true), ReceiptItem("a", "Diğer", 2, Long.MAX_VALUE - 100))
        val model = ReceiptHandoffViewModel(SavedStateHandle())
        assertTrue(model.confirm("event", receipt(source, Long.MAX_VALUE)))
        val snapshot = model.state.value.pending!!.snapshot
        source.clear()
        assertEquals(listOf("z", "a"), snapshot.lineItems.map { it.id })
        assertEquals(listOf(3, 2), snapshot.lineItems.map { it.quantity })
        assertEquals(listOf(100L, Long.MAX_VALUE - 100), snapshot.lineItems.map { it.totalPriceKurus })
        assertEquals(Long.MAX_VALUE, snapshot.totalKurus)
        assertEquals(listOf("z"), snapshot.confidenceWarningItemIds)
    }

    @Test fun repeatedCallbackKeepsTheSameImmutableDelivery() {
        val model = model(); model.confirm("event", receipt())
        val first = model.state.value.pending
        assertTrue(model.confirm("event", receipt(listOf(ReceiptItem("other", "Other", 1, 100)))))
        assertSame(first, model.state.value.pending)
    }

    @Test fun twoRealConfirmationsWithIdenticalContentsHaveDifferentIds() {
        val model = model(); model.confirm("one", receipt())
        val first = model.state.value.pending!!
        model.handled(ReceiptDeliveryResult(first.deliveryId, ReceiptDeliveryOutcome.APPLIED))
        assertTrue(model.confirm("two", receipt()))
        assertNotEquals(first.deliveryId, model.state.value.pending!!.deliveryId)
    }

    @Test fun onlyMatchingAcknowledgementCanClearPending() {
        val model = model(); model.confirm("one", receipt())
        val first = model.state.value.pending
        ReceiptDeliveryOutcome.entries.forEach { model.handled(ReceiptDeliveryResult("stale", it)); assertSame(first, model.state.value.pending) }
    }

    @Test fun appliedAndCancelledAreFinalAndRepeatedCallbackDoesNotReimport() {
        for (outcome in listOf(ReceiptDeliveryOutcome.APPLIED, ReceiptDeliveryOutcome.CANCELLED)) {
            val model = model(); model.confirm("one", receipt())
            val result = ReceiptDeliveryResult(model.state.value.pending!!.deliveryId, outcome)
            model.handled(result); model.handled(result)
            assertNull(model.state.value.pending)
            assertFalse(model.confirm("one", receipt()))
            assertFalse(model.retry())
        }
    }

    @Test fun failedImportHasExplicitRetryWithFreshIdAndSameSnapshot() {
        val model = model(); model.confirm("one", receipt())
        val first = model.state.value.pending!!
        model.handled(ReceiptDeliveryResult(first.deliveryId, ReceiptDeliveryOutcome.FAILED))
        assertTrue(model.state.value.canRetry); assertNotNull(model.state.value.notice)
        assertFalse(model.confirm("one", receipt()))
        assertTrue(model.retry())
        val retried = model.state.value.pending!!
        assertNotEquals(first.deliveryId, retried.deliveryId); assertSame(first.snapshot, retried.snapshot)
        model.handled(ReceiptDeliveryResult(first.deliveryId, ReceiptDeliveryOutcome.APPLIED))
        assertSame(retried, model.state.value.pending)
    }

    @Test fun anotherConfirmationCannotOverwriteAnInFlightReceipt() {
        val model = model(); model.confirm("one", receipt())
        val pending = model.state.value.pending
        assertFalse(model.confirm("two", receipt()))
        assertSame(pending, model.state.value.pending); assertNotNull(model.state.value.notice)
    }

    @Test fun invalidReceiptIsVisibleAndCanBeCorrectedAndConfirmedAgain() {
        val model = model()
        assertFalse(model.confirm("one", receipt(emptyList(), 0)))
        assertNull(model.state.value.pending); assertNotNull(model.state.value.notice)
        model.dismissNotice(); assertNull(model.state.value.notice)
        assertTrue(model.confirm("one", receipt()))
    }

    @Test fun overflowCannotCreatePendingOrLeakExceptionDetails() {
        val model = model()
        assertFalse(model.confirm("one", receipt(listOf(ReceiptItem("a", "A", 1, Long.MAX_VALUE), ReceiptItem("b", "B", 1, 1)), Long.MIN_VALUE)))
        assertNull(model.state.value.pending)
        assertEquals("Fiş aktarılamadı. Ürün bilgilerini kontrol edip yeniden onayla.", model.state.value.notice)
    }

    @Test fun mismatchAndMissingDetectedTotalsRemainWarnings() {
        for (detected in listOf(null, 200L)) {
            val model = model(); model.confirm("one", receipt().copy(detectedTotalKurus = detected, isTotalMatched = false))
            assertTrue(model.state.value.pending!!.snapshot.totalWarnings.isNotEmpty())
            assertEquals(detected, model.state.value.pending!!.snapshot.detectedTotalKurus)
        }
    }

    @Test fun savedStateContainsOnlySmallStringsAndNoPayload() {
        val saved = SavedStateHandle(); val model = ReceiptHandoffViewModel(saved)
        model.confirm("event", receipt())
        assertEquals(2, saved.keys().size)
        saved.keys().forEach { assertTrue(saved.get<Any>(it) is String) }
        assertFalse(saved.keys().map { saved.get<String>(it) }.toString().contains("Ürün"))
    }

    @Test fun recreatedOwnerNeverPretendsToHaveLostPayload() {
        val saved = SavedStateHandle(); val model = ReceiptHandoffViewModel(saved)
        model.confirm("event", receipt())
        val restored = ReceiptHandoffViewModel(SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) }))
        assertNull(restored.state.value.pending); assertNotNull(restored.state.value.notice)
        assertFalse(restored.retry()); assertFalse(restored.confirm("event", receipt()))
        assertTrue(restored.confirm("new-event", receipt()))
    }

    @Test fun retryPayloadIsAlsoLostHonestlyAfterOwnerReconstruction() {
        val saved = SavedStateHandle(); val model = ReceiptHandoffViewModel(saved)
        model.confirm("event", receipt())
        model.handled(ReceiptDeliveryResult(model.state.value.pending!!.deliveryId, ReceiptDeliveryOutcome.FAILED))
        val restored = ReceiptHandoffViewModel(SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) }))
        assertNull(restored.state.value.pending); assertFalse(restored.retry())
    }

    @Test fun migrosDiscountedReceiptConfirmsCleanlyWithDiscountMetadata() {
        val model = model()
        val migros = ConfirmedReceipt(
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
        assertTrue(model.confirm("migros-event", migros))
        assertNull(model.state.value.notice)
        val snapshot = model.state.value.pending!!.snapshot
        assertEquals(listOf("1", "2", "4", "5"), snapshot.lineItems.map { it.id })
        assertEquals(36045L, snapshot.grossTotalKurus)
        assertEquals(2535L, snapshot.discountKurus)
        assertEquals("% 30 % INDIRIM", snapshot.discountLabel)
        assertEquals(33510L, snapshot.totalKurus)
        assertTrue(snapshot.totalWarnings.isEmpty())
    }

    @Test fun negativeOnlyAndDiscountExceedingGrossFailHandoffAndAllowCorrectedRetry() {
        val model = model()
        assertFalse(model.confirm("neg", receipt(listOf(ReceiptItem("d", "İndirim", 1, -100L)), -100L)))
        assertNull(model.state.value.pending)
        assertEquals("Fiş aktarılamadı. Ürün bilgilerini kontrol edip yeniden onayla.", model.state.value.notice)

        model.dismissNotice()
        assertFalse(
            model.confirm(
                "excess",
                receipt(listOf(ReceiptItem("p", "Ürün", 1, 100L), ReceiptItem("d", "İndirim", 1, -150L)), -50L)
            )
        )
        assertNull(model.state.value.pending)
        assertEquals("Fiş aktarılamadı. Ürün bilgilerini kontrol edip yeniden onayla.", model.state.value.notice)

        assertTrue(
            model.confirm(
                "fixed",
                receipt(listOf(ReceiptItem("p", "Ürün", 1, 100L), ReceiptItem("d", "İndirim", 1, -50L)), 50L)
            )
        )
        assertNull(model.state.value.notice)
        assertEquals(50L, model.state.value.pending!!.snapshot.totalKurus)
    }

    private fun model() = ReceiptHandoffViewModel(SavedStateHandle())
    private fun receipt(items: List<ReceiptItem> = listOf(ReceiptItem("r1", "Ürün", 3, 100)), total: Long = 100) =
        ConfirmedReceipt(items, "Mekan", total, total, true)
}
