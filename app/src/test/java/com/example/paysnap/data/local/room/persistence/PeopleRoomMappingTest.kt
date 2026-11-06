package com.example.paysnap.data.local.room.persistence

import com.example.paysnap.data.local.contract.GroupMembershipRecord
import com.example.paysnap.data.local.contract.PeopleStorageSnapshot
import com.example.paysnap.data.local.contract.PersonRecord
import com.example.paysnap.data.local.contract.toDomainState
import com.example.paysnap.data.local.contract.toStorageSnapshot
import com.example.paysnap.data.local.room.entity.GroupEntity
import com.example.paysnap.data.local.room.entity.GroupMembershipEntity
import com.example.paysnap.data.local.room.entity.PersonEntity
import com.example.paysnap.data.local.room.entity.RetiredGroupIdEntity
import com.example.paysnap.domain.calculator.BillSplitCalculator
import com.example.paysnap.domain.people.ManagedPerson
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.domain.people.Person
import com.example.paysnap.domain.people.PersonGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleRoomMappingTest {
    @Test fun domainRoundTripPreservesEveryFieldOrderAndFinancialIdentity() {
        val original = state()
        val rows = original.toStorageSnapshot().toRoomSnapshot()
        assertEquals(listOf(0L, 1L), rows.people.map { it.position })
        assertEquals(listOf(0L, 1L), rows.groups.map { it.position })
        val restored = rows.toStorageSnapshot().toDomainState()
        assertTrue(samePeopleState(original, restored))
        assertEquals(listOf("b", "a"), restored.groups.first().memberIds)
        assertEquals(BillSplitCalculator.splitEqually(101L, original.participantsForGroup("g")),
            BillSplitCalculator.splitEqually(101L, restored.participantsForGroup("g")))
    }

    @Test fun unorderedSparseRowsRestoreByExplicitPositionsIncludingLongMaxValue() {
        val rows = PeopleRoomSnapshot(
            listOf(PersonEntity("a", "Same", true, Long.MAX_VALUE), PersonEntity("b", "Same", false, 7)),
            listOf(GroupEntity("g", "Group", 90), GroupEntity("draft", "Group", 2)),
            listOf(GroupMembershipEntity("g", "a", Int.MAX_VALUE), GroupMembershipEntity("g", "b", 4)),
            listOf(RetiredGroupIdEntity("retired"))
        )
        val restored = rows.toStorageSnapshot().toDomainState()
        assertEquals(listOf("b", "a"), restored.people.map { it.person.id })
        assertFalse(restored.people.first().isActive)
        assertEquals(listOf("draft", "g"), restored.groups.map { it.id })
        assertEquals(listOf("b", "a"), restored.findGroup("g")!!.memberIds)
        assertEquals(setOf("retired"), restored.retiredGroupIds)
    }

    @Test fun emptySnapshotAndSharedMembershipAcrossGroupsRoundTrip() {
        assertTrue(PeopleRoomSnapshot().toStorageSnapshot().toDomainState().people.isEmpty())
        val original = state()
        val groups = original.groups + PersonGroup("other", "Other", listOf("a"))
        val next = PeopleManagementState(original.people, groups, original.retiredGroupIds)
        assertTrue(samePeopleState(next, next.toStorageSnapshot().toRoomSnapshot().toStorageSnapshot().toDomainState()))
    }

    @Test fun negativeAndDuplicatePersonOrGroupPositionsAreRejected() {
        val p = PersonEntity("a", "Name", true, 0)
        val g = GroupEntity("g", "Group", 0)
        invalid { PeopleRoomSnapshot(listOf(p.copy(position = -1))).toStorageSnapshot() }
        invalid { PeopleRoomSnapshot(listOf(p, p.copy(id = "b"))).toStorageSnapshot() }
        invalid { PeopleRoomSnapshot(groups = listOf(g.copy(position = -1))).toStorageSnapshot() }
        invalid { PeopleRoomSnapshot(groups = listOf(g, g.copy(id = "h"))).toStorageSnapshot() }
    }

    @Test fun duplicateIdsAndCrossTableCollisionsAreNeverSilentlyDeduplicated() {
        val p = PersonEntity("a", "Name", true, 0)
        invalid { PeopleRoomSnapshot(listOf(p, p.copy(position = 1))).toStorageSnapshot() }
        invalid { PeopleRoomSnapshot(listOf(p), listOf(GroupEntity("a", "Group", 0))).toStorageSnapshot() }
        invalid { PeopleRoomSnapshot(listOf(p), retiredGroupIds = listOf(RetiredGroupIdEntity("a"))).toStorageSnapshot() }
        invalid { PeopleRoomSnapshot(groups = listOf(GroupEntity("g", "Group", 0)),
            retiredGroupIds = listOf(RetiredGroupIdEntity("g"))).toStorageSnapshot() }
        invalid { PeopleRoomSnapshot(retiredGroupIds = listOf(RetiredGroupIdEntity("r"), RetiredGroupIdEntity("r"))).toStorageSnapshot() }
    }

    @Test fun missingReferencesAndInvalidMembershipOrdersAreRejected() {
        val original = state().toStorageSnapshot().toRoomSnapshot()
        val cases = listOf(
            listOf(GroupMembershipEntity("missing", "a", 0)),
            listOf(GroupMembershipEntity("g", "missing", 0)),
            listOf(GroupMembershipEntity("g", "a", -1)),
            listOf(GroupMembershipEntity("g", "a", 0), GroupMembershipEntity("g", "b", 0)),
            listOf(GroupMembershipEntity("g", "a", 0), GroupMembershipEntity("g", "a", 1))
        )
        for (members in cases) invalid { PeopleRoomSnapshot(original.people, original.groups, members).toStorageSnapshot() }
    }

    @Test fun invalidTextAndStorageInputAreRejectedWithoutRepairingThem() {
        val p = PersonEntity("a", " Name ", true, 0)
        invalid { PeopleRoomSnapshot(listOf(p)).toStorageSnapshot() }
        assertEquals(" Name ", p.displayName)
        val storage = PeopleStorageSnapshot(listOf(PersonRecord("a", "Name", true)),
            memberships = listOf(GroupMembershipRecord("missing", "a", 0)))
        invalid { storage.toRoomSnapshot() }
        assertEquals(1, storage.memberships.size)
    }

    @Test fun snapshotDetachesMutableInputsAndGetterResults() {
        val source = state().toStorageSnapshot().toRoomSnapshot()
        val people = source.people.toMutableList()
        val groups = source.groups.toMutableList()
        val members = source.memberships.toMutableList()
        val retired = source.retiredGroupIds.toMutableList()
        val rows = PeopleRoomSnapshot(people, groups, members, retired)
        people.clear()
        groups.clear()
        members.clear()
        retired.clear()
        for (output in listOf(rows.people, rows.groups, rows.memberships, rows.retiredGroupIds)) {
            try { (output as MutableList).clear() } catch (_: UnsupportedOperationException) {
                // An immutable copy also protects the owner.
            } catch (_: ClassCastException) {
                // Kotlin read-only collection implementations can reject the cast.
            }
        }
        assertTrue(samePeopleState(state(), rows.toStorageSnapshot().toDomainState()))
    }

    private fun state() = PeopleManagementState(
        listOf(ManagedPerson(Person("a", "Ahmet")), ManagedPerson(Person("b", "Mehmet"))),
        listOf(PersonGroup("g", "Group", listOf("b", "a")), PersonGroup("draft", "Draft")), setOf("retired")
    )

    private fun invalid(block: () -> Unit) { assertThrows(IllegalArgumentException::class.java, block) }
}
