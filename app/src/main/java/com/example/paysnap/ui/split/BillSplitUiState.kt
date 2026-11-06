package com.example.paysnap.ui.split

import com.example.paysnap.domain.people.PeopleManagementState
import java.util.Collections

/** Immutable draft only. The caller's current domain snapshot always supplies people/groups. */
class BillSplitUiState private constructor(
    val mode: SplitSelectionMode,
    selectedIds: List<String>,
    val selectedGroupId: String?,
    val amountInput: String,
    val query: String,
    val chooserOpen: Boolean,
    private val calculation: Pair<SplitRequest, BillSplitResult>?,
    val calculationError: String?
) {
    val selectedPersonIds: List<String> = Collections.unmodifiableList(ArrayList(selectedIds))

    fun withAmount(input: String) = changed(amount = input)
    fun withQuery(input: String) = changed(query = input, clearResult = false)
    fun withChooser(open: Boolean) = changed(open = open, clearResult = false)
    fun withMode(mode: SplitSelectionMode): BillSplitUiState = if (mode == this.mode) this else
        BillSplitUiState(mode, emptyList(), null, amountInput, "", true, null, null)

    fun withPeople(directory: PeopleManagementState, ids: List<String>): BillSplitUiState {
        require(mode == SplitSelectionMode.PEOPLE)
        require(ids.distinct().size == ids.size) { "Aynı kişi iki kez seçilemez." }
        // Empty selection is a valid draft, never a valid calculation.
        if (ids.isNotEmpty()) adapter.selection(directory, mode, ids, null)
        return changed(ids = ids)
    }

    fun selectPerson(directory: PeopleManagementState, id: String, selected: Boolean): BillSplitUiState {
        require(mode == SplitSelectionMode.PEOPLE)
        if (!selected) return changed(ids = selectedPersonIds.filterNot { it == id })
        if (id in selectedPersonIds) return this
        return withPeople(directory, selectedPersonIds + id)
    }

    fun withGroup(directory: PeopleManagementState, id: String): BillSplitUiState {
        require(mode == SplitSelectionMode.GROUP)
        require(directory.findGroup(id) != null) { "Grup bulunamadı." }
        // Invalid/empty groups remain visibly selected, with an actionable validation error.
        return changed(group = id)
    }

    fun selectionError(directory: PeopleManagementState): String? = try {
        adapter.selection(directory, mode, selectedPersonIds, selectedGroupId); null
    } catch (error: IllegalArgumentException) { error.message }

    internal fun selectedPeople(directory: PeopleManagementState): List<Pair<String, String>> = when (mode) {
        SplitSelectionMode.PEOPLE -> selectedPersonIds.map { id ->
            id to (directory.findPerson(id)?.person?.displayName ?: "Bulunamayan kişi")
        }
        SplitSelectionMode.GROUP -> selectedGroupId?.let { id ->
            directory.findGroup(id)?.memberIds?.map { memberId ->
                memberId to requireNotNull(directory.findPerson(memberId)).person.displayName
            }
        }.orEmpty()
    }

    private fun request(directory: PeopleManagementState): SplitRequest {
        val total = TurkishMoney.parse(amountInput)
        val (groupName, people) = adapter.selection(directory, mode, selectedPersonIds, selectedGroupId)
        return SplitRequest(total, groupName, people)
    }

    /** A changed name/status/membership hides the old result in the very same render. */
    fun resultFor(directory: PeopleManagementState): BillSplitResult? = try {
        calculation?.takeIf { it.first == request(directory) }?.second
    } catch (_: IllegalArgumentException) { null }

    fun canCalculate(directory: PeopleManagementState): Boolean =
        TurkishMoney.error(amountInput) == null && selectionError(directory) == null && resultFor(directory) == null

    fun calculate(directory: PeopleManagementState): BillSplitUiState = calculate(directory, adapter)

    internal fun calculate(directory: PeopleManagementState, calculator: BillSplitCalculatorAdapter): BillSplitUiState {
        if (resultFor(directory) != null) return this
        return try {
            val request = request(directory)
            BillSplitUiState(mode, selectedPersonIds, selectedGroupId, amountInput, query, false,
                request to calculator.calculate(request), null)
        } catch (error: IllegalArgumentException) {
            changed(error = if (canCalculate(directory)) ENGINE_ERROR else error.message ?: ENGINE_ERROR)
        } catch (_: IllegalStateException) {
            changed(error = ENGINE_ERROR)
        } catch (_: ArithmeticException) {
            changed(error = ENGINE_ERROR)
        }
    }

    private fun changed(
        ids: List<String> = selectedPersonIds,
        group: String? = selectedGroupId,
        amount: String = amountInput,
        query: String = this.query,
        open: Boolean = chooserOpen,
        clearResult: Boolean = true,
        error: String? = null
    ) = BillSplitUiState(mode, ids, group, amount, query, open, if (clearResult) null else calculation, error)

    companion object {
        private val adapter = BillSplitCalculatorAdapter()
        internal const val ENGINE_ERROR = "Hesap bölüştürülemedi. Bilgileri kontrol edip yeniden dene."
        fun empty() = BillSplitUiState(SplitSelectionMode.PEOPLE, emptyList(), null, "", "", true, null, null)

        /** Restores presentation choices only; results must be calculated against fresh domain data. */
        internal fun restore(mode: SplitSelectionMode, ids: List<String>, group: String?, amount: String, query: String, open: Boolean): BillSplitUiState {
            require(ids.distinct().size == ids.size)
            return BillSplitUiState(mode, if (mode == SplitSelectionMode.PEOPLE) ids else emptyList(),
                if (mode == SplitSelectionMode.GROUP) group else null, amount, query, open, null, null)
        }
    }
}
