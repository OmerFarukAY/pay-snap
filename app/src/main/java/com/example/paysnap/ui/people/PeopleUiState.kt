package com.example.paysnap.ui.people

import androidx.compose.runtime.Immutable
import com.example.paysnap.domain.people.ManagedPerson
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.domain.people.Person

@Immutable
data class PersonUiModel(val id: String, val displayName: String, val isActive: Boolean) {
    init { Person(id, displayName) }
}

enum class PeopleFilter(val label: String) { ALL("Tümü"), ACTIVE("Aktif"), INACTIVE("Pasif") }

/**
 * The future coordinator increments sequence for EVERY completed request, including failures.
 * Callback delivery is not success. Publish updated people together with a successful result.
 * Failure is intentionally user-safe; exception/stack-trace text is never accepted by the UI.
 */
@Immutable
data class PeopleActionResult(val sequence: Long, val succeeded: Boolean) {
    init { require(sequence >= 0) }
}

/** Detached immutable input. Dialog drafts are local; all directory/query/filter data is hoisted. */
@Immutable
class PeopleUiState(
    people: List<PersonUiModel> = emptyList(),
    val query: String = "",
    val filter: PeopleFilter = PeopleFilter.ALL,
    val isLoading: Boolean = false,
    val loadFailed: Boolean = false,
    val isSaving: Boolean = false,
    val actionResult: PeopleActionResult? = null
) {
    private val snapshot = people.toList()
    val people: List<PersonUiModel> get() = snapshot.toList()
    val activeCount: Int get() = snapshot.count { it.isActive }

    init { require(snapshot.map { it.id }.toSet().size == snapshot.size) { "UI person IDs must be unique." } }
}

fun PeopleManagementState.toPeopleUiModels(): List<PersonUiModel> = people.map {
    PersonUiModel(it.person.id, it.person.displayName, it.isActive)
}

internal fun PeopleUiState.filteredPeople(): List<PersonUiModel> {
    if (isSearching(query)) {
        val directory = PeopleManagementState(people.map { ManagedPerson(Person(it.id, it.displayName), it.isActive) })
        val ids = directory.searchPeople(query).map { it.id }.toSet()
        return people.filter { it.id in ids }
    }
    return people.filter { filter == PeopleFilter.ALL || it.isActive == (filter == PeopleFilter.ACTIVE) }
}

internal fun isSearching(query: String): Boolean = query.isNotBlank() || query.any { it.isISOControl() }
