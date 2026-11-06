package com.example.paysnap.data.local.room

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
import com.example.paysnap.domain.calculator.BillSplitCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Value/projection tests only: no SQLite connection or production read/write adapter. */
class RoomEntityContractTest {
    @Test fun personRenameAndDeactivationCopiesKeepIdentityAndLongPosition() {
        val original = PersonEntity("Case-İ", "Çağrı", true, Int.MAX_VALUE.toLong() + 1)
        val renamed = original.copy(displayName = "Yeni Ad")
        val inactive = renamed.copy(isActive = false)
        assertEquals(original.id, inactive.id)
        assertEquals(original.position, inactive.position)
        assertEquals("Yeni Ad", inactive.displayName)
        assertFalse(inactive.isActive)
        assertTrue(original.isActive)
        assertEquals("Çağrı", original.displayName)
        assertEquals(original.displayName, original.copy(id = "other-id", position = Long.MAX_VALUE).displayName)
    }

    @Test fun groupRenameKeepsIdentityPositionAndSupportsEmptyDraftProjection() {
        val original = GroupEntity("draft", "Friends", Long.MAX_VALUE)
        val renamed = original.copy(name = "Renamed")
        assertEquals(original.id, renamed.id)
        assertEquals(original.position, renamed.position)
        val state = PeopleStorageSnapshot(groups = listOf(GroupRecord(renamed.id, renamed.name))).toDomainState()
        assertEquals("Renamed", state.groups.single().name)
        assertTrue(state.participantsForGroup("draft").isEmpty())
        assertEquals("Friends", original.name)
    }

    @Test fun orderedEntityProjectionRestoresAllListsMembershipsRetiredIdsAndFinancialIdentity() {
        val people = listOf(
            PersonEntity("a", "Same", true, 50L),
            PersonEntity("b", "Same", true, 7L),
            PersonEntity("c", "Ayşe", true, Int.MAX_VALUE.toLong() + 1)
        )
        val groups = listOf(GroupEntity("g", "Friends", 90L), GroupEntity("draft", "Friends", 3L))
        val memberships = listOf(
            GroupMembershipEntity("g", "a", Int.MAX_VALUE),
            GroupMembershipEntity("g", "c", 11),
            GroupMembershipEntity("g", "b", 2)
        )
        val retired = RetiredGroupIdEntity("deleted")
        // Simulates the explicitly ordered projection a future DAO/adapter must provide.
        val snapshot = PeopleStorageSnapshot(
            people.sortedBy { it.position }.map { PersonRecord(it.id, it.displayName, it.isActive) },
            groups.sortedBy { it.position }.map { GroupRecord(it.id, it.name) },
            memberships.map { GroupMembershipRecord(it.groupId, it.personId, it.memberOrder) },
            listOf(RetiredGroupIdRecord(retired.id))
        )
        val restored = snapshot.toDomainState()
        assertEquals(listOf("b", "a", "c"), restored.people.map { it.person.id })
        assertEquals(listOf("draft", "g"), restored.groups.map { it.id })
        assertEquals(listOf("b", "c", "a"), restored.findGroup("g")!!.memberIds)
        assertEquals(setOf("deleted"), restored.retiredGroupIds)
        val shares = BillSplitCalculator.splitEqually(10_000L, restored.participantsForGroup("g"))
        assertEquals(listOf("b", "c", "a"), shares.map { it.participant.id })
        assertEquals(listOf(3_334L, 3_333L, 3_333L), shares.map { it.amountKurus })
    }

    @Test fun inactiveEntityProjectionRetainsRecordAndMembershipButBlocksNewGroupCalculation() {
        val entity = PersonEntity("a", "Ahmet", false, 0L)
        val membership = GroupMembershipEntity("g", entity.id, 0)
        val state = PeopleStorageSnapshot(
            listOf(PersonRecord(entity.id, entity.displayName, entity.isActive)),
            listOf(GroupRecord("g", "Group")),
            listOf(GroupMembershipRecord(membership.groupId, membership.personId, membership.memberOrder))
        ).toDomainState()
        assertEquals(1, state.people.size)
        assertFalse(state.findPerson(entity.id)!!.isActive)
        assertEquals(listOf(entity.id), state.groups.single().memberIds)
        assertThrows(IllegalArgumentException::class.java) { state.participantsForGroup("g") }
    }
}
