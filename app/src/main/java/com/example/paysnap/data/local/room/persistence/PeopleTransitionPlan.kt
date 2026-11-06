package com.example.paysnap.data.local.room.persistence

import com.example.paysnap.data.local.contract.toDomainState
import com.example.paysnap.data.local.contract.toStorageSnapshot
import com.example.paysnap.data.local.room.entity.GroupEntity
import com.example.paysnap.data.local.room.entity.GroupMembershipEntity
import com.example.paysnap.data.local.room.entity.PersonEntity
import com.example.paysnap.data.local.room.entity.RetiredGroupIdEntity
import com.example.paysnap.domain.people.PeopleManagementState

class PeopleStateConflictException : IllegalStateException("Stored people state differs from the expected state; reload before retrying.")

internal data class PeopleTransitionPlan(
    val newPeople: List<PersonEntity>,
    val updatedPeople: List<PersonEntity>,
    val newGroups: List<GroupEntity>,
    val renamedGroups: List<GroupEntity>,
    val deletedGroupIds: List<String>,
    val newRetiredIds: List<RetiredGroupIdEntity>,
    val membershipReplacements: Map<String, List<GroupMembershipEntity>>
)

/** Structural equality: group object identity and retired-set iteration order are irrelevant. */
internal fun samePeopleState(first: PeopleManagementState, second: PeopleManagementState): Boolean {
    val a = first.toStorageSnapshot()
    val b = second.toStorageSnapshot()
    return a.people == b.people && a.groups == b.groups && a.memberships == b.memberships &&
        first.retiredGroupIds == second.retiredGroupIds
}

/** Pure validation/planning: every failure occurs before the store performs its first write. */
internal fun planPeopleTransition(
    currentRows: PeopleRoomSnapshot,
    expectedState: PeopleManagementState,
    nextState: PeopleManagementState
): PeopleTransitionPlan {
    val current = currentRows.toStorageSnapshot().toDomainState()
    if (!samePeopleState(current, expectedState)) throw PeopleStateConflictException()
    val next = nextState.toStorageSnapshot().toDomainState()
    val oldPeople = currentRows.people.associateBy { it.id }
    val oldGroups = currentRows.groups.associateBy { it.id }
    val nextPeople = next.people
    val nextGroups = next.groups
    val personIds = current.people.map { it.person.id }
    val newPeople = nextPeople.filter { it.person.id !in oldPeople }
    require(nextPeople.map { it.person.id } == personIds + newPeople.map { it.person.id }) {
        "People cannot be deleted, reordered or inserted before existing records."
    }
    require(next.retiredGroupIds.containsAll(current.retiredGroupIds)) { "Retired IDs cannot be removed." }
    val nextGroupIds = nextGroups.map { it.id }.toSet()
    val survivingGroups = current.groups.filter { it.id in nextGroupIds }
    val deletedGroups = current.groups.filter { it.id !in nextGroupIds }.map { it.id }
    require(next.retiredGroupIds.containsAll(deletedGroups)) { "Every deleted group must be retired." }
    val newGroups = nextGroups.filter { it.id !in oldGroups }
    require(nextGroups.map { it.id } == survivingGroups.map { it.id } + newGroups.map { it.id }) {
        "Existing groups cannot be reordered; new groups must be appended."
    }
    val activeIds = next.activePeople.map { it.id }.toSet()
    val priorMembers = current.groups.associate { it.id to it.memberIds.toSet() }
    for (group in nextGroups) {
        val added = group.memberIds.toSet() - priorMembers[group.id].orEmpty()
        require(added.all { it in activeIds }) { "Inactive people cannot be added to a group." }
    }
    val personPositions = appendPositions(oldPeople.values.map { it.position }, newPeople.size)
    val groupPositions = appendPositions(survivingGroups.map { oldGroups.getValue(it.id).position }, newGroups.size)
    val replacements = linkedMapOf<String, List<GroupMembershipEntity>>()
    val priorGroups = current.groups.associateBy { it.id }
    for (group in nextGroups) {
        if (group.memberIds != priorGroups[group.id]?.memberIds.orEmpty()) {
            replacements[group.id] = group.memberIds.mapIndexed { index, id -> GroupMembershipEntity(group.id, id, index) }
        }
    }
    return PeopleTransitionPlan(
        newPeople.mapIndexed { index, row -> PersonEntity(row.person.id, row.person.displayName, row.isActive, personPositions[index]) },
        nextPeople.mapNotNull { row ->
            oldPeople[row.person.id]?.let { old ->
                old.copy(displayName = row.person.displayName, isActive = row.isActive).takeIf { it != old }
            }
        },
        newGroups.mapIndexed { index, group -> GroupEntity(group.id, group.name, groupPositions[index]) },
        nextGroups.mapNotNull { group -> oldGroups[group.id]?.let { old -> old.copy(name = group.name).takeIf { it != old } } },
        deletedGroups,
        (next.retiredGroupIds - current.retiredGroupIds).sorted().map { RetiredGroupIdEntity(it) },
        replacements
    )
}

private fun appendPositions(existing: List<Long>, count: Int): List<Long> {
    var last = existing.maxOrNull()
    return List(count) {
        val position = last?.let { Math.addExact(it, 1L) } ?: 0L
        last = position
        position
    }
}
