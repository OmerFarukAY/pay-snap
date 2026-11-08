package com.example.paysnap.ui.split.history

import com.example.paysnap.domain.history.BillHistoryFactory
import com.example.paysnap.domain.history.BillHistoryPerson
import com.example.paysnap.domain.history.BillHistoryRecord
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.ui.split.BillSplitResult
import com.example.paysnap.ui.split.BillSplitUiState
import com.example.paysnap.ui.split.items.ItemSplitUiState

/** Captures a completed immutable UI calculation, never a mutable input or a formatted amount. */
sealed class BillHistorySaveRequest private constructor(internal val calculation: Any) {
    internal abstract fun isCurrent(directory: PeopleManagementState): Boolean
    internal abstract fun snapshot(id: String, time: Long): BillHistoryRecord

    private class Equal(
        private val draft: BillSplitUiState,
        private val result: BillSplitResult
    ) : BillHistorySaveRequest(result) {
        override fun isCurrent(directory: PeopleManagementState) = draft.resultFor(directory) === result

        override fun snapshot(id: String, time: Long): BillHistoryRecord {
            val record = BillHistoryFactory.equal(id, time, "Eşit bölüştürme", result.totalKurus,
                result.rows.map { BillHistoryPerson(it.personId, it.name) })
            check(record.participants.map { it.amounts.netKurus } == result.rows.map { it.amountKurus })
            check(record.totals.netKurus == result.distributedKurus)
            return record
        }
    }

    private class Items(
        private val draft: ItemSplitUiState,
        private val directory: PeopleManagementState
    ) : BillHistorySaveRequest(requireNotNull(draft.financialResultFor(directory))) {
        override fun isCurrent(directory: PeopleManagementState) = draft.financialResultFor(directory) === calculation

        override fun snapshot(id: String, time: Long): BillHistoryRecord {
            val engine = requireNotNull(draft.resultFor(directory))
            val result = requireNotNull(draft.financialResultFor(directory))
            val people = engine.participants.map { BillHistoryPerson(it.id,
                requireNotNull(directory.findPerson(it.id)).person.displayName) }
            val title = if (draft.receiptInfo == null) "Ürün bazlı bölüştürme" else "Fişten bölüştürme"
            val record = BillHistoryFactory.itemBased(id, time, title, engine, people,
                result.discountPolicy, result.tipPolicy)
            check(record.participants.map { it.amounts.netKurus } == result.personShares.map { it.amounts.netKurus })
            check(record.totals.netKurus == result.totals.netKurus)
            return record
        }
    }

    companion object {
        fun equal(draft: BillSplitUiState, directory: PeopleManagementState): BillHistorySaveRequest? =
            draft.resultFor(directory)?.let { Equal(draft, it) }

        fun items(draft: ItemSplitUiState, directory: PeopleManagementState): BillHistorySaveRequest? =
            if (draft.financialResultFor(directory) != null && draft.validation(directory) == null) Items(draft, directory) else null
    }
}

/** Retry reconciliation compares the entire persisted snapshot, not just its random ID or total. */
internal fun sameHistorySnapshot(first: BillHistoryRecord, second: BillHistoryRecord): Boolean {
    fun products(record: BillHistoryRecord) = record.items.map {
        listOf(it.id, it.name, it.quantity, it.lineTotalKurus, it.mode, it.shares)
    }
    return first.id == second.id && first.createdAtEpochMillis == second.createdAtEpochMillis &&
        first.title == second.title && first.type == second.type && first.currency == second.currency &&
        first.totals == second.totals && first.participants == second.participants &&
        first.discountPolicy == second.discountPolicy && first.tipPolicy == second.tipPolicy &&
        products(first) == products(second)
}
