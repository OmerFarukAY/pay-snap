package com.example.paysnap.ui.split.items

import com.example.paysnap.domain.calculator.*
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.ui.split.BillSplitCalculatorAdapter
import com.example.paysnap.ui.split.TurkishMoney

/** Maps presentation drafts to the existing engine. Prices are entire line totals. */
internal object ItemSplitCalculatorAdapter {
    fun people(draft: ItemSplitUiState, directory: PeopleManagementState) =
        BillSplitCalculatorAdapter().selection(directory, draft.selection.mode,
            draft.selection.selectedPersonIds, draft.selection.selectedGroupId)

    fun product(id: String, name: String, price: String, quantity: String): SplitLineItem {
        require(name.trim().isNotEmpty() && name.length <= 160 && name.none { it.isISOControl() }) {
            "Ürün adı 1–160 karakter olmalı; kontrol karakteri içermemeli."
        }
        require(quantity.isNotEmpty() && quantity.all { it in '0'..'9' }) { "Adet pozitif tam sayı olmalı." }
        val count = quantity.toIntOrNull()
        require(count != null && count > 0) { "Adet 1 ile ${Int.MAX_VALUE} arasında olmalı." }
        return SplitLineItem(id, name.trim(), TurkishMoney.parse(price), count)
    }

    fun engine(draft: ItemSplitUiState, directory: PeopleManagementState): ItemAssignmentState {
        val people = people(draft, directory).second
        return ItemAssignmentState(people.map { it.participant }, draft.items, allocations = draft.allocations)
            .also(::verify)
    }

    /** Explicit replacement only, using the engine's atomic validation of this line. */
    fun allocation(draft: ItemSplitUiState, directory: PeopleManagementState, id: String,
                   allocation: ItemAllocation): ItemAllocation {
        val item = requireNotNull(draft.items.find { it.id == id }) { "Ürün artık bulunmuyor." }
        val people = people(draft, directory).second.map { it.participant }
        val singleLine = ItemAssignmentState(people, listOf(item))
        return requireNotNull(ItemAssignmentCalculator.replaceAllocation(singleLine, id, allocation).allocations[id])
    }

    private fun verify(state: ItemAssignmentState) {
        check(state.personShares.all { it.amountKurus >= 0 })
        check(state.personShares.fold(0L) { sum, row -> Math.addExact(sum, row.amountKurus) } == state.assignedTotalKurus)
        check(Math.addExact(state.assignedTotalKurus, state.unassignedTotalKurus) == state.totalKurus)
        val totalsById = state.lineItems.associate { it.id to it.totalPriceKurus }
        state.lineDistributions.forEach { line ->
            check(Math.addExact(line.personShares.fold(0L) { sum, row -> Math.addExact(sum, row.amountKurus) },
                line.unassignedTotalKurus) == totalsById[line.lineItemId])
        }
    }
}
