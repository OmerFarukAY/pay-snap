package com.example.paysnap.ui.split.items

import com.example.paysnap.domain.calculator.*
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.ui.split.BillSplitUiState
import com.example.paysnap.ui.split.SplitSelectionMode
import java.util.Collections

/** Immutable transient draft. Invalid old owners remain visible until explicitly repaired. */
class ItemSplitUiState private constructor(
    val selection: BillSplitUiState,
    items: List<SplitLineItem>,
    allocations: Map<String, ItemAllocation>,
    private val calculation: Pair<Any, ItemAssignmentState>?,
    val problem: String?
) {
    val items: List<SplitLineItem> = Collections.unmodifiableList(ArrayList(items))
    val allocations: Map<String, ItemAllocation> = Collections.unmodifiableMap(allocations.mapValues { (_, value) ->
        when (value) {
            is ItemAllocation.Whole -> value.copy()
            is ItemAllocation.Shared -> ItemAllocation.Shared(Collections.unmodifiableList(ArrayList(value.participantIds)))
            is ItemAllocation.Quantities -> ItemAllocation.Quantities(Collections.unmodifiableMap(LinkedHashMap(value.quantitiesByParticipant)))
        }
    })

    fun withSelection(value: BillSplitUiState) = copy(selection = value)

    fun saveProduct(id: String, name: String, price: String, quantity: String): ItemSplitUiState = attempt {
        val item = ItemSplitCalculatorAdapter.product(id, name, price, quantity)
        val candidate = if (items.any { it.id == id }) items.map { if (it.id == id) item else it } else items + item
        // The real state also checks combined Long overflow. No duplicate money arithmetic here.
        ItemAssignmentState(emptyList(), candidate)
        copy(items = candidate)
    }

    fun removeProduct(id: String): ItemSplitUiState = copy(
        items = items.filterNot { it.id == id }, allocations = allocations - id)

    fun assign(directory: PeopleManagementState, id: String, allocation: ItemAllocation): ItemSplitUiState = attempt {
        val canonical = ItemSplitCalculatorAdapter.allocation(this, directory, id, allocation)
        copy(allocations = allocations + (id to canonical))
    }

    /** Removing a draft mapping also works when its former owner no longer exists. */
    fun clearAssignment(id: String) = copy(allocations = allocations - id)

    fun preview(directory: PeopleManagementState): ItemAssignmentState? = try {
        ItemSplitCalculatorAdapter.engine(this, directory)
    } catch (_: IllegalArgumentException) { null } catch (_: ArithmeticException) { null }

    fun validation(directory: PeopleManagementState): String? {
        selection.selectionError(directory)?.let { return it }
        if (items.isEmpty()) return "En az bir ürün ekle."
        val engine = preview(directory) ?: return "Atamalar güncel katılımcı veya adet bilgisiyle uyuşmuyor. İşaretli ürünleri yeniden ata."
        return if (engine.unassignedItems.isNotEmpty()) "Atanmamış ürün veya adet var. Tamamını dağıtmalısın." else null
    }

    fun lineProblem(directory: PeopleManagementState, id: String): Boolean = try {
        val people = ItemSplitCalculatorAdapter.people(this, directory).second.map { it.participant }
        ItemAssignmentState(people, items.filter { it.id == id }, allocations = allocations.filterKeys { it == id })
        false
    } catch (_: IllegalArgumentException) { true }

    private fun key(directory: PeopleManagementState): Any =
        listOf(ItemSplitCalculatorAdapter.people(this, directory), items, allocations)

    /** Re-evaluated on every render: names, activity and ordered group membership affect validity. */
    fun resultFor(directory: PeopleManagementState): ItemAssignmentState? = try {
        calculation?.takeIf { it.first == key(directory) }?.second
    } catch (_: IllegalArgumentException) { null }

    fun calculate(directory: PeopleManagementState): ItemSplitUiState = attempt {
        require(validation(directory) == null) { validation(directory).orEmpty() }
        val engine = ItemSplitCalculatorAdapter.engine(this, directory)
        ItemSplitUiState(selection, items, allocations, key(directory) to engine, null)
    }

    private fun attempt(operation: () -> ItemSplitUiState): ItemSplitUiState = try { operation() }
    catch (_: ArithmeticException) { copy(problem = "Toplam tutar güvenli para sınırını aşıyor.") }
    catch (error: IllegalArgumentException) { copy(problem = error.message ?: "Girdileri kontrol et.") }
    catch (_: IllegalStateException) { copy(problem = "Hesap doğrulanamadı. Atamaları kontrol et.") }

    private fun copy(selection: BillSplitUiState = this.selection, items: List<SplitLineItem> = this.items,
                     allocations: Map<String, ItemAllocation> = this.allocations, problem: String? = null) =
        ItemSplitUiState(selection, items, allocations, null, problem)

    /** Android saved-state presentation draft only. No calculated result or Room persistence. */
    internal fun saveDraft(): List<String> = buildList {
        add("1"); add(selection.mode.name); add(selection.selectedGroupId.orEmpty())
        add(selection.selectedPersonIds.size.toString()); addAll(selection.selectedPersonIds)
        add(items.size.toString())
        items.forEach { add(it.id); add(it.name); add(it.totalPriceKurus.toString()); add(it.quantity.toString()) }
        add(allocations.size.toString())
        allocations.forEach { (id, value) ->
            add(id)
            when (value) {
                is ItemAllocation.Whole -> { add("W"); add("1"); add(value.participantId) }
                is ItemAllocation.Shared -> { add("S"); add(value.participantIds.size.toString()); addAll(value.participantIds) }
                is ItemAllocation.Quantities -> {
                    add("Q"); add(value.quantitiesByParticipant.size.toString())
                    value.quantitiesByParticipant.forEach { (person, count) -> add(person); add(count.toString()) }
                }
            }
        }
    }

    companion object {
        fun empty() = ItemSplitUiState(BillSplitUiState.empty(), emptyList(), emptyMap(), null, null)

        internal fun restoreDraft(tokens: List<String>): ItemSplitUiState = try {
            var cursor = 0
            fun next(): String = tokens[cursor++]
            fun size(): Int = next().toInt().also { require(it >= 0 && it <= tokens.size) }
            require(next() == "1")
            val mode = SplitSelectionMode.valueOf(next())
            val group = next().ifEmpty { null }
            val people = List(size()) { next() }
            val items = List(size()) { SplitLineItem(next(), next(), next().toLong(), next().toInt()) }
            ItemAssignmentState(emptyList(), items)
            val allocations = linkedMapOf<String, ItemAllocation>()
            repeat(size()) {
                val id = next(); val type = next(); val count = size()
                val value = when (type) {
                    "W" -> { require(count == 1); ItemAllocation.Whole(next()) }
                    "S" -> ItemAllocation.Shared(List(count) { next() })
                    "Q" -> {
                        val quantities = linkedMapOf<String, Int>()
                        repeat(count) { val owner = next(); require(owner !in quantities); quantities[owner] = next().toInt() }
                        ItemAllocation.Quantities(quantities)
                    }
                    else -> error("Unknown draft format")
                }
                require(items.any { it.id == id } && id !in allocations)
                allocations[id] = value
            }
            require(cursor == tokens.size)
            ItemSplitUiState(BillSplitUiState.restore(mode, people, group, "", "", false), items, allocations, null, null)
        } catch (_: RuntimeException) { empty().copy(problem = "Geçici taslak geri yüklenemedi. Yeni hesap başlat.") }
    }
}
