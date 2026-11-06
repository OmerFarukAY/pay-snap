package com.example.paysnap.ui.people.integration

import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.domain.people.PersonGroup

/** Small integration adapter for the ordered UI intent; never performs DAO writes. */
internal fun replaceGroupMembership(
    state: PeopleManagementState,
    groupId: String,
    orderedMemberIds: List<String>
): PeopleManagementState {
    val group = requireNotNull(state.findGroup(groupId)) { "Unknown group." }
    val members = orderedMemberIds.toList()
    require(members.distinct().size == members.size) { "Duplicate member." }
    val original = group.memberIds.toSet()
    val people = state.people.associateBy { it.person.id }
    for (id in members) {
        val person = requireNotNull(people[id]) { "Unknown member." }
        require(id in original || person.isActive) { "Inactive people cannot be added." }
    }
    val replacement = PersonGroup(group.id, group.name, members)
    return PeopleManagementState(
        state.people,
        state.groups.map { if (it.id == groupId) replacement else it },
        state.retiredGroupIds
    )
}
