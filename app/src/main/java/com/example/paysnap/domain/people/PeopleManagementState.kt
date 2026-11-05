package com.example.paysnap.domain.people

import com.example.paysnap.domain.calculator.SplitParticipant
import java.util.Locale

/**
 * Validated in-memory snapshot, not persistent storage. People (including inactive ones),
 * live groups and retired group IDs share one ID namespace. Retired IDs prevent reuse
 * within this state lineage; they do not represent a historical financial database.
 * Group references may include inactive people, but may never reference missing people.
 * All input/output collections are detached copies. Record and membership order is stable.
 */
class PeopleManagementState(
    people: List<ManagedPerson> = emptyList(),
    groups: List<PersonGroup> = emptyList(),
    retiredGroupIds: Set<String> = emptySet()
) {
    private val personSnapshot = people.toList()
    private val groupSnapshot = groups.toList()
    private val retiredSnapshot = retiredGroupIds.toSet()

    val people: List<ManagedPerson>
        get() = personSnapshot.toList()
    val activePeople: List<Person>
        get() = personSnapshot.filter { it.isActive }.map { it.person }
    val groups: List<PersonGroup>
        get() = groupSnapshot.toList()
    val retiredGroupIds: Set<String>
        get() = retiredSnapshot.toSet()

    init {
        val ids = HashSet<String>()
        for (record in personSnapshot) {
            require(ids.add(record.person.id)) { "Person ID already exists." }
        }
        val personIds = ids.toSet()
        for (group in groupSnapshot) {
            require(ids.add(group.id)) { "Group ID already exists." }
            require(group.memberIds.all { it in personIds }) { "Group references a missing person." }
        }
        for (id in retiredSnapshot) {
            requirePeopleId(id)
            require(ids.add(id)) { "Retired group ID is already in use." }
        }
    }

    /** Includes inactive records; unknown valid IDs return null. Malformed IDs are rejected. */
    fun findPerson(personId: String): ManagedPerson? {
        requirePeopleId(personId)
        return personSnapshot.find { it.person.id == personId }
    }

    fun findGroup(groupId: String): PersonGroup? {
        requirePeopleId(groupId)
        return groupSnapshot.find { it.id == groupId }
    }

    /**
     * Active-only literal substring search in insertion order. Query edges are trimmed;
     * blank/control-containing queries are rejected. Turkish case folding treats I/ı and
     * İ/i as pairs; accents/diacritics remain significant. Records/IDs are never normalized.
     */
    fun searchPeople(query: String): List<Person> {
        require(query.none { it.isISOControl() }) { "Search must not contain control characters." }
        val trimmed = query.trim()
        require(trimmed.isNotBlank()) { "Search must not be blank." }
        val locale = Locale.forLanguageTag("tr-TR")
        val needle = trimmed.lowercase(locale)
        return activePeople.filter { it.displayName.lowercase(locale).contains(needle) }
    }

    /** Includes inactive members explicitly, in membership order. Never silently skips one. */
    fun groupMembers(groupId: String): List<ManagedPerson> {
        val group = requireNotNull(findGroup(groupId)) { "Unknown group ID." }
        val peopleById = personSnapshot.associateBy { it.person.id }
        return group.memberIds.map { peopleById.getValue(it) }
    }

    /** Status-aware boundary for new calculations. The older raw mapping API stays unchanged. */
    fun participantForPerson(personId: String): SplitParticipant {
        val record = requireNotNull(findPerson(personId)) { "Unknown person ID." }
        require(record.isActive) { "Inactive people cannot join a new calculation." }
        return record.person.toSplitParticipant()
    }

    /** Rejects a group containing ANY inactive member instead of changing its split silently. */
    fun participantsForGroup(groupId: String): List<SplitParticipant> {
        val group = requireNotNull(findGroup(groupId)) { "Unknown group ID." }
        val members = groupMembers(groupId)
        require(members.all { it.isActive }) { "Group contains inactive members; remove or reactivate them explicitly." }
        return group.toSplitParticipants(members.map { it.person })
    }
}
