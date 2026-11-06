package com.example.paysnap.data.local.room.persistence

import com.example.paysnap.data.local.contract.GroupMembershipRecord
import com.example.paysnap.data.local.contract.GroupRecord
import com.example.paysnap.data.local.contract.PeopleStorageSnapshot
import com.example.paysnap.data.local.contract.PersonRecord
import com.example.paysnap.data.local.contract.RetiredGroupIdRecord
import com.example.paysnap.data.local.contract.toDomainState
import com.example.paysnap.data.local.room.entity.GroupEntity
import com.example.paysnap.data.local.room.entity.GroupMembershipEntity
import com.example.paysnap.data.local.room.entity.PersonEntity
import com.example.paysnap.data.local.room.entity.RetiredGroupIdEntity

/** Detached raw rows; conversion validates all tables, not just individual records. */
class PeopleRoomSnapshot(
    people: List<PersonEntity> = emptyList(),
    groups: List<GroupEntity> = emptyList(),
    memberships: List<GroupMembershipEntity> = emptyList(),
    retiredGroupIds: List<RetiredGroupIdEntity> = emptyList()
) {
    private val personRows = people.toList()
    private val groupRows = groups.toList()
    private val membershipRows = memberships.toList()
    private val retiredRows = retiredGroupIds.toList()

    val people: List<PersonEntity> get() = personRows.toList()
    val groups: List<GroupEntity> get() = groupRows.toList()
    val memberships: List<GroupMembershipEntity> get() = membershipRows.toList()
    val retiredGroupIds: List<RetiredGroupIdEntity> get() = retiredRows.toList()
}

/** Preserves relative list order; sparse nonnegative positions are valid. No rows are dropped. */
fun PeopleRoomSnapshot.toStorageSnapshot(): PeopleStorageSnapshot {
    val people = people
    val groups = groups
    require(people.all { it.position >= 0 } && people.map { it.position }.toSet().size == people.size) {
        "Person positions must be nonnegative and unique."
    }
    require(groups.all { it.position >= 0 } && groups.map { it.position }.toSet().size == groups.size) {
        "Group positions must be nonnegative and unique."
    }
    val snapshot = PeopleStorageSnapshot(
        people.sortedBy { it.position }.map { PersonRecord(it.id, it.displayName, it.isActive) },
        groups.sortedBy { it.position }.map { GroupRecord(it.id, it.name) },
        memberships.sortedWith(compareBy<GroupMembershipEntity> { it.groupId }.thenBy { it.memberOrder })
            .map { GroupMembershipRecord(it.groupId, it.personId, it.memberOrder) },
        retiredGroupIds.sortedBy { it.id }.map { RetiredGroupIdRecord(it.id) }
    )
    snapshot.toDomainState() // Existing constructors own identity, text and reference validation.
    return snapshot
}

/** Initial ordinal assignment only. Transition persistence preserves existing physical positions. */
fun PeopleStorageSnapshot.toRoomSnapshot(): PeopleRoomSnapshot {
    toDomainState()
    return PeopleRoomSnapshot(
        people.mapIndexed { index, row -> PersonEntity(row.id, row.displayName, row.isActive, index.toLong()) },
        groups.mapIndexed { index, row -> GroupEntity(row.id, row.name, index.toLong()) },
        memberships.map { GroupMembershipEntity(it.groupId, it.personId, it.memberOrder) },
        retiredGroupIds.map { RetiredGroupIdEntity(it.id) }
    )
}
