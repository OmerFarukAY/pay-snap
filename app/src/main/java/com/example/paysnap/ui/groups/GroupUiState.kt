package com.example.paysnap.ui.groups

import androidx.compose.runtime.Immutable
import com.example.paysnap.domain.people.ManagedPerson
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.domain.people.Person
import com.example.paysnap.domain.people.PersonGroup
import com.example.paysnap.ui.people.PersonUiModel
import com.example.paysnap.ui.people.toPeopleUiModels
import com.example.paysnap.ui.people.personNameError
import java.util.Locale

@Immutable
class GroupUiModel(val id: String, val name: String, memberIds: List<String> = emptyList()) {
    private val members = memberIds.toList()
    val memberIds: List<String> get() = members.toList()

    init { PersonGroup(id, name, members) }
}

/** Group-only completion channel. Never forward a PeopleActionResult into this channel. */
@Immutable
data class GroupActionResult(val sequence: Long, val succeeded: Boolean) {
    init { require(sequence >= 0) }
}

/** Detached input. Identity, references and retired IDs obey the existing domain boundary. */
@Immutable
class GroupUiState(
    groups: List<GroupUiModel> = emptyList(),
    people: List<PersonUiModel> = emptyList(),
    val query: String = "",
    val isLoading: Boolean = false,
    val loadFailed: Boolean = false,
    val isSaving: Boolean = false,
    val actionResult: GroupActionResult? = null,
    retiredGroupIds: Set<String> = emptySet()
) {
    private val groupSnapshot = groups.toList()
    private val peopleSnapshot = people.toList()
    private val retiredSnapshot = retiredGroupIds.toSet()
    val groups: List<GroupUiModel> get() = groupSnapshot.toList()
    val people: List<PersonUiModel> get() = peopleSnapshot.toList()
    val retiredGroupIds: Set<String> get() = retiredSnapshot.toSet()

    init {
        PeopleManagementState(
            peopleSnapshot.map { ManagedPerson(Person(it.id, it.displayName), it.isActive) },
            groupSnapshot.map { PersonGroup(it.id, it.name, it.memberIds) },
            retiredSnapshot
        )
    }
}

fun PeopleManagementState.toGroupUiState(): GroupUiState = GroupUiState(
    groups.map { GroupUiModel(it.id, it.name, it.memberIds) },
    toPeopleUiModels(),
    retiredGroupIds = retiredGroupIds
)

/** No group-search API exists in domain; this is a presentation-only literal filter. */
internal fun GroupUiState.filteredGroups(): List<GroupUiModel> {
    require(query.none { it.isISOControl() })
    val locale = Locale.forLanguageTag("tr-TR")
    val needle = query.trim().lowercase(locale)
    return groups.filter { it.name.lowercase(locale).contains(needle) }
}

/** Same acceptance rule as PersonGroup; only the blank-name explanation is group-specific. */
internal fun groupNameError(name: String): String? =
    personNameError(name)?.let { if (name.isBlank()) "Bir grup adı yaz." else it }

/** Draft-only selection. An existing inactive ID can stay or leave, never be added back. */
internal fun toggleGroupMember(ids: List<String>, person: PersonUiModel): List<String> {
    require(ids.distinct().size == ids.size)
    if (person.id in ids) return ids - person.id
    require(person.isActive) { "Inactive people cannot be selected." }
    return ids + person.id
}

internal fun moveGroupMember(ids: List<String>, personId: String, direction: Int): List<String> {
    require(direction == -1 || direction == 1)
    require(ids.distinct().size == ids.size)
    val index = ids.indexOf(personId)
    require(index >= 0)
    val target = index + direction
    if (target !in ids.indices) return ids.toList()
    return ids.toMutableList().apply { this[index] = this[target]; this[target] = personId }
}

/** Recheck live people before dispatch: a newly selected person might have become inactive. */
internal fun memberSelectionError(original: List<String>, selected: List<String>, people: List<PersonUiModel>): String? {
    val byId = people.associateBy { it.id }
    return when {
        selected.distinct().size != selected.size -> "Aynı kişi birden fazla seçilemez."
        selected.any { it !in byId } -> "Bir kişi artık bulunamıyor. Formu yeniden aç."
        selected.any { it !in original && !byId.getValue(it).isActive } -> "Yeni üyeler aktif olmalı. Pasif kişiyi seçimden çıkar."
        else -> null
    }
}
