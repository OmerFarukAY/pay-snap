package com.example.paysnap.domain.history

import com.example.paysnap.domain.calculator.*

/** Uses only the real financial engines; generates no IDs, clocks, people or new rounding rules. */
object BillHistoryFactory {
    fun equal(
        id: String, createdAtEpochMillis: Long, title: String, totalKurus: Long, people: List<BillHistoryPerson>,
        discount: DiscountPolicy = DiscountPolicy(), tip: TipPolicy = TipPolicy()
    ): BillHistoryRecord {
        val summary = BillAdjustmentCalculator.calculateEqualSplit(totalKurus, people.map { SplitParticipant(it.id) }, discount, tip)
        return record(id, createdAtEpochMillis, title, BillHistoryType.EQUAL, people, emptyList(), summary)
    }

    fun itemBased(
        id: String, createdAtEpochMillis: Long, title: String, state: ItemAssignmentState, people: List<BillHistoryPerson>,
        discount: DiscountPolicy = DiscountPolicy(), tip: TipPolicy = TipPolicy()
    ): BillHistoryRecord {
        require(state.lineItems.isNotEmpty() && state.unassignedItems.isEmpty() && state.unassignedTotalKurus == 0L) {
            "A history record requires every product and quantity to be allocated."
        }
        require(people.map { it.id } == state.participants.map { it.id }) { "Names must match the exact ordered participants." }
        val summary = BillAdjustmentCalculator.calculate(state, discount, tip)
        val distributions = state.lineDistributions.associateBy { it.lineItemId }
        val allocations = state.allocations
        val items = state.lineItems.map { item ->
            val allocation = requireNotNull(allocations[item.id])
            val mode = when (allocation) {
                is ItemAllocation.Whole -> HistoryAllocationMode.WHOLE
                is ItemAllocation.Shared -> HistoryAllocationMode.SHARED
                is ItemAllocation.Quantities -> HistoryAllocationMode.QUANTITIES
            }
            HistoryItem(item.id, item.name, item.quantity, item.totalPriceKurus, mode,
                distributions.getValue(item.id).personShares.map { share ->
                    val quantity = when (allocation) {
                        is ItemAllocation.Whole -> item.quantity
                        is ItemAllocation.Shared -> null
                        is ItemAllocation.Quantities -> allocation.quantitiesByParticipant.getValue(share.participant.id)
                    }
                    HistoryItemShare(share.participant.id, share.amountKurus, quantity)
                })
        }
        return record(id, createdAtEpochMillis, title, BillHistoryType.ITEM_BASED, people, items, summary)
    }

    private fun record(id: String, time: Long, title: String, type: BillHistoryType, people: List<BillHistoryPerson>,
                       items: List<HistoryItem>, summary: FinancialSplitSummary): BillHistoryRecord {
        require(summary.personShares.map { it.participant.id } == people.map { it.id })
        require(summary.unassigned.grossKurus == 0L && summary.unassigned.discountKurus == 0L && summary.unassigned.tipKurus == 0L)
        return BillHistoryRecord(id, time, title, type, "TRY", summary.totals.historyAmounts(),
            summary.personShares.mapIndexed { index, share -> HistoryParticipant(people[index], share.amounts.historyAmounts()) },
            items, summary.discountPolicy, summary.tipPolicy)
    }

    private fun FinancialAmounts.historyAmounts() = HistoryAmounts(grossKurus, discountKurus, tipKurus, netKurus)
}
