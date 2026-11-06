package com.example.paysnap.ui.groups

import com.example.paysnap.domain.people.ManagedPerson
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.domain.people.Person
import com.example.paysnap.domain.people.PersonGroup
import com.example.paysnap.ui.people.PersonUiModel
import org.junit.Assert.*
import org.junit.Test

class GroupUiStateTest {
    private val people = listOf(PersonUiModel("b", "Deniz", false), PersonUiModel("a", "Deniz", true), PersonUiModel("c", "İpek", true))

    @Test fun projectionPreservesGroupsPeopleMembershipOrderAndRetiredIdentity() {
        val source = PeopleManagementState(people.map { ManagedPerson(Person(it.id, it.displayName), it.isActive) },
            listOf(PersonGroup("g2", "Ev", listOf("c", "b")), PersonGroup("g1", "Okul")), setOf("old"))
        val ui = source.toGroupUiState()
        assertEquals(listOf("g2", "g1"), ui.groups.map { it.id })
        assertEquals(listOf("c", "b"), ui.groups.first().memberIds)
        assertEquals(people, ui.people)
        assertEquals(setOf("old"), ui.retiredGroupIds)
        assertTrue(ui.groups.last().memberIds.isEmpty())
    }

    @Test fun identicalGroupAndPersonNamesNeverCollapseDistinctIds() {
        val ui = GroupUiState(listOf(GroupUiModel("g1", "Aynı", listOf("a", "b")), GroupUiModel("g2", "Aynı", listOf("a"))), people)
        assertEquals(listOf("g1", "g2"), ui.filteredGroups().map { it.id })
        assertEquals(listOf("a", "b"), ui.groups.first().memberIds)
        assertEquals(listOf("a"), ui.groups.last().memberIds)
    }

    @Test fun allCollectionsAreDetachedFromInputAndGetterMutation() {
        val ids = mutableListOf("a", "c")
        val group = GroupUiModel("g", "Ev", ids)
        val groups = mutableListOf(group, GroupUiModel("g2", "Okul"))
        val persons = people.toMutableList()
        val retired = mutableSetOf("old", "old2")
        val state = GroupUiState(groups, persons, retiredGroupIds = retired)
        ids.clear(); groups.clear(); persons.clear(); retired.clear()
        (group.memberIds as MutableList).clear()
        (state.groups as MutableList).clear()
        (state.people as MutableList).clear()
        (state.retiredGroupIds as MutableSet).clear()
        assertEquals(listOf("a", "c"), state.groups.first().memberIds)
        assertEquals(3, state.people.size)
        assertEquals(setOf("old", "old2"), state.retiredGroupIds)
    }

    @Test fun domainNamespaceRetirementAndUnknownMemberRulesRemainEnforced() {
        assertThrows(IllegalArgumentException::class.java) { GroupUiState(listOf(GroupUiModel("old", "Ev")), retiredGroupIds = setOf("old")) }
        assertThrows(IllegalArgumentException::class.java) { GroupUiState(listOf(GroupUiModel("a", "Ev")), people) }
        assertThrows(IllegalArgumentException::class.java) { GroupUiState(listOf(GroupUiModel("g", "Ev", listOf("missing"))), people) }
        assertThrows(IllegalArgumentException::class.java) { GroupUiModel("g", "Ev", listOf("a", "a")) }
    }

    @Test fun nameValidationMatchesPersonGroupWithoutInventingLimitsOrNormalization() {
        for (name in listOf("", "   ", " Ev", "Ev ", "A\nB", "Çağrı ve İpek", "A".repeat(5000))) {
            val accepts = try { PersonGroup("g", name); true } catch (_: IllegalArgumentException) { false }
            assertEquals(name, accepts, groupNameError(name) == null)
        }
    }

    @Test fun groupSearchIsTurkishLiteralAndKeepsAllMembersIncludingInactive() {
        val state = GroupUiState(listOf(GroupUiModel("g1", "İPEK [A].*", listOf("b")), GroupUiModel("g2", "ipek"), GroupUiModel("g3", "Işıl")), people, "İPEK")
        assertEquals(listOf("g1", "g2"), state.filteredGroups().map { it.id })
        assertEquals(listOf("b"), state.filteredGroups().first().memberIds)
        assertEquals(listOf("g1"), GroupUiState(state.groups, people, "[a].*").filteredGroups().map { it.id })
        assertEquals(listOf("g3"), GroupUiState(state.groups, people, "ış").filteredGroups().map { it.id })
        assertTrue(GroupUiState(state.groups, people, "isil").filteredGroups().isEmpty())
    }

    @Test fun blankSearchMeansAllAndControlCharactersAreRejected() {
        val groups = listOf(GroupUiModel("g", "Ev"))
        assertEquals(groups, GroupUiState(groups, query = "   ").filteredGroups())
        assertThrows(IllegalArgumentException::class.java) { GroupUiState(groups, query = "\t").filteredGroups() }
    }

    @Test fun existingInactiveMemberCanRemainOrLeaveButCannotBeReselected() {
        val original = listOf("b", "a")
        assertNull(memberSelectionError(original, original, people))
        val removed = toggleGroupMember(original, people.first())
        assertEquals(listOf("a"), removed)
        assertThrows(IllegalArgumentException::class.java) { toggleGroupMember(removed, people.first()) }
        assertThrows(IllegalArgumentException::class.java) { toggleGroupMember(emptyList(), people.first()) }
    }

    @Test fun activeSelectionAppendsByIdAndRemovalCanProduceEmptyGroup() {
        var selected = toggleGroupMember(emptyList(), people[2])
        selected = toggleGroupMember(selected, people[1])
        assertEquals(listOf("c", "a"), selected)
        selected = toggleGroupMember(selected, people[2])
        selected = toggleGroupMember(selected, people[1])
        assertTrue(selected.isEmpty())
    }

    @Test fun reorderingPreservesInactiveMembershipAndCannotEscapeBoundaries() {
        val original = listOf("a", "b", "c")
        val moved = moveGroupMember(original, "b", -1)
        assertEquals(listOf("b", "a", "c"), moved)
        assertEquals(moved, moveGroupMember(moved, "b", -1))
        assertEquals(original, moveGroupMember(moved, "b", 1))
        assertNull(memberSelectionError(original, moved, people))
        assertThrows(IllegalArgumentException::class.java) { moveGroupMember(original, "missing", 1) }
    }

    @Test fun dispatchValidationRechecksUnknownDuplicateAndNewlyInactivePeople() {
        assertNotNull(memberSelectionError(emptyList(), listOf("b"), people))
        assertNotNull(memberSelectionError(emptyList(), listOf("a", "a"), people))
        assertNotNull(memberSelectionError(emptyList(), listOf("missing"), people))
        assertNotNull(memberSelectionError(emptyList(), listOf("a"), people.map { it.copy(isActive = false) }))
        assertNull(memberSelectionError(listOf("b"), emptyList(), people))
    }

    @Test fun completionSequenceRejectsNegativeValuesAndIsSeparateFromPeopleResults() {
        assertThrows(IllegalArgumentException::class.java) { GroupActionResult(-1, true) }
        assertEquals(GroupActionResult(2, false), GroupActionResult(2, false))
        assertEquals(Long.MAX_VALUE, GroupActionResult(Long.MAX_VALUE, true).sequence)
    }
}
