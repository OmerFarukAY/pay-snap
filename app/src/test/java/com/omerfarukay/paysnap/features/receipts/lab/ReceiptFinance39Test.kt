package com.omerfarukay.paysnap.features.receipts.lab

import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import org.junit.Assert.*
import org.junit.Test

class ReceiptFinance39Test {
    @Test fun literalCentsAndOverflow() {
        assertEquals(-10000L,cents("−100,00 TL"))
        assertEquals(78299L,cents("*782,99 ₺"))
        assertEquals(Long.MAX_VALUE,cents("92233720368547758,07"))
        assertNull(cents("92233720368547758,08"))
        assertNull(cents("78?99"))
        assertFalse(trySafeTotal(EvidenceDraft(listOf(item(Long.MAX_VALUE),item(1)),null,true)))
    }

    @Test fun realReferenceAndEqualPricedDistinctItems() {
        val draft=EvidenceDraft(listOf(item(78299),item(-10000,true)),68299L,true)
        assertTrue(trySafeTotal(draft))
        val net=draft.items.sumOf { it.item.totalPriceKurus }
        assertEquals(68299L,net)
        assertEquals(listOf(34150L,34149L),listOf(net/2+net%2,net/2))
        val equal=EvidenceDraft(listOf(item(399),item(399)),798L,true)
        assertTrue(trySafeTotal(equal))
        assertEquals(2L,equal.items.map { it.item.id }.distinct().size.toLong())
    }

    private fun item(amount: Long, adjustment: Boolean=false)=EvidenceItem(
        ReceiptItem(name="Product",totalPriceKurus=amount),null,null,adjustment,
    )
}
