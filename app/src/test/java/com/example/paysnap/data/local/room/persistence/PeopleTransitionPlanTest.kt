package com.example.paysnap.data.local.room.persistence

import com.example.paysnap.data.local.contract.toDomainState
import com.example.paysnap.data.local.contract.toStorageSnapshot
import com.example.paysnap.data.local.room.entity.GroupEntity
import com.example.paysnap.data.local.room.entity.GroupMembershipEntity
import com.example.paysnap.data.local.room.entity.PersonEntity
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

class PeopleTransitionPlanTest {
    private val service = PeopleManagement { "new" }

    @Test fun identicalStructuralStateWithDifferentGroupObjectsProducesNoWrites() {
        val rows = rows()
        val current = state(rows)
        val reconstructed = current.toStorageSnapshot().toDomainState()
        assertFalse(current.groups.first() === reconstructed.groups.first())
        val plan = planPeopleTransition(rows, reconstructed, current)
        assertTrue(plan.newPeople.isEmpty() && plan.updatedPeople.isEmpty() && plan.newGroups.isEmpty())
        assertTrue(plan.renamedGroups.isEmpty() && plan.deletedGroupIds.isEmpty())
        assertTrue(plan.newRetiredIds.isEmpty() && plan.membershipReplacements.isEmpty())
    }

    @Test fun renameAndDeactivatePlanOnlyChangedFieldsWithOriginalPosition() {
        val rows = rows()
        val current = state(rows)
        val next = service.deactivatePerson(service.renamePerson(current, "a", "Updated"), "a")
        val plan = planPeopleTransition(rows, current, next)
        assertEquals(listOf(PersonEntity("a", "Updated", false, 7)), plan.updatedPeople)
        assertTrue(plan.newPeople.isEmpty())
        assertTrue(plan.membershipReplacements.isEmpty())
    }

    @Test fun newPersonAppendsAfterMaximumWithoutCompactingSparsePositions() {
        val rows = rows()
        val current = state(rows)
        val plan = planPeopleTransition(rows, current, service.createPerson(current, "New"))
        assertEquals(listOf(PersonEntity("new", "New", true, 51)), plan.newPeople)
        assertTrue(plan.updatedPeople.isEmpty())
    }

    @Test fun groupRenameKeepsParentPositionAndDoesNotRewriteMemberships() {
        val rows = rows()
        val current = state(rows)
        val plan = planPeopleTransition(rows, current, service.renameGroup(current, "g", "Renamed"))
        assertEquals(listOf(GroupEntity("g", "Renamed", 3)), plan.renamedGroups)
        assertTrue(plan.membershipReplacements.isEmpty())
    }

    @Test fun deletionRequiresRetirementAndPreservesPeople() {
        val rows = rows()
        val current = state(rows)
        val plan = planPeopleTransition(rows, current, service.deleteGroup(current, "g"))
        assertEquals(listOf("g"), plan.deletedGroupIds)
        assertEquals(listOf("g"), plan.newRetiredIds.map { it.id })
        assertTrue(plan.updatedPeople.isEmpty() && plan.newPeople.isEmpty())
        invalid { planPeopleTransition(rows, current, PeopleManagementState(current.people, current.groups.drop(1), current.retiredGroupIds)) }
    }

    @Test fun deletingLastPositionThenAppendingGroupReusesFreeTailSafely() {
        val rows = rows()
        val current = state(rows)
        val next = service.createGroup(service.deleteGroup(current, "h"), "New")
        val plan = planPeopleTransition(rows, current, next)
        assertEquals(listOf(GroupEntity("new", "New", 4)), plan.newGroups)
        assertEquals(listOf("h"), plan.deletedGroupIds)
    }

    @Test fun membershipReorderingReplacesOnlyAffectedGroupWithoutMovingParents() {
        val rows = rows()
        val current = state(rows)
        val next = service.addMember(service.removeMember(current, "g", "a"), "g", "a")
        val plan = planPeopleTransition(rows, current, next)
        assertEquals(setOf("g"), plan.membershipReplacements.keys)
        assertEquals(listOf(GroupMembershipEntity("g", "b", 0), GroupMembershipEntity("g", "a", 1)), plan.membershipReplacements["g"])
        assertTrue(plan.newGroups.isEmpty() && plan.renamedGroups.isEmpty())
    }

    @Test fun emptyingGroupProducesExplicitEmptyReplacement() {
        val rows = rows()
        val current = state(rows)
        val next = service.removeMember(service.removeMember(current, "g", "a"), "g", "b")
        val plan = planPeopleTransition(rows, current, next)
        assertEquals(emptyList<GroupMembershipEntity>(), plan.membershipReplacements["g"])
        assertTrue(plan.deletedGroupIds.isEmpty())
    }

    @Test fun inactiveExistingMemberMayRemainButCannotJoinAnotherGroup() {
        val source = rows()
        val current = service.deactivatePerson(state(source), "a")
        val rows = PeopleRoomSnapshot(source.people.map { if (it.id == "a") it.copy(isActive = false) else it },
            source.groups, source.memberships, source.retiredGroupIds)
        planPeopleTransition(rows, current, service.renamePerson(current, "a", "Archived"))
        val groups = listOf(current.groups.first(), PersonGroup("h", "Other", listOf("a")))
        invalid { planPeopleTransition(rows, current, PeopleManagementState(current.people, groups, current.retiredGroupIds)) }
    }

