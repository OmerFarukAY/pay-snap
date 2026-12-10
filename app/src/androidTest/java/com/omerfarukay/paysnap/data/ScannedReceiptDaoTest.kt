package com.omerfarukay.paysnap.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.omerfarukay.paysnap.features.receipts.data.local.PaySnapReceiptDatabase
import com.omerfarukay.paysnap.features.receipts.data.local.ScannedReceiptDao
import com.omerfarukay.paysnap.features.receipts.data.local.ScannedReceiptEntity
import com.omerfarukay.paysnap.features.receipts.data.local.ScannedReceiptItemEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScannedReceiptDaoTest {

    private lateinit var database: PaySnapReceiptDatabase
    private lateinit var dao: ScannedReceiptDao

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            PaySnapReceiptDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = database.scannedReceiptDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun sampleReceipt(
        expenseId: String,
        groupId: String = "group_1",
        merchant: String = "Cafe Denk",
        totalMinor: Long = 25000L,
        createdAt: Long = 1_760_000_000_000L,
    ) = ScannedReceiptEntity(
        expenseId = expenseId,
        groupId = groupId,
        merchantName = merchant,
        currencyCode = "TRY",
        grossTotalMinor = totalMinor,
        discountMinor = 0L,
        discountLabel = null,
        adjustmentMinor = 0L,
        adjustmentLabel = null,
        finalTotalMinor = totalMinor,
        detectedTotalMinor = totalMinor,
        imagePath = null,
        aiInsightNote = null,
        createdAtEpochMs = createdAt,
    )

    private fun sampleItem(
        id: String,
        expenseId: String,
        sortOrder: Int,
        name: String,
        totalMinor: Long,
    ) = ScannedReceiptItemEntity(
        id = id,
        expenseId = expenseId,
        sortOrder = sortOrder,
        name = name,
        quantity = 1,
        totalMinor = totalMinor,
        assignedMemberIdsJoined = "u1",
        assignedMemberNamesJoined = "Omer",
    )

    @Test
    fun upsertAndQueryReceiptWithItems_preservesSortOrder() = runBlocking {
        val receipt = sampleReceipt("exp_1")
        val items = listOf(
            sampleItem("i2", "exp_1", sortOrder = 1, name = "Espresso", totalMinor = 10000L),
            sampleItem("i1", "exp_1", sortOrder = 0, name = "Latte", totalMinor = 15000L),
        )

        dao.upsertReceiptWithItems(receipt, items)

        val loaded = dao.getByExpenseId("exp_1")
        assertNotNull(loaded)
        assertEquals("Cafe Denk", loaded!!.receipt.merchantName)
        assertEquals(2, loaded.sortedItems.size)
        assertEquals("Latte", loaded.sortedItems[0].name)
        assertEquals("Espresso", loaded.sortedItems[1].name)
    }

    @Test
    fun observeByGroupId_ordersNewestFirstAndIsolatesGroups() = runBlocking {
        dao.upsertReceiptWithItems(
            sampleReceipt("exp_old", groupId = "g1", merchant = "Older", createdAt = 1000L),
            emptyList(),
        )
        dao.upsertReceiptWithItems(
            sampleReceipt("exp_new", groupId = "g1", merchant = "Newer", createdAt = 5000L),
            emptyList(),
        )
        dao.upsertReceiptWithItems(
            sampleReceipt("exp_other", groupId = "g2", merchant = "OtherGroup", createdAt = 9000L),
            emptyList(),
        )

        val g1Receipts = dao.observeByGroupId("g1").first()
        assertEquals(2, g1Receipts.size)
        assertEquals("Newer", g1Receipts[0].receipt.merchantName)
        assertEquals("Older", g1Receipts[1].receipt.merchantName)
    }

    @Test
    fun deleteByExpenseId_removesReceiptAndCascadesItems() = runBlocking {
        val receipt = sampleReceipt("exp_del")
        val items = listOf(sampleItem("item_1", "exp_del", 0, "Burger", 25000L))
        dao.upsertReceiptWithItems(receipt, items)
        assertNotNull(dao.getByExpenseId("exp_del"))

        dao.deleteByExpenseId("exp_del")
        assertNull(dao.getByExpenseId("exp_del"))
    }

    @Test
    fun upsertExistingExpenseId_replacesPreviousItemsCleanly() = runBlocking {
        val receipt = sampleReceipt("exp_upd", totalMinor = 15000L)
        dao.upsertReceiptWithItems(
            receipt,
            listOf(
                sampleItem("old_1", "exp_upd", 0, "Old Item A", 10000L),
                sampleItem("old_2", "exp_upd", 1, "Old Item B", 5000L),
            ),
        )

        dao.upsertReceiptWithItems(
            receipt.copy(finalTotalMinor = 30000L),
            listOf(sampleItem("new_1", "exp_upd", 0, "Updated Item", 30000L)),
        )

        val loaded = dao.observeByExpenseId("exp_upd").first()
        assertNotNull(loaded)
        assertEquals(30000L, loaded!!.receipt.finalTotalMinor)
        assertEquals(1, loaded.sortedItems.size)
        assertEquals("Updated Item", loaded.sortedItems.first().name)
    }

    @Test
    fun deleteByGroupId_removesOnlyTargetGroupReceipts() = runBlocking {
        dao.upsertReceiptWithItems(
            sampleReceipt("exp_g1_a", groupId = "g1"),
            listOf(sampleItem("i_g1", "exp_g1_a", 0, "Coffee", 10000L)),
        )
        dao.upsertReceiptWithItems(
            sampleReceipt("exp_g2_a", groupId = "g2"),
            listOf(sampleItem("i_g2", "exp_g2_a", 0, "Tea", 5000L)),
        )

        dao.deleteByGroupId("g1")

        assertEquals(0, dao.getByGroupId("g1").size)
        assertEquals(1, dao.getByGroupId("g2").size)
    }

    @Test
    fun deleteAll_clearsAllReceiptsForSignOut() = runBlocking {
        dao.upsertReceiptWithItems(
            sampleReceipt("exp_a", groupId = "g1"),
            listOf(sampleItem("ia", "exp_a", 0, "A", 1000L)),
        )
        dao.upsertReceiptWithItems(
            sampleReceipt("exp_b", groupId = "g2"),
            listOf(sampleItem("ib", "exp_b", 0, "B", 2000L)),
        )

        dao.deleteAll()

        assertNull(dao.getByExpenseId("exp_a"))
        assertNull(dao.getByExpenseId("exp_b"))
        assertEquals(0, dao.getByGroupId("g1").size)
        assertEquals(0, dao.getByGroupId("g2").size)
    }
}
