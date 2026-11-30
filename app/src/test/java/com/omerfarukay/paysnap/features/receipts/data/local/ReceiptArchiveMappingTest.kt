package com.omerfarukay.paysnap.features.receipts.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptArchiveMappingTest {

    @Test
    fun archiveMapperRoundTripPreservesOrderAndMemberAssignments() {
        val original = ArchivedReceiptRecord(
            expenseId = "exp_123",
            groupId = "grp_1",
            merchantName = "Kahve Dunyasi",
            currencyCode = "TRY",
            grossTotalMinor = 39000L,
            discountMinor = 4000L,
            discountLabel = "Kampanya",
            adjustmentMinor = 3500L,
            adjustmentLabel = "Servis",
            finalTotalMinor = 38500L,
            detectedTotalMinor = 35000L,
            imagePath = "/data/receipts_archive/receipt_exp_123.jpg",
            aiInsightNote = "AI toplam tutari dogruladi.",
            createdAtEpochMs = 1730000000000L,
            items = listOf(
                ArchivedReceiptItem(
                    id = "item_1",
                    name = "Latte",
                    quantity = 2,
                    totalMinor = 24000L,
                    assignedMemberIds = listOf("u1", "u2"),
                    assignedMemberNames = listOf("Omer", "Gokmen"),
                ),
                ArchivedReceiptItem(
                    id = "item_2",
                    name = "Tost",
                    quantity = 1,
                    totalMinor = 15000L,
                    assignedMemberIds = listOf("u1"),
                    assignedMemberNames = listOf("Omer"),
                ),
            ),
        )

        val (header, itemEntities) = ReceiptArchiveMapper.toEntities(original)
        // Reverse order on read to ensure sortedItems restores sortOrder
        val joined = ScannedReceiptWithItems(
            receipt = header,
            items = itemEntities.reversed(),
        )
        val restored = ReceiptArchiveMapper.toDomain(joined)

        assertEquals(original.expenseId, restored.expenseId)
        assertEquals(original.merchantName, restored.merchantName)
        assertEquals(original.finalTotalMinor, restored.finalTotalMinor)
        assertEquals(original.discountMinor, restored.discountMinor)
        assertEquals(original.adjustmentMinor, restored.adjustmentMinor)
        assertEquals(2, restored.items.size)
        assertEquals("Latte", restored.items[0].name)
        assertEquals(listOf("u1", "u2"), restored.items[0].assignedMemberIds)
        assertEquals(listOf("Omer", "Gokmen"), restored.items[0].assignedMemberNames)
        assertEquals("Tost", restored.items[1].name)
        assertTrue(restored.aiInsightNote!!.contains("AI"))
    }
}
