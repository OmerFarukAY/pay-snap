package com.example.paysnap.domain.people

import java.util.UUID

/**
 * Pure snapshot transformations except explicit ID generation at creation. No state is
 * retained inside this service. The generator is injectable; collisions fail immediately,
 * without overwriting or retrying. A failed operation never changes its input state;
 * any external generator's own side effects are not rolled back.
 *
 * Mutations reject unknown IDs and invalid operations with IllegalArgumentException.
 * Repeated activation/deactivation is intentionally idempotent. Duplicate membership
 * addition and removal of a nonmember are errors. No person hard-delete is provided.
 */
class PeopleManagement(private val idGenerator: () -> String = { UUID.randomUUID().toString() }) {
    fun createPerson(state: PeopleManagementState, displayName: String): PeopleManagementState {
        requirePeopleName(displayName)
        val person = Person(idGenerator(), displayName)
        return PeopleManagementState(state.people + ManagedPerson(person), state.groups, state.retiredGroupIds)
    }

    fun renamePerson(state: PeopleManagementState, personId: String, displayName: String): PeopleManagementState {
        val record = person(state, personId)
        val updated = record.copy(person = record.person.renamed(displayName))
        return replacePerson(state, updated)
    }

    fun deactivatePerson(state: PeopleManagementState, personId: String): PeopleManagementState {
        val record = person(state, personId)
        return if (!record.isActive) state else replacePerson(state, record.copy(isActive = false))
    }

    fun activatePerson(state: PeopleManagementState, personId: String): PeopleManagementState {
        val record = person(state, personId)
        return if (record.isActive) state else replacePerson(state, record.copy(isActive = true))
    }

    fun createGroup(
        state: PeopleManagementState,
        name: String,
        memberIds: List<String> = emptyList()
    ): PeopleManagementState {
        requirePeopleName(name)
        val members = memberIds.toList()
        require(members.size == members.toSet().size) { "Group member IDs must be unique." }
        for (id in members) require(person(state, id).isActive) { "Only active people may be added." }
        val group = PersonGroup(idGenerator(), name, members)
        return PeopleManagementState(state.people, state.groups + group, state.retiredGroupIds)
    }

    fun renameGroup(state: PeopleManagementState, groupId: String, name: String): PeopleManagementState =
        replaceGroup(state, group(state, groupId).renamed(name))

    fun addMember(state: PeopleManagementState, groupId: String, personId: String): PeopleManagementState {
        val group = group(state, groupId)
        require(person(state, personId).isActive) { "Only active people may be added." }
        require(personId !in group.memberIds) { "Person is already a group member." }
        return replaceGroup(state, PersonGroup(group.id, group.name, group.memberIds + personId))
    }

    fun removeMember(state: PeopleManagementState, groupId: String, personId: String): PeopleManagementState {
        val group = group(state, groupId)
        person(state, personId)
        require(personId in group.memberIds) { "Person is not a group member." }
        return replaceGroup(state, PersonGroup(group.id, group.name, group.memberIds - personId))
    }

    fun deleteGroup(state: PeopleManagementState, groupId: String): PeopleManagementState {
        group(state, groupId)
        return PeopleManagementState(
            state.people, state.groups.filterNot { it.id == groupId }, state.retiredGroupIds + groupId
        )
    }

    private fun person(state: PeopleManagementState, id: String): ManagedPerson =
        requireNotNull(state.findPerson(id)) { "Unknown person ID." }

    private fun group(state: PeopleManagementState, id: String): PersonGroup =
        requireNotNull(state.findGroup(id)) { "Unknown group ID." }

    private fun replacePerson(state: PeopleManagementState, updated: ManagedPerson) =
        PeopleManagementState(
            state.people.map { if (it.person.id == updated.person.id) updated else it },
            state.groups, state.retiredGroupIds
        )

    private fun replaceGroup(state: PeopleManagementState, updated: PersonGroup) =
        PeopleManagementState(
            state.people, state.groups.map { if (it.id == updated.id) updated else it }, state.retiredGroupIds
        )
}