    @Test fun newGroupCannotContainInactivePerson() {
        val original = rows()
        val rows = PeopleRoomSnapshot(original.people.map { it.copy(isActive = false) }, original.groups, original.memberships, original.retiredGroupIds)
        val current = state(rows)
        val next = PeopleManagementState(current.people, current.groups + PersonGroup("new", "New", listOf("a")), current.retiredGroupIds)
        invalid { planPeopleTransition(rows, current, next) }
    }

    @Test fun hardDeletionAndRetiredIdLossAreRejectedBeforeAnyPlanIsReturned() {
        val rows = rows()
        val current = state(rows)
        invalid { planPeopleTransition(rows, current, PeopleManagementState(emptyList(), emptyList(), setOf("retired", "g", "h"))) }
        invalid { planPeopleTransition(rows, current, PeopleManagementState(current.people, current.groups)) }
    }

    @Test fun existingParentReorderingAndInsertionBeforeExistingPeopleAreRejected() {
        val rows = rows()
        val current = state(rows)
        invalid { planPeopleTransition(rows, current, PeopleManagementState(current.people.reversed(), current.groups, current.retiredGroupIds)) }
        invalid { planPeopleTransition(rows, current, PeopleManagementState(current.people, current.groups.reversed(), current.retiredGroupIds)) }
        invalid { planPeopleTransition(rows, current, PeopleManagementState(listOf(ManagedPerson(Person("new", "New"))) + current.people,
            current.groups, current.retiredGroupIds)) }
    }

    @Test fun staleNameMembershipStatusOrderOrRetiredSetProducesExplicitConflict() {
        val rows = rows()
        val current = state(rows)
        val stale = listOf(
            service.renamePerson(current, "a", "Stale"), service.deactivatePerson(current, "b"),
            service.removeMember(current, "g", "a"),
            PeopleManagementState(current.people.reversed(), current.groups, current.retiredGroupIds),
            PeopleManagementState(current.people, current.groups, setOf("another"))
        )
        for (expected in stale) assertThrows(PeopleStateConflictException::class.java) { planPeopleTransition(rows, expected, current) }
    }

    @Test fun retiredSetIterationOrderIsNotAConflict() {
        val source = rows()
        val current = PeopleManagementState(state(source).people, state(source).groups, linkedSetOf("z", "retired"))
        val rows = current.toStorageSnapshot().toRoomSnapshot()
        val expected = PeopleManagementState(current.people, current.groups, linkedSetOf("retired", "z"))
        assertTrue(planPeopleTransition(rows, expected, current).newRetiredIds.isEmpty())
    }

    @Test fun longMaxPositionAllowsUpdatesButRejectsNewPersonWithoutOverflow() {
        val source = rows()
        val rows = PeopleRoomSnapshot(source.people.map { if (it.id == "b") it.copy(position = Long.MAX_VALUE) else it },
            source.groups, source.memberships, source.retiredGroupIds)
        val current = state(rows)
        assertEquals(7L, planPeopleTransition(rows, current, service.renamePerson(current, "a", "Name")).updatedPeople.single().position)
        assertThrows(ArithmeticException::class.java) { planPeopleTransition(rows, current, service.createPerson(current, "New")) }
    }

    @Test fun appendingAtExactLongMaxSucceedsButSecondAppendFailsAtomically() {
        val rows = PeopleRoomSnapshot(listOf(PersonEntity("a", "Name", true, Long.MAX_VALUE - 1)))
        val current = state(rows)
        val next = service.createPerson(current, "New")
        assertEquals(Long.MAX_VALUE, planPeopleTransition(rows, current, next).newPeople.single().position)
        val twice = PeopleManagement { "second" }.createPerson(next, "Second")
        assertThrows(ArithmeticException::class.java) { planPeopleTransition(rows, current, twice) }
        assertEquals(Long.MAX_VALUE - 1, rows.people.single().position)
    }

    @Test fun deletingOnlyLongMaxGroupAllowsNewGroupAtZero() {
        val rows = PeopleRoomSnapshot(groups = listOf(GroupEntity("g", "Old", Long.MAX_VALUE)))
        val current = state(rows)
        val next = service.createGroup(service.deleteGroup(current, "g"), "New")
        assertEquals(0L, planPeopleTransition(rows, current, next).newGroups.single().position)
    }

    @Test fun groupAppendOverflowRejectsPlanWithoutMutatingSnapshot() {
        val rows = PeopleRoomSnapshot(groups = listOf(GroupEntity("g", "Old", Long.MAX_VALUE)))
        val current = state(rows)
        assertThrows(ArithmeticException::class.java) { planPeopleTransition(rows, current, service.createGroup(current, "New")) }
        assertEquals("g", rows.groups.single().id)
    }

    @Test fun deletedGroupCannotBeReboundToPersonIdWithoutRequiredRetirement() {
        val rows = rows()
        val current = state(rows)
        val next = PeopleManagementState(current.people + ManagedPerson(Person("g", "Imposter")),
            current.groups.filterNot { it.id == "g" }, current.retiredGroupIds)
        invalid { planPeopleTransition(rows, current, next) }
    }

    private fun rows() = PeopleRoomSnapshot(
        listOf(PersonEntity("a", "Ahmet", true, 7), PersonEntity("b", "Mehmet", true, 50)),
        listOf(GroupEntity("g", "Group", 3), GroupEntity("h", "Other", 90)),
        listOf(GroupMembershipEntity("g", "a", 4), GroupMembershipEntity("g", "b", 10)),
        listOf(com.example.paysnap.data.local.room.entity.RetiredGroupIdEntity("retired"))
    )

    private fun state(rows: PeopleRoomSnapshot) = rows.toStorageSnapshot().toDomainState()
    private fun invalid(block: () -> Unit) { assertThrows(IllegalArgumentException::class.java, block) }
}
