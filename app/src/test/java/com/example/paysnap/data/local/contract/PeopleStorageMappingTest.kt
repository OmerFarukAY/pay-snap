package com.example.paysnap.data.local.contract

import com.example.paysnap.domain.calculator.BillSplitCalculator
import com.example.paysnap.domain.people.ManagedPerson
import com.example.paysnap.domain.people.PeopleManagement
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.domain.people.Person
import com.example.paysnap.domain.people.PersonGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleStorageMappingTest {
    @Test fun personIdentityAndDisplayNameRoundTripExactly() {
        val person = Person("Case-İ-01", "Çağrı Öztürk")
        val state = PeopleManagementState(listOf(ManagedPerson(person)))
        val exported = state.toStorageSnapshot()
        assertEquals(PersonRecord(person.id, person.displayName, true), exported.people.single())
        assertEquals(person, exported.toDomainState().activePeople.single())
    }

    @Test fun inactivePersonAndMembershipAreRestoredWithoutPhysicalDeletion() {
        val state = PeopleManagement().deactivatePerson(seed(), "b")
        val restored = state.toStorageSnapshot().toDomainState()
        assertEquals(3, restored.people.size)
        assertFalse(restored.findPerson("b")!!.isActive)
        assertEquals(listOf("b", "a", "c"), restored.findGroup("g")!!.memberIds)
        invalid { restored.participantsForGroup("g") }
    }

    @Test fun sameDisplayNamesRemainDifferentRecords() {
        val snapshot = PeopleStorageSnapshot(people = listOf(
            PersonRecord("a", "Same", true), PersonRecord("b", "Same", true)
        ))
        assertEquals(listOf("a", "b"), snapshot.toDomainState().activePeople.map { it.id })
    }

    @Test fun renamingPersonBeforeExportKeepsIdentityAndOriginalSnapshot() {
        val state = seed()
        val before = state.toStorageSnapshot()
        val renamed = PeopleManagement().renamePerson(state, "a", "Updated").toStorageSnapshot()
        assertEquals("a", renamed.people.first().id)
        assertEquals("Updated", renamed.toDomainState().findPerson("a")!!.person.displayName)
        assertEquals("Ahmet", before.people.first().displayName)
    }

    @Test fun groupIdNameAndExplicitMembershipOrderRoundTrip() {
        val snapshot = seed().toStorageSnapshot()
        assertEquals(GroupRecord("g", "Friends"), snapshot.groups.single())
        assertEquals(listOf(
            GroupMembershipRecord("g", "b", 0), GroupMembershipRecord("g", "a", 1),
            GroupMembershipRecord("g", "c", 2)
        ), snapshot.memberships)
        val group = snapshot.toDomainState().groups.single()
        assertEquals("g", group.id)
        assertEquals("Friends", group.name)
        assertEquals(listOf("b", "a", "c"), group.memberIds)
    }

    @Test fun emptyDraftGroupIsRestored() {
        val state = PeopleStorageSnapshot(groups = listOf(GroupRecord("g", "Draft"))).toDomainState()
        assertEquals("g", state.groups.single().id)
        assertTrue(state.participantsForGroup("g").isEmpty())
    }

    @Test fun manyMembersRestoreByOrderRatherThanInputRowOrder() {
        val people = List(100) { PersonRecord("p-$it", "Person $it", true) }
        val members = people.mapIndexed { index, p -> GroupMembershipRecord("g", p.id, index) }
        val restored = PeopleStorageSnapshot(people, listOf(GroupRecord("g", "Many")), members.reversed()).toDomainState()
        assertEquals(people.map { it.id }, restored.groups.single().memberIds)
    }

    @Test fun sparseMembershipOrdersAreAcceptedWithoutChangingSequence() {
        val snapshot = raw(listOf(GroupMembershipRecord("g", "a", Int.MAX_VALUE), GroupMembershipRecord("g", "b", 7)))
        assertEquals(listOf("b", "a"), snapshot.toDomainState().groups.single().memberIds)
    }

    @Test fun duplicateMembershipIsRejectedEvenWithDifferentOrder() {
        invalid { raw(listOf(GroupMembershipRecord("g", "a", 0), GroupMembershipRecord("g", "a", 1))).toDomainState() }
    }

    @Test fun twoMembersCannotOccupySameGroupOrder() {
        invalid { raw(listOf(GroupMembershipRecord("g", "a", 0), GroupMembershipRecord("g", "b", 0))).toDomainState() }
    }

    @Test fun negativeMembershipOrderIsRejected() {
        invalid { raw(listOf(GroupMembershipRecord("g", "a", -1))).toDomainState() }
    }

    @Test fun missingPersonReferenceIsNotDropped() {
        invalid { raw(listOf(GroupMembershipRecord("g", "missing", 0))).toDomainState() }
    }

    @Test fun missingGroupReferenceIsNotDropped() {
        invalid { raw(listOf(GroupMembershipRecord("missing", "a", 0))).toDomainState() }
    }

    @Test fun samePersonCanBelongToDifferentGroupsAtSameOrder() {
        val snapshot = PeopleStorageSnapshot(raw().people,
            listOf(GroupRecord("g", "One"), GroupRecord("h", "Two")),
            listOf(GroupMembershipRecord("g", "a", 0), GroupMembershipRecord("h", "a", 0)))
        assertEquals(listOf(listOf("a"), listOf("a")), snapshot.toDomainState().groups.map { it.memberIds })
    }

    @Test fun retiredIdsSurviveRoundTripAndStillPreventReuse() {
        val restored = seed().toStorageSnapshot().toDomainState()
        assertEquals(setOf("retired"), restored.retiredGroupIds)
        invalid { PeopleManagement { "retired" }.createGroup(restored, "Reused") }
        invalid { PeopleManagement { "retired" }.createPerson(restored, "Reused") }
    }

    @Test fun duplicateRetiredRowsAreRejectedInsteadOfDeduplicated() {
        invalid { PeopleStorageSnapshot(retiredGroupIds = listOf(RetiredGroupIdRecord("r"), RetiredGroupIdRecord("r"))).toDomainState() }
    }

    @Test fun liveAndRetiredGroupIdentityCollisionIsRejected() {
        invalid { PeopleStorageSnapshot(groups = listOf(GroupRecord("g", "Group")),
            retiredGroupIds = listOf(RetiredGroupIdRecord("g"))).toDomainState() }
    }

    @Test fun personAndGroupOrRetiredIdentityCollisionsAreRejected() {
        val people = listOf(PersonRecord("same", "Name", true))
        invalid { PeopleStorageSnapshot(people, listOf(GroupRecord("same", "Group"))).toDomainState() }
        invalid { PeopleStorageSnapshot(people, retiredGroupIds = listOf(RetiredGroupIdRecord("same"))).toDomainState() }
    }

    @Test fun duplicatePersonAndGroupRowsAreRejected() {
        val person = PersonRecord("a", "Name", true)
        invalid { PeopleStorageSnapshot(listOf(person, person.copy(displayName = "Other"))).toDomainState() }
        val group = GroupRecord("g", "Group")
        invalid { PeopleStorageSnapshot(groups = listOf(group, group.copy(name = "Other"))).toDomainState() }
    }

    @Test fun invalidPersonTextIsRejectedWithoutNormalization() {
        for (person in listOf(PersonRecord(" ", "Name", true), PersonRecord("a b", "Name", true),
            PersonRecord("a", " Name ", true), PersonRecord("a", "A\nB", false))) {
            invalid { PeopleStorageSnapshot(listOf(person)).toDomainState() }
        }
    }

    @Test fun invalidGroupAndRetiredTextIsRejected() {
        for (group in listOf(GroupRecord("g", " "), GroupRecord("g ", "Name"), GroupRecord("g", "Name\t"))) {
            invalid { PeopleStorageSnapshot(groups = listOf(group)).toDomainState() }
        }
        invalid { PeopleStorageSnapshot(retiredGroupIds = listOf(RetiredGroupIdRecord("bad id"))).toDomainState() }
    }

    @Test fun mutableInputsAndOutputsCannotChangeStorageOrRestoredState() {
        val people = raw().people.toMutableList()
        val groups = raw().groups.toMutableList()
        val members = mutableListOf(GroupMembershipRecord("g", "a", 0))
        val retired = mutableListOf(RetiredGroupIdRecord("retired"))
        val snapshot = PeopleStorageSnapshot(people, groups, members, retired)
        val restored = snapshot.toDomainState()
        people.clear()
        groups.clear()
        members.clear()
        retired.clear()
        attemptMutation { (snapshot.people as MutableList).clear() }
        attemptMutation { (snapshot.groups as MutableList).clear() }
        attemptMutation { (snapshot.memberships as MutableList).clear() }
        attemptMutation { (snapshot.retiredGroupIds as MutableList).clear() }
        assertEquals(2, snapshot.people.size)
        assertEquals(listOf("a"), snapshot.toDomainState().groups.single().memberIds)
        assertEquals(listOf("a"), restored.groups.single().memberIds)
        assertEquals(setOf("retired"), restored.retiredGroupIds)
    }

    @Test fun financialParticipantIdsAndRoundingSurviveStorageRoundTrip() {
        val original = seed()
        val restored = original.toStorageSnapshot().toDomainState()
        val old = BillSplitCalculator.splitEqually(10_000L, original.participantsForGroup("g"))
        val fresh = BillSplitCalculator.splitEqually(10_000L, restored.participantsForGroup("g"))
        assertEquals(old, fresh)
        assertEquals(listOf("b", "a", "c"), fresh.map { it.participant.id })
        assertEquals(listOf(3_334L, 3_333L, 3_333L), fresh.map { it.amountKurus })
    }

    @Test fun peopleAndGroupListOrderArePreservedAcrossRepeatedConversions() {
        val initial = seed()
        val original = PeopleManagementState(initial.people.reversed(),
            listOf(PersonGroup("z", "Empty first"), initial.groups.single()), initial.retiredGroupIds)
        val expected = original.toStorageSnapshot()
        var current = original
        repeat(10) {
            current = current.toStorageSnapshot().toDomainState()
            val snapshot = current.toStorageSnapshot()
            assertEquals(expected.people, snapshot.people)
            assertEquals(expected.groups, snapshot.groups)
            assertEquals(expected.memberships, snapshot.memberships)
            assertEquals(expected.retiredGroupIds, snapshot.retiredGroupIds)
        }
    }

    @Test fun membershipRowPermutationsProduceIdenticalDomainState() {
        val memberships = seed().toStorageSnapshot().memberships
        for (rows in listOf(memberships, memberships.reversed(), memberships.drop(1) + memberships.take(1))) {
            val restored = PeopleStorageSnapshot(seed().toStorageSnapshot().people,
                listOf(GroupRecord("g", "Friends")), rows).toDomainState()
            assertEquals(listOf("b", "a", "c"), restored.groups.single().memberIds)
        }
    }

    @Test fun deletedGroupExportsTombstoneAndPreservesPeople() {
        val deleted = PeopleManagement().deleteGroup(seed(), "g").toStorageSnapshot()
        assertTrue(deleted.groups.isEmpty())
        assertTrue(deleted.memberships.isEmpty())
        assertEquals(3, deleted.people.size)
        assertEquals(setOf("g", "retired"), deleted.toDomainState().retiredGroupIds)
    }

    @Test fun failedRestoreLeavesRawSnapshotAndPreviousFinancialResultUnchanged() {
        val original = seed()
        val shares = BillSplitCalculator.splitEqually(1L, original.participantsForGroup("g"))
        val invalidRows = raw(listOf(GroupMembershipRecord("g", "missing", 0)))
        val before = invalidRows.memberships
        invalid { invalidRows.toDomainState() }
        assertEquals(before, invalidRows.memberships)
        assertEquals(listOf(1L, 0L, 0L), shares.map { it.amountKurus })
        assertEquals(3, original.people.size)
    }

    @Test fun emptySnapshotRestoresEmptyDirectory() {
        val state = PeopleStorageSnapshot().toDomainState()
        assertTrue(state.people.isEmpty())
        assertTrue(state.groups.isEmpty())
        assertTrue(state.retiredGroupIds.isEmpty())
    }

    private fun seed() = PeopleManagementState(
        listOf(ManagedPerson(Person("a", "Ahmet")), ManagedPerson(Person("b", "Mehmet")), ManagedPerson(Person("c", "Ayşe"))),
        listOf(PersonGroup("g", "Friends", listOf("b", "a", "c"))), setOf("retired")
    )

    private fun raw(memberships: List<GroupMembershipRecord> = emptyList()) = PeopleStorageSnapshot(
        listOf(PersonRecord("a", "Ahmet", true), PersonRecord("b", "Mehmet", true)),
        listOf(GroupRecord("g", "Group")), memberships
    )

    private fun attemptMutation(block: () -> Unit) {
        try {
            block()
        } catch (_: UnsupportedOperationException) {
            // Rejecting mutation is safe; a detached mutable copy is safe as well.
        } catch (_: ClassCastException) {
            // Kotlin read-only collections may reject the mutable cast.
        }
    }

    private fun invalid(block: () -> Unit) { assertThrows(IllegalArgumentException::class.java, block) }
}
