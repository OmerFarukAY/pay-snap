package com.example.paysnap.data.local.contract

import com.example.paysnap.domain.people.ManagedPerson
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.domain.people.Person
import com.example.paysnap.domain.people.PersonGroup

/** Exports all people, including inactive ones, and retains every retired group ID. */
fun PeopleManagementState.toStorageSnapshot(): PeopleStorageSnapshot {
    val sourceGroups = groups
    return PeopleStorageSnapshot(
        people = people.map { PersonRecord(it.person.id, it.person.displayName, it.isActive) },
        groups = sourceGroups.map { GroupRecord(it.id, it.name) },
        memberships = sourceGroups.flatMap { group ->
            group.memberIds.mapIndexed { index, personId -> GroupMembershipRecord(group.id, personId, index) }
        },
        retiredGroupIds = retiredGroupIds.map { RetiredGroupIdRecord(it) }
    )
}

/**
 * Validates a complete raw snapshot atomically. No row is silently dropped, deduplicated
 * or reassigned. Domain constructors remain the authority for text and identity rules.
 * Cross-table identity/reference checks here are NOT SQL constraints or transactions.
 * @throws IllegalArgumentException if any record, membership or identity is invalid.
 */
fun PeopleStorageSnapshot.toDomainState(): PeopleManagementState {
    val sourcePeople = people
    val sourceGroups = groups
    val sourceMemberships = memberships
    val sourceRetired = retiredGroupIds
    val people = sourcePeople.map { ManagedPerson(Person(it.id, it.displayName), it.isActive) }
    val personIds = people.map { it.person.id }.toSet()
    val groupIds = sourceGroups.map { it.id }.toSet()
    val memberKeys = HashSet<Pair<String, String>>()
    val orderKeys = HashSet<Pair<String, Int>>()
    for (membership in sourceMemberships) {
        require(membership.groupId in groupIds) { "Membership references a missing group." }
        require(membership.personId in personIds) { "Membership references a missing person." }
        require(membership.memberOrder >= 0) { "Membership order must be nonnegative." }
        require(memberKeys.add(membership.groupId to membership.personId)) { "Duplicate group membership." }
        require(orderKeys.add(membership.groupId to membership.memberOrder)) { "Duplicate membership order." }
    }
    val membershipsByGroup = sourceMemberships.groupBy { it.groupId }
    val groups = sourceGroups.map { group ->
        val members = membershipsByGroup[group.id].orEmpty()
            .sortedBy { it.memberOrder }.map { it.personId }
        PersonGroup(group.id, group.name, members)
    }
    val retired = sourceRetired.map { it.id }
    require(retired.size == retired.toSet().size) { "Duplicate retired group ID." }
    return PeopleManagementState(people, groups, retired.toSet())
}
