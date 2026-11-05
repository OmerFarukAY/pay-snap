package com.example.paysnap.domain.people

import com.example.paysnap.domain.calculator.BillAdjustmentCalculator
import com.example.paysnap.domain.calculator.BillSplitCalculator
import com.example.paysnap.domain.calculator.ItemAssignmentCalculator
import com.example.paysnap.domain.calculator.ItemAssignmentState
import com.example.paysnap.domain.calculator.SplitLineItem
import java.util.Locale
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleManagementTest {
    private val ahmet = Person("a", "Ahmet")
    private val ipek = Person("b", "İpek")
    private val isik = Person("c", "Işık")
    private val manager = PeopleManagement { "new-id" }

    @Test fun createPersonAddsActiveRecordWithoutChangingInput() {
        val before = seed()
        val after = manager.createPerson(before, "Ayşe")
        assertEquals(Person("new-id", "Ayşe"), after.findPerson("new-id")!!.person)
        assertTrue(after.findPerson("new-id")!!.isActive)
        assertNull(before.findPerson("new-id"))
        assertEquals(listOf("a", "b", "c", "new-id"), after.activePeople.map { it.id })
    }

    @Test fun sameNamePeopleHaveDifferentGeneratedIds() {
        val service = sequenceManager()
        val first = service.createPerson(PeopleManagementState(), "Same")
        val second = service.createPerson(first, "Same")
        assertEquals(listOf("generated-1", "generated-2"), second.activePeople.map { it.id })
        assertEquals(listOf("Same", "Same"), second.activePeople.map { it.displayName })
    }

    @Test fun duplicatePersonIdIsRejected() {
        invalid { PeopleManagement { "a" }.createPerson(seed(), "Another") }
    }

    @Test fun renamePersonPreservesIdMembershipAndOriginalValue() {
        val before = seed()
        val after = manager.renamePerson(before, "a", "Ahmet Yılmaz")
        assertEquals("a", after.findPerson("a")!!.person.id)
        assertEquals("Ahmet Yılmaz", after.findPerson("a")!!.person.displayName)
        assertEquals("Ahmet", before.findPerson("a")!!.person.displayName)
        assertEquals(before.findGroup("g")!!.memberIds, after.findGroup("g")!!.memberIds)
    }

    @Test fun activePeopleAreListedInInsertionOrder() {
        val after = manager.deactivatePerson(seed(), "b")
        assertEquals(listOf("a", "c"), after.activePeople.map { it.id })
        assertEquals(3, after.people.size)
    }

    @Test fun findByIdIncludesInactiveRecordsAndReturnsNullForUnknown() {
        val after = manager.deactivatePerson(seed(), "a")
        assertEquals(ahmet, after.findPerson("a")!!.person)
        assertFalse(after.findPerson("a")!!.isActive)
        assertNull(after.findPerson("missing"))
    }

    @Test fun nameSearchIsLiteralCaseInsensitiveSubstring() {
        assertEquals(listOf(ahmet), seed().searchPeople("hMe"))
        assertEquals(emptyList<Person>(), seed().searchPeople(".*"))
    }

    @Test fun turkishDottedIIsHandledCorrectly() {
        assertEquals(listOf(ipek), seed().searchPeople("ipek"))
        assertEquals(listOf(ipek), seed().searchPeople("İPEK"))
    }

    @Test fun turkishDotlessIAndDiacriticsRemainDistinct() {
        assertEquals(listOf(isik), seed().searchPeople("ışık"))
        assertEquals(listOf(isik), seed().searchPeople("IŞIK"))
        assertEquals(emptyList<Person>(), seed().searchPeople("isik"))
    }

    @Test fun searchTrimsQueryWithoutChangingRecordsOrIds() {
        val before = seed()
        assertEquals(listOf(ipek), before.searchPeople("  ipek  "))
        assertEquals("b", before.findPerson("b")!!.person.id)
        assertEquals("İpek", before.findPerson("b")!!.person.displayName)
    }

    @Test fun searchExcludesInactivePeople() {
        assertEquals(emptyList<Person>(), manager.deactivatePerson(seed(), "a").searchPeople("ahmet"))
    }

    @Test fun deactivatePreservesIdentityRecordAndMembership() {
        val before = seed()
        val after = manager.deactivatePerson(before, "a")
        assertEquals(ahmet, after.findPerson("a")!!.person)
        assertEquals(listOf("a", "b"), after.findGroup("g")!!.memberIds)
        assertTrue(before.findPerson("a")!!.isActive)
    }

    @Test fun reactivateRestoresActiveListingWithoutMovingRecord() {
        val after = manager.activatePerson(manager.deactivatePerson(seed(), "a"), "a")
        assertEquals(listOf("a", "b", "c"), after.activePeople.map { it.id })
        assertEquals(listOf("a", "b"), after.findGroup("g")!!.memberIds)
    }

    @Test fun inactivePersonCannotBeAddedToGroup() {
        val after = manager.deactivatePerson(seed(), "c")
        invalid { manager.addMember(after, "g", "c") }
    }

    @Test fun createGroupUsesGeneratedIdAndValidatesInitialMembers() {
        val after = manager.createGroup(seed(), "Work", listOf("c", "a"))
        assertEquals("Work", after.findGroup("new-id")!!.name)
        assertEquals(listOf("c", "a"), after.findGroup("new-id")!!.memberIds)
    }

    @Test fun emptyDraftGroupCanBeCreatedWithoutPeople() {
        val after = manager.createGroup(PeopleManagementState(), "Draft")
        assertEquals(emptyList<String>(), after.findGroup("new-id")!!.memberIds)
        assertEquals(emptyList<ManagedPerson>(), after.groupMembers("new-id"))
    }

    @Test fun renameGroupPreservesIdOrderAndOriginalValue() {
        val before = seed()
        val after = manager.renameGroup(before, "g", "New Home")
        assertEquals("g", after.findGroup("g")!!.id)
        assertEquals(listOf("a", "b"), after.findGroup("g")!!.memberIds)
        assertEquals("New Home", after.findGroup("g")!!.name)
        assertEquals("Home", before.findGroup("g")!!.name)
    }

    @Test fun addOneMemberAppendsToEnd() {
        val after = manager.addMember(seed(), "g", "c")
        assertEquals(listOf("a", "b", "c"), after.findGroup("g")!!.memberIds)
    }

    @Test fun addSeveralMembersPreservesExplicitOperationOrder() {
        val state = manager.createGroup(seed(), "Draft")
        val after = manager.addMember(manager.addMember(state, "new-id", "c"), "new-id", "a")
        assertEquals(listOf("c", "a"), after.findGroup("new-id")!!.memberIds)
    }

    @Test fun duplicateMembershipAdditionIsRejected() {
        invalid { manager.addMember(seed(), "g", "a") }
    }

    @Test fun personCanBelongToTwoGroups() {
        val after = manager.createGroup(seed(), "Work", listOf("a"))
        assertEquals(listOf("a", "b"), after.findGroup("g")!!.memberIds)
        assertEquals(listOf("a"), after.findGroup("new-id")!!.memberIds)
    }

    @Test fun removeMemberOnlyChangesSpecifiedGroup() {
        val before = manager.createGroup(seed(), "Work", listOf("a", "c"))
        val after = manager.removeMember(before, "g", "a")
        assertEquals(listOf("b"), after.findGroup("g")!!.memberIds)
        assertEquals(listOf("a", "c"), after.findGroup("new-id")!!.memberIds)
        assertEquals(ahmet, after.findPerson("a")!!.person)
        assertEquals(listOf("a", "b"), before.findGroup("g")!!.memberIds)
    }

    @Test fun deletingGroupRemovesOnlyGroupAndRetiresItsId() {
        val before = seed()
        val after = manager.deleteGroup(before, "g")
        assertNull(after.findGroup("g"))
        assertEquals(before.people, after.people)
        assertEquals(setOf("g"), after.retiredGroupIds)
        assertEquals("Home", before.findGroup("g")!!.name)
    }

    @Test fun groupMemberListingResolvesIdsInMemberOrder() {
        val after = manager.createGroup(seed(), "Work", listOf("c", "a"))
        assertEquals(listOf(isik, ahmet), after.groupMembers("new-id").map { it.person })
    }

    @Test fun unknownPeopleAreRejectedByAllMutations() {
        val state = seed()
        invalid { manager.renamePerson(state, "missing", "Name") }
        invalid { manager.deactivatePerson(state, "missing") }
        invalid { manager.activatePerson(state, "missing") }
        invalid { manager.addMember(state, "g", "missing") }
        invalid { manager.removeMember(state, "g", "missing") }
    }

    @Test fun unknownGroupsAreRejectedByAllOperations() {
        val state = seed()
        invalid { manager.renameGroup(state, "missing", "Name") }
        invalid { manager.addMember(state, "missing", "a") }
        invalid { manager.removeMember(state, "missing", "a") }
        invalid { manager.deleteGroup(state, "missing") }
        invalid { state.groupMembers("missing") }
        invalid { state.participantsForGroup("missing") }
    }

    @Test fun invalidNamesAreRejectedInCreationAndRename() {
        for (name in listOf("", " ", " Name", "Name ", "A\nB")) {
            invalid { manager.createPerson(seed(), name) }
            invalid { manager.renamePerson(seed(), "a", name) }
            invalid { manager.createGroup(seed(), name) }
            invalid { manager.renameGroup(seed(), "g", name) }
        }
    }

    @Test fun failedOperationLeavesEntirePreviousStateUsable() {
        val state = seed()
        invalid { manager.addMember(state, "g", "missing") }
        invalid { manager.renamePerson(state, "a", "") }
        invalid { PeopleManagement { "a" }.createPerson(state, "Name") }
        assertEquals(listOf("a", "b", "c"), state.activePeople.map { it.id })
        assertEquals(listOf("a", "b"), state.findGroup("g")!!.memberIds)
        assertEquals("Ahmet", state.findPerson("a")!!.person.displayName)
        assertEquals(emptySet<String>(), state.retiredGroupIds)
    }

    @Test fun injectedIdGeneratorProducesDeterministicSequence() {
        fun build(): PeopleManagementState {
            val service = sequenceManager()
            val first = service.createPerson(PeopleManagementState(), "Same")
            val second = service.createPerson(first, "Same")
            return service.createGroup(second, "Group", second.activePeople.map { it.id })
        }
        val first = build()
        val second = build()
        assertEquals(first.people, second.people)
        assertEquals("generated-3", first.groups.single().id)
        assertEquals(first.groups.single().memberIds, second.groups.single().memberIds)
    }

    @Test fun collidingGeneratorDoesNotOverwriteOrRetry() {
        var calls = 0
        val service = PeopleManagement { calls++; "a" }
        val state = seed()
        invalid { service.createPerson(state, "Replacement") }
        assertEquals(1, calls)
        assertEquals(ahmet, state.findPerson("a")!!.person)
    }

    @Test fun inputCollectionsCannotChangeCreatedState() {
        val inputPeople = seed().people.toMutableList()
        val inputGroups = seed().groups.toMutableList()
        val retired = mutableSetOf("gone-1", "gone-2")
        val state = PeopleManagementState(inputPeople, inputGroups, retired)
        inputPeople.clear()
        inputGroups.clear()
        retired.clear()
        assertEquals(3, state.people.size)
        assertEquals(1, state.groups.size)
        assertEquals(setOf("gone-1", "gone-2"), state.retiredGroupIds)
    }

    @Test fun outputCollectionsCannotChangeState() {
        val state = PeopleManagementState(seed().people,
            listOf(PersonGroup("g", "G"), PersonGroup("h", "H")), setOf("gone-1", "gone-2"))
        (state.people as MutableList).clear()
        (state.activePeople as MutableList).clear()
        (state.groups as MutableList).clear()
        (state.retiredGroupIds as MutableSet).clear()
        assertEquals(3, state.people.size)
        assertEquals(3, state.activePeople.size)
        assertEquals(2, state.groups.size)
        assertEquals(2, state.retiredGroupIds.size)
    }

    @Test fun existingPersonGroupAndMappingContractsAreUsed() {
        val state = seed()
        val group = state.findGroup("g")!!
        assertEquals(group.toSplitParticipants(state.activePeople), state.participantsForGroup("g"))
        assertEquals(ahmet.toSplitParticipant(), state.participantForPerson("a"))
    }

    @Test fun existingCalculatorsKeepStablePersonIdsAfterRename() {
        val state = seed()
        val initial = ItemAssignmentState(state.participantsForGroup("g"), listOf(SplitLineItem("line", "Product", 100L)))
        val assigned = ItemAssignmentCalculator.assign(initial, "line", "a")
        val renamed = manager.renamePerson(state, "a", "Renamed")
        val restored = ItemAssignmentState(renamed.participantsForGroup("g"), assigned.lineItems, allocations = assigned.allocations)
        assertEquals(assigned.personShares, restored.personShares)
        assertEquals(100L, BillAdjustmentCalculator.calculate(restored).totals.netKurus)
    }

    @Test fun defaultGeneratorProducesUuidWithoutUsingDisplayName() {
        val after = PeopleManagement().createPerson(PeopleManagementState(), "Name")
        val id = after.activePeople.single().id
        assertEquals(id, UUID.fromString(id).toString())
        assertEquals("Name", after.activePeople.single().displayName)
    }

    @Test fun duplicateGroupIdIsRejected() {
        invalid { PeopleManagement { "g" }.createGroup(seed(), "Duplicate") }
    }

    @Test fun personAndGroupIdsShareNamespace() {
        invalid { PeopleManagement { "g" }.createPerson(seed(), "Name") }
        invalid { PeopleManagement { "a" }.createGroup(seed(), "Name") }
    }

    @Test fun invalidGeneratedIdsAreRejected() {
        for (id in listOf("", " ", "bad id", "bad\n")) {
            val service = PeopleManagement { id }
            invalid { service.createPerson(seed(), "Name") }
            invalid { service.createGroup(seed(), "Group") }
        }
    }

    @Test fun invalidNameDoesNotConsumeGenerator() {
        var calls = 0
        val service = PeopleManagement { calls++; "new-id" }
        invalid { service.createPerson(seed(), " ") }
        invalid { service.createGroup(seed(), " ") }
        assertEquals(0, calls)
    }

    @Test fun creationWithInvalidMembersDoesNotConsumeGenerator() {
        var calls = 0
        val service = PeopleManagement { calls++; "new-id" }
        invalid { service.createGroup(seed(), "Group", listOf("missing")) }
        invalid { service.createGroup(seed(), "Group", listOf("a", "a")) }
        assertEquals(0, calls)
    }

    @Test fun idGeneratorCannotChangeValidatedMembershipSnapshot() {
        val members = mutableListOf("a")
        val service = PeopleManagement {
            members.clear()
            members.add("c")
            "new-id"
        }
        val state = manager.deactivatePerson(seed(), "c")
        val after = service.createGroup(state, "Group", members)
        assertEquals(listOf("a"), after.findGroup("new-id")!!.memberIds)
        assertEquals(listOf("c"), members)
        assertFalse(after.findPerson("c")!!.isActive)
    }

    @Test fun inactivePersonCannotEnterInitialGroupMembership() {
        val state = manager.deactivatePerson(seed(), "a")
        invalid { manager.createGroup(state, "Group", listOf("a")) }
    }

    @Test fun repeatedDeactivationIsIdempotent() {
        val state = manager.deactivatePerson(seed(), "a")
        assertSame(state, manager.deactivatePerson(state, "a"))
    }

    @Test fun activatingAlreadyActivePersonIsIdempotent() {
        val state = seed()
        assertSame(state, manager.activatePerson(state, "a"))
    }

    @Test fun inactivePersonCannotJoinNewIndividualCalculation() {
        val state = manager.deactivatePerson(seed(), "a")
        invalid { state.participantForPerson("a") }
    }

    @Test fun groupWithInactiveMemberIsRejectedWithoutSilentFiltering() {
        val state = manager.deactivatePerson(seed(), "a")
        invalid { state.participantsForGroup("g") }
        assertEquals(listOf("a", "b"), state.groupMembers("g").map { it.person.id })
        assertEquals(listOf(false, true), state.groupMembers("g").map { it.isActive })
    }

    @Test fun inactiveMemberCanBeRemovedExplicitly() {
        val state = manager.removeMember(manager.deactivatePerson(seed(), "a"), "g", "a")
        assertEquals(listOf("b"), state.participantsForGroup("g").map { it.id })
        assertFalse(state.findPerson("a")!!.isActive)
    }

    @Test fun reactivationMakesExistingGroupUsableAgain() {
        val state = manager.activatePerson(manager.deactivatePerson(seed(), "a"), "a")
        assertEquals(listOf("a", "b"), state.participantsForGroup("g").map { it.id })
    }

    @Test fun renameInactivePersonPreservesStatus() {
        val state = manager.renamePerson(manager.deactivatePerson(seed(), "a"), "a", "Archived Name")
        assertFalse(state.findPerson("a")!!.isActive)
        assertEquals("Archived Name", state.findPerson("a")!!.person.displayName)
        assertEquals(listOf("a", "b"), state.findGroup("g")!!.memberIds)
    }

    @Test fun removingNonmemberIsRejected() {
        invalid { manager.removeMember(seed(), "g", "c") }
    }

    @Test fun deletedGroupRejectsFurtherOperations() {
        val state = manager.deleteGroup(seed(), "g")
        invalid { manager.renameGroup(state, "g", "Name") }
        invalid { manager.addMember(state, "g", "c") }
        invalid { manager.removeMember(state, "g", "a") }
        invalid { manager.deleteGroup(state, "g") }
    }

    @Test fun retiredGroupIdCannotBeReusedForGroupOrPerson() {
        val state = manager.deleteGroup(seed(), "g")
        val service = PeopleManagement { "g" }
        invalid { service.createGroup(state, "Name") }
        invalid { service.createPerson(state, "Name") }
    }

    @Test fun inactivePersonIdCannotBeReused() {
        val state = manager.deactivatePerson(seed(), "a")
        invalid { PeopleManagement { "a" }.createPerson(state, "Replacement") }
    }

    @Test fun emptyGroupDoesNotBypassCalculatorValidation() {
        val state = manager.createGroup(PeopleManagementState(), "Draft")
        val participants = state.participantsForGroup("new-id")
        assertTrue(participants.isEmpty())
        invalid { BillSplitCalculator.splitEqually(100L, participants) }
    }

    @Test fun oldFinancialSnapshotSurvivesMembershipRemovalAndDeletion() {
        val state = seed()
        val participants = state.participantsForGroup("g")
        val shares = BillSplitCalculator.splitEqually(101L, participants)
        val after = manager.deleteGroup(manager.removeMember(state, "g", "a"), "g")
        assertEquals(listOf("a", "b"), participants.map { it.id })
        assertEquals(listOf(51L, 50L), shares.map { it.amountKurus })
        assertEquals(3, after.people.size)
        assertNull(after.findGroup("g"))
    }

    @Test fun oldFinancialSnapshotSurvivesPersonDeactivation() {
        val state = seed()
        val result = BillAdjustmentCalculator.calculateEqualSplit(100L, state.participantsForGroup("g"))
        manager.deactivatePerson(state, "a")
        assertEquals(listOf("a", "b"), result.personShares.map { it.participant.id })
        assertEquals(100L, result.totals.netKurus)
    }

    @Test fun invalidSearchQueriesAreRejected() {
        for (query in listOf("", " ", "\u00A0", "a\nb", "\ta", "a\u0000")) invalid { seed().searchPeople(query) }
    }

    @Test fun searchKeepsMatchingInsertionOrderAndDuplicateNames() {
        val state = PeopleManagementState(listOf(
            ManagedPerson(Person("z", "Ahmet")), ManagedPerson(Person("x", "Ahmet Ali")), ManagedPerson(Person("y", "Ahmet"))
        ))
        assertEquals(listOf("z", "x", "y"), state.searchPeople("ahmet").map { it.id })
    }

    @Test fun searchDoesNotDependOnProcessDefaultLocale() {
        val old = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals(listOf(ipek), seed().searchPeople("İPEK"))
            assertEquals(listOf(isik), seed().searchPeople("IŞIK"))
        } finally {
            Locale.setDefault(old)
        }
    }

    @Test fun inconsistentStateWithMissingPersonReferenceIsRejected() {
        invalid { PeopleManagementState(groups = listOf(PersonGroup("g", "Group", listOf("missing")))) }
    }

    @Test fun inconsistentStateWithDuplicatePeopleIsRejected() {
        invalid { PeopleManagementState(listOf(ManagedPerson(ahmet), ManagedPerson(ahmet.renamed("Other")))) }
    }

    @Test fun inconsistentStateWithDuplicateGroupsIsRejected() {
        invalid { PeopleManagementState(groups = listOf(PersonGroup("g", "One"), PersonGroup("g", "Two"))) }
    }

    @Test fun inconsistentRetiredIdsAreRejected() {
        invalid { PeopleManagementState(seed().people, retiredGroupIds = setOf("a")) }
        invalid { PeopleManagementState(seed().people, seed().groups, setOf("g")) }
        invalid { PeopleManagementState(retiredGroupIds = setOf("bad id")) }
    }

    @Test fun inconsistentCrossTypeIdCollisionIsRejected() {
        invalid { PeopleManagementState(seed().people, listOf(PersonGroup("a", "Group"))) }
    }

    @Test fun syntacticallyInvalidLookupIdsAreRejected() {
        invalid { seed().findPerson(" ") }
        invalid { seed().findGroup("bad id") }
    }

    @Test fun removingLastGroupMemberLeavesValidDraft() {
        val state = manager.removeMember(manager.removeMember(seed(), "g", "a"), "g", "b")
        assertTrue(state.findGroup("g")!!.memberIds.isEmpty())
        assertEquals(3, state.people.size)
        assertTrue(state.participantsForGroup("g").isEmpty())
    }

    private fun seed() = PeopleManagementState(
        listOf(ManagedPerson(ahmet), ManagedPerson(ipek), ManagedPerson(isik)),
        listOf(PersonGroup("g", "Home", listOf("a", "b")))
    )

    private fun sequenceManager(): PeopleManagement {
        var number = 0
        return PeopleManagement { "generated-${++number}" }
    }

    private fun invalid(block: () -> Unit) { assertThrows(IllegalArgumentException::class.java, block) }
}
