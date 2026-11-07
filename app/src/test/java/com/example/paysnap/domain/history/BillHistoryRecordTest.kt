package com.example.paysnap.domain.history

import com.example.paysnap.domain.calculator.*
import com.example.paysnap.data.local.room.persistence.*
import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BillHistoryRecordTest {
    private val people = listOf(BillHistoryPerson("b", "Ayşe"), BillHistoryPerson("a", "Ahmet"), BillHistoryPerson("c", "Ahmet"))
    private fun equal(total: Long = 10000, discount: DiscountPolicy = DiscountPolicy(), tip: TipPolicy = TipPolicy()) =
        BillHistoryFactory.equal("bill", 123, "Akşam", total, people, discount, tip)
    private fun state() = ItemAssignmentState(people.map { SplitParticipant(it.id) }, listOf(
        SplitLineItem("p", "Pizza", 30000, 2), SplitLineItem("d", "İçecek", 6000), SplitLineItem("t", "Tatlı", 12000, 3)
    ), allocations = mapOf("p" to ItemAllocation.Shared(listOf("a", "b")), "d" to ItemAllocation.Whole("b"),
        "t" to ItemAllocation.Quantities(linkedMapOf("a" to 2, "c" to 1))))
    private fun items(state: ItemAssignmentState = state()) = BillHistoryFactory.itemBased("bill", 123, "Akşam", state, people,
        DiscountPolicy(BillAdjustment.Fixed("d", 4800)), TipPolicy(BillAdjustment.Fixed("t", 2400)))
    private fun copy(record: BillHistoryRecord, participants: List<HistoryParticipant> = record.participants,
                     products: List<HistoryItem> = record.items, totals: HistoryAmounts = record.totals,
                     currency: String = record.currency) = BillHistoryRecord(record.id, record.createdAtEpochMillis, record.title,
        record.type, currency, totals, participants, products, record.discountPolicy, record.tipPolicy)

    @Test fun equalSnapshotUsesRealEngineAndPreservesNamesIdsOrder() {
        val record = equal()
        val expected = BillSplitCalculator.splitEqually(10000, people.map { SplitParticipant(it.id) })
        assertEquals(BillHistoryType.EQUAL, record.type)
        assertEquals("TRY", record.currency)
        assertEquals(123L, record.createdAtEpochMillis)
        assertEquals(people, record.participants.map { it.person })
        assertEquals(expected.map { it.amountKurus }, record.participants.map { it.amounts.netKurus })
        assertTrue(record.items.isEmpty())
    }
    @Test fun oneKurusAndZeroValuesArePreserved() {
        assertEquals(listOf(1L, 0L, 0L), equal(1).participants.map { it.amounts.netKurus })
        assertEquals(0L, equal(0).totals.netKurus)
    }
    @Test fun itemSnapshotUsesActualDistributionsWithoutMultiplyingLinePrice() {
        val state = state()
        val record = items(state)
        val engine = BillAdjustmentCalculator.calculate(state, record.discountPolicy, record.tipPolicy)
        assertEquals(listOf("p", "d", "t"), record.items.map { it.id })
        assertEquals(48000L, record.totals.grossKurus)
        assertEquals(45600L, record.totals.netKurus)
        assertEquals(engine.personShares.map { it.amounts.netKurus }, record.participants.map { it.amounts.netKurus })
        assertEquals(listOf("b", "a"), record.items[0].shares.map { it.participantId })
        assertTrue(record.items[0].shares.all { it.quantity == null })
        assertEquals(listOf(2, 1), record.items[2].shares.map { it.quantity })
        assertEquals(1, record.items[1].shares.single().quantity)
        assertEquals(state.lineDistributions.flatMap { it.personShares }.map { it.amountKurus },
            record.items.flatMap { it.shares }.map { it.grossKurus })
    }
    @Test fun equalAdjustmentsAndRemaindersMatchRealFinancialSummary() {
        val d = DiscountPolicy(BillAdjustment.Fixed("d", 1))
        val t = TipPolicy(BillAdjustment.Fixed("t", 1))
        val record = equal(10000, d, t)
        val expected = BillAdjustmentCalculator.calculateEqualSplit(10000, people.map { SplitParticipant(it.id) }, d, t)
        assertEquals(expected.personShares.map { it.amounts.discountKurus }, record.participants.map { it.amounts.discountKurus })
        assertEquals(expected.personShares.map { it.amounts.tipKurus }, record.participants.map { it.amounts.tipKurus })
        assertEquals(record.totals.netKurus, record.participants.sumOf { it.amounts.netKurus })
    }
    @Test fun percentageAndAlternativePolicyMetadataRoundTripVerbatim() {
        val d = DiscountPolicy(BillAdjustment.Percentage("discount", 1234), AdjustmentDistribution.EQUAL, AdjustmentBase.ASSIGNED_PRODUCT_LINES)
        val t = TipPolicy(BillAdjustment.Percentage("tip", 2000), AdjustmentDistribution.EQUAL,
            AdjustmentBase.ALL_PRODUCT_LINES, TipCalculationBase.BEFORE_DISCOUNT)
        val record = equal(10000, d, t)
        val restored = restoreBillHistory(record.headerEntity(), record.participantEntities(), record.itemEntities(), record.shareEntities())
        assertEquals(d, restored.discountPolicy); assertEquals(t, restored.tipPolicy)
        assertEquals(record.participants, restored.participants)
        assertEquals(record.totals, restored.totals)
    }
    @Test fun snapshotsDetachCallerListsAndKeepHistoricalNames() {
        val mutablePeople = people.toMutableList()
        val record = BillHistoryFactory.equal("id", 0, "Başlık", 100, mutablePeople)
        mutablePeople[0] = BillHistoryPerson("b", "Yeni ad")
        mutablePeople.clear()
        assertEquals("Ayşe", record.participants.first().person.displayName)
        assertThrows(UnsupportedOperationException::class.java) { (record.participants as MutableList).clear() }
        assertThrows(UnsupportedOperationException::class.java) { (items().items.first().shares as MutableList).clear() }
    }
    @Test fun duplicatePeopleAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { BillHistoryFactory.equal("id", 0, "X", 10, listOf(people[0], people[0])) }
        val record = equal(0)
        assertThrows(IllegalArgumentException::class.java) { copy(record, listOf(record.participants[0], record.participants[0])) }
    }
    @Test fun duplicateProductsAndOwnersAreRejected() {
        val record = items()
        assertThrows(IllegalArgumentException::class.java) { copy(record, products = listOf(record.items[0], record.items[0])) }
        assertThrows(IllegalArgumentException::class.java) { HistoryItem("i", "X", 1, 2, HistoryAllocationMode.SHARED,
            listOf(HistoryItemShare("a", 1, null), HistoryItemShare("a", 1, null))) }
    }
    @Test fun incompleteAssignmentIsRejectedEvenForFreeProducts() {
        val partial = ItemAssignmentState(people.map { SplitParticipant(it.id) }, listOf(SplitLineItem("i", "Bedelsiz", 0, 3)),
            allocations = mapOf("i" to ItemAllocation.Quantities(mapOf("b" to 1))))
        assertThrows(IllegalArgumentException::class.java) { items(partial) }
        assertThrows(IllegalArgumentException::class.java) { items(ItemAssignmentCalculator.unassign(state(), "p")) }
    }
    @Test fun missingOrReorderedNamesAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { BillHistoryFactory.itemBased("i", 0, "X", state(), people.reversed()) }
        assertThrows(IllegalArgumentException::class.java) { BillHistoryFactory.itemBased("i", 0, "X", state(), people.dropLast(1)) }
    }
    @Test fun emptyItemsOrPeopleCannotFormCompletedHistory() {
        assertThrows(IllegalArgumentException::class.java) { BillHistoryFactory.equal("i", 0, "X", 0, emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { BillHistoryFactory.itemBased("i", 0, "X", ItemAssignmentState(emptyList(), emptyList()), emptyList()) }
    }
    @Test fun invalidMoneyAndOverflowAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { HistoryAmounts(10, 0, 1, 10) }
        assertThrows(IllegalArgumentException::class.java) { HistoryAmounts(10, 11, 0, 0) }
        assertThrows(IllegalArgumentException::class.java) { HistoryAmounts(-1, 0, 0, 0) }
        assertThrows(ArithmeticException::class.java) { HistoryAmounts(Long.MAX_VALUE, 0, 1, 0) }
        assertThrows(ArithmeticException::class.java) { equal(Long.MAX_VALUE, tip = TipPolicy(BillAdjustment.Fixed("t", 1))) }
    }
    @Test fun longMaxSnapshotAndDiscountHeadroomAreExact() {
        val record = equal(Long.MAX_VALUE, DiscountPolicy(BillAdjustment.Fixed("d", 1)), TipPolicy(BillAdjustment.Fixed("t", 1)))
        assertEquals(Long.MAX_VALUE, record.totals.netKurus)
        assertEquals(Long.MAX_VALUE, record.participants.fold(0L) { sum, row -> Math.addExact(sum, row.amounts.netKurus) })
    }
    @Test fun invalidMetadataAndCurrencyAreRejected() {
        for (id in listOf("", " ", "id\n")) assertThrows(IllegalArgumentException::class.java) { BillHistoryFactory.equal(id, 0, "X", 0, people) }
        assertThrows(IllegalArgumentException::class.java) { BillHistoryFactory.equal("id", -1, "X", 0, people) }
        assertThrows(IllegalArgumentException::class.java) { BillHistoryFactory.equal("id", 0, " ", 0, people) }
        assertThrows(IllegalArgumentException::class.java) { copy(equal(), currency = "USD") }
    }
    @Test fun personAndGlobalTotalsMustMatch() {
        val record = equal()
        assertThrows(IllegalArgumentException::class.java) { copy(record, totals = HistoryAmounts(10001, 0, 0, 10001)) }
        val huge = HistoryParticipant(people[0], HistoryAmounts(Long.MAX_VALUE, 0, 0, Long.MAX_VALUE))
        val second = HistoryParticipant(people[1], HistoryAmounts(1, 0, 0, 1))
        assertThrows(ArithmeticException::class.java) { copy(record, participants = listOf(huge, second)) }
    }
    @Test fun unknownOwnerAndDifferentProductGrossAreRejected() {
        val record = items()
        val item = HistoryItem("p", "X", 1, 30000, HistoryAllocationMode.WHOLE, listOf(HistoryItemShare("unknown", 30000, 1)))
        assertThrows(IllegalArgumentException::class.java) { copy(record, products = listOf(item) + record.items.drop(1)) }
        val wrong = record.items.first().shares.reversed()
        assertThrows(IllegalArgumentException::class.java) { copy(record, products = listOf(HistoryItem("p", "X", 2, 30000, HistoryAllocationMode.SHARED, wrong)) + record.items.drop(1)) }
    }
    @Test fun badQuantityOrLineTotalIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { HistoryItem("i", "X", 2, 3, HistoryAllocationMode.QUANTITIES, listOf(HistoryItemShare("a", 3, 1))) }
        assertThrows(IllegalArgumentException::class.java) { HistoryItem("i", "X", 1, 4, HistoryAllocationMode.WHOLE, listOf(HistoryItemShare("a", 3, 1))) }
        assertThrows(IllegalArgumentException::class.java) { HistoryItemShare("a", 1, 0) }
        assertThrows(IllegalArgumentException::class.java) { HistoryItemShare("a", -1, null) }
    }
    @Test fun malformedStoredPoliciesPositionsAndRelationsAreRejected() {
        val record = items()
        fun restore(header: com.example.paysnap.data.local.room.entity.BillRecordEntity = record.headerEntity(),
                    rows: List<com.example.paysnap.data.local.room.entity.BillParticipantEntity> = record.participantEntities(),
                    shares: List<com.example.paysnap.data.local.room.entity.BillItemShareEntity> = record.shareEntities()) =
            restoreBillHistory(header, rows, record.itemEntities(), shares)
        assertThrows(IllegalArgumentException::class.java) { restore(header = record.headerEntity().copy(discountKind = "UNKNOWN")) }
        assertThrows(IllegalArgumentException::class.java) { restore(rows = record.participantEntities().map { it.copy(position = -1) }) }
        assertThrows(IllegalArgumentException::class.java) { restore(shares = record.shareEntities().map { it.copy(itemId = "orphan") }) }
        assertThrows(ArithmeticException::class.java) { restore(header = record.headerEntity().copy(tipKind = "PERCENTAGE", tipValue = Long.MAX_VALUE)) }
    }
    @Test fun versionOneFixtureIsExactAndVersionTwoPreservesAllOldTables() {
        val module = File(requireNotNull(System.getProperty("user.dir"))).let { if (File(it, "schemas").isDirectory) it else File(it, "app") }
        val v1 = File(module, "schemas/com.example.paysnap.data.local.room.database.PaySnapDatabase/1.json")
        assertArrayEquals(v1.readBytes(), File(module, "src/androidTest/assets/paysnap-schema-v1.json").readBytes())
        val first = JSONObject(v1.readText()).getJSONObject("database")
        val second = JSONObject(File(module, "schemas/com.example.paysnap.data.local.room.database.PaySnapDatabase/2.json").readText()).getJSONObject("database")
        assertEquals(1, first.getInt("version")); assertEquals(2, second.getInt("version"))
        assertEquals(8, second.getJSONArray("entities").length())
        val newTables = second.getJSONArray("entities").let { rows -> (0 until rows.length()).associate { rows.getJSONObject(it).getString("tableName") to rows.getJSONObject(it) } }
        val oldTables = first.getJSONArray("entities")
        for (index in 0 until oldTables.length()) {
            val old = oldTables.getJSONObject(index)
            assertEquals(old.toString(), newTables.getValue(old.getString("tableName")).toString())
        }
        val history = listOf("bill_records", "bill_participants", "bill_items", "bill_item_shares")
        assertTrue(history.all { it in newTables })
        assertFalse(history.flatMap { name -> newTables.getValue(name).optJSONArray("foreignKeys")?.let { rows ->
            (0 until rows.length()).map { rows.getJSONObject(it).getString("table") }
        }.orEmpty() }.any { it == "people" || it == "groups" })
    }
}
