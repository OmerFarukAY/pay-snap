package com.example.paysnap.domain.people

import com.example.paysnap.domain.calculator.BillAdjustmentCalculator
import com.example.paysnap.domain.calculator.BillSplitCalculator
import com.example.paysnap.domain.calculator.ItemAssignmentCalculator
import com.example.paysnap.domain.calculator.ItemAssignmentState
import com.example.paysnap.domain.calculator.SplitLineItem
import com.example.paysnap.domain.calculator.SplitParticipant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PeopleDomainTest {
    private val ahmet = Person("person-a", "Ahmet")
    private val mehmet = Person("person-b", "Mehmet")
    private val ayse = Person("person-c", "Ayşe")
    private val people = listOf(ahmet, mehmet, ayse)

    @Test fun validPersonPreservesIdAndName() {
        assertEquals("person-a", ahmet.id)
        assertEquals("Ahmet", ahmet.displayName)
    }

    @Test fun emptyPersonIdIsRejected() { invalid { Person("", "Ahmet") } }

    @Test fun emptyPersonNameIsRejected() { invalid { Person("id", "") } }

    @Test fun whitespaceOnlyNameIsRejected() {
        for (name in listOf(" ", "\t\n", "\u00A0")) invalid { Person("id", name) }
    }

    @Test fun renamePreservesIdentityAndOriginalPerson() {
        val renamed = ahmet.renamed("Ahmet Yılmaz")
        assertEquals(ahmet.id, renamed.id)
        assertEquals("Ahmet Yılmaz", renamed.displayName)
        assertEquals("Ahmet", ahmet.displayName)
    }

    @Test fun twoPeopleMayHaveSameDisplayName() {
        val other = Person("other", "Ahmet")
        assertEquals(ahmet.displayName, other.displayName)
        assertEquals(listOf("person-a", "other"), listOf(ahmet, other).map { it.toSplitParticipant().id })
    }

    @Test fun validGroupPreservesFields() {
        val group = PersonGroup("group-1", "Ev Arkadaşları", listOf(ahmet.id, mehmet.id))
        assertEquals("group-1", group.id)
        assertEquals("Ev Arkadaşları", group.name)
        assertEquals(listOf(ahmet.id, mehmet.id), group.memberIds)
    }

    @Test fun emptyGroupNameIsRejected() { invalid { PersonGroup("group", "") } }

    @Test fun invalidGroupIdsAreRejected() {
        for (id in listOf("", " ", "group id", "group\n")) invalid { PersonGroup(id, "Group") }
    }

    @Test fun singleMemberGroupIsValid() {
        assertEquals(listOf(ahmet.id), PersonGroup("group", "Group", listOf(ahmet.id)).memberIds)
    }

    @Test fun multiMemberGroupIsValid() {
        assertEquals(3, PersonGroup("group", "Group", people.map { it.id }).memberIds.size)
    }

    @Test fun duplicateMemberIdsAreRejectedEvenWhenNonAdjacent() {
        invalid { PersonGroup("group", "Group", listOf(ahmet.id, mehmet.id, ahmet.id)) }
    }

    @Test fun samePersonMayBelongToDifferentGroups() {
        val first = PersonGroup("group-1", "Home", listOf(ahmet.id))
        val second = PersonGroup("group-2", "Work", listOf(ahmet.id, ayse.id))
        assertEquals(ahmet.id, first.memberIds.first())
        assertEquals(ahmet.id, second.memberIds.first())
    }

    @Test fun groupOrderIsNotSortedByNameOrId() {
        val ids = listOf(ayse.id, ahmet.id, mehmet.id)
        assertEquals(ids, PersonGroup("group", "Group", ids).memberIds)
    }

    @Test fun renameGroupPreservesIdMembersAndOriginalName() {
        val original = PersonGroup("group", "Original", listOf(ahmet.id, mehmet.id))
        val renamed = original.renamed("Updated")
        assertEquals(original.id, renamed.id)
        assertEquals(original.memberIds, renamed.memberIds)
        assertEquals("Updated", renamed.name)
        assertEquals("Original", original.name)
    }

    @Test fun emptyGroupIsValidDraftAndMapsToEmptyParticipants() {
        val group = PersonGroup("group", "Draft")
        assertEquals(emptyList<String>(), group.memberIds)
        assertEquals(emptyList<SplitParticipant>(), group.toSplitParticipants(emptyList()))
    }

    @Test fun personMapsToSplitParticipant() {
        assertEquals(SplitParticipant("person-a"), ahmet.toSplitParticipant())
    }

    @Test fun mappingNeverRegeneratesId() {
        repeat(20) { assertEquals(ahmet.id, ahmet.toSplitParticipant().id) }
    }

    @Test fun groupMapsPeopleInMembershipOrderNotLookupOrder() {
        val group = PersonGroup("group", "Group", listOf(ayse.id, ahmet.id))
        assertEquals(listOf(ayse.id, ahmet.id), group.toSplitParticipants(people.reversed()).map { it.id })
    }

    @Test fun equalCalculatorUsesGroupOrderForRemainder() {
        val group = PersonGroup("group", "Group", listOf(ayse.id, ahmet.id, mehmet.id))
        val shares = BillSplitCalculator.splitEqually(100L, group.toSplitParticipants(people))
        assertEquals(listOf(ayse.id, ahmet.id, mehmet.id), shares.map { it.participant.id })
        assertEquals(listOf(34L, 33L, 33L), shares.map { it.amountKurus })
    }

    @Test fun personIdWhitespaceOrControlsAreRejectedRatherThanTrimmed() {
        for (id in listOf(" id", "id ", "i d", "id\t", "id\u0000")) invalid { Person(id, "Name") }
    }

    @Test fun surroundingNameWhitespaceIsRejectedRatherThanNormalized() {
        for (name in listOf(" Ahmet", "Ahmet ", "\u00A0Ahmet")) invalid { Person("id", name) }
    }

    @Test fun internalNameSpacesAndUnicodeArePreserved() {
        val person = Person("opaque-İD", "Gökmen  Bayar")
        assertEquals("Gökmen  Bayar", person.displayName)
        assertEquals("opaque-İD", person.toSplitParticipant().id)
    }

    @Test fun namesWithControlCharactersAreRejected() {
        for (name in listOf("Ahmet\nBayar", "Ahmet\tBayar", "A\u0000B")) invalid { Person("id", name) }
    }

    @Test fun invalidMemberIdsAreRejected() {
        for (id in listOf("", " ", "unknown id", "bad\n")) invalid { PersonGroup("group", "Group", listOf(id)) }
    }

    @Test fun mutableMembershipInputCannotChangeGroup() {
        val members = mutableListOf(ahmet.id, mehmet.id, ayse.id)
        val group = PersonGroup("group", "Group", members)
        members.clear()
        assertEquals(people.map { it.id }, group.memberIds)
    }

    @Test fun returnedMemberListCannotChangeGroup() {
        val group = PersonGroup("group", "Group", people.map { it.id })
        (group.memberIds as MutableList).clear()
        assertEquals(people.map { it.id }, group.memberIds)
    }

    @Test fun missingPersonReferenceIsRejectedInsteadOfDropped() {
        val group = PersonGroup("group", "Group", listOf(ahmet.id, "missing"))
        invalid { group.toSplitParticipants(people) }
        assertEquals(listOf(ahmet.id, "missing"), group.memberIds)
    }

    @Test fun duplicatePeopleInLookupAreRejected() {
        val group = PersonGroup("group", "Group", listOf(ahmet.id))
        invalid { group.toSplitParticipants(people + ahmet.renamed("Another Name")) }
    }

    @Test fun failedRenameKeepsOriginalValues() {
        val group = PersonGroup("group", "Group", listOf(ahmet.id))
        invalid { ahmet.renamed(" ") }
        invalid { group.renamed("") }
        assertEquals("Ahmet", ahmet.displayName)
        assertEquals("Group", group.name)
        assertEquals(listOf(ahmet.id), group.memberIds)
    }

    @Test fun renameKeepsExistingItemAssignmentsValid() {
        val group = PersonGroup("group", "Group", listOf(ahmet.id))
        val initial = ItemAssignmentState(group.toSplitParticipants(people), listOf(SplitLineItem("item", "Product", 100L)))
        val assigned = ItemAssignmentCalculator.assign(initial, "item", ahmet.id)
        val updatedPeople = listOf(ahmet.renamed("Updated Name"), mehmet, ayse)
        val restored = ItemAssignmentState(group.toSplitParticipants(updatedPeople), assigned.lineItems, allocations = assigned.allocations)
        assertEquals(assigned.personShares, restored.personShares)
        assertEquals(100L, BillAdjustmentCalculator.calculate(restored).totals.netKurus)
    }

    @Test fun idComparisonRemainsCaseSensitive() {
        val persons = listOf(Person("A", "Same"), Person("a", "Same"))
        val group = PersonGroup("group", "Group", listOf("a", "A"))
        assertEquals(listOf("a", "A"), group.toSplitParticipants(persons).map { it.id })
    }

    @Test fun modifyingMappedParticipantListCannotChangeGroupOrPeople() {
        val group = PersonGroup("group", "Group", people.map { it.id })
        (group.toSplitParticipants(people) as MutableList).clear()
        assertEquals(people.map { it.id }, group.memberIds)
        assertEquals(people.map { it.id }, group.toSplitParticipants(people).map { it.id })
        assertEquals("Ahmet", ahmet.displayName)
    }

    @Test fun groupNameUsesSameCanonicalTextPolicyAsPerson() {
        for (name in listOf(" ", " Group", "Group ", "Group\nName")) {
            invalid { PersonGroup("group", name) }
        }
    }

    @Test fun invalidDataClassCopyIsValidatedToo() {
        invalid { ahmet.copy(id = "") }
        invalid { ahmet.copy(displayName = " ") }
    }

    @Test fun emptyDraftDoesNotBypassCalculatorNonemptyRule() {
        val participants = PersonGroup("group", "Draft").toSplitParticipants(emptyList())
        invalid { BillSplitCalculator.splitEqually(0L, participants) }
    }

    private fun invalid(block: () -> Unit) { assertThrows(IllegalArgumentException::class.java, block) }
}
