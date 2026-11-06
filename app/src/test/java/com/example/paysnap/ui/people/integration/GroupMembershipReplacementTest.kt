package com.example.paysnap.ui.people.integration

import com.example.paysnap.domain.people.*
import org.junit.Assert.*
import org.junit.Test

class GroupMembershipReplacementTest {
    private fun seed() = PeopleManagementState(
        listOf(ManagedPerson(Person("a", "Deniz")), ManagedPerson(Person("b", "Deniz"), false), ManagedPerson(Person("c", "İpek"))),
        listOf(PersonGroup("g", "Ev", listOf("a", "b")), PersonGroup("h", "Ev")), setOf("old")
    )

    @Test fun reorderKeepsInactiveMemberIdentityNamesOtherGroupsAndRetiredIds() {
        val before = seed()
        val next = replaceGroupMembership(before, "g", listOf("b", "a"))
        assertEquals(listOf("b", "a"), next.findGroup("g")!!.memberIds)
        assertEquals("Ev", next.findGroup("g")!!.name)
        assertEquals(listOf("g", "h"), next.groups.map { it.id })
        assertSame(before.groups.last(), next.groups.last())
        assertEquals(before.people, next.people)
        assertEquals(setOf("old"), next.retiredGroupIds)
        assertEquals(listOf("a", "b"), before.findGroup("g")!!.memberIds)
    }

    @Test fun inactiveRemovalCannotBeUndoneAsNewMembership() {
        val removed = replaceGroupMembership(seed(), "g", listOf("a"))
        assertThrows(IllegalArgumentException::class.java) { replaceGroupMembership(removed, "g", listOf("a", "b")) }
        assertThrows(IllegalArgumentException::class.java) { replaceGroupMembership(seed(), "h", listOf("b")) }
    }

    @Test fun duplicatesUnknownPeopleAndInvalidGroupsAreRejectedWithoutTouchingInput() {
        val before = seed()
        for (ids in listOf(listOf("a", "a"), listOf("missing"), listOf("bad id"))) {
            assertThrows(IllegalArgumentException::class.java) { replaceGroupMembership(before, "g", ids) }
        }
        assertThrows(IllegalArgumentException::class.java) { replaceGroupMembership(before, "missing", emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { replaceGroupMembership(before, "bad id", emptyList()) }
        assertEquals(listOf("a", "b"), before.groups.first().memberIds)
    }

    @Test fun emptyMembershipIsValidAndInputListIsDetached() {
        val before = seed()
        assertTrue(replaceGroupMembership(before, "g", emptyList()).groups.first().memberIds.isEmpty())
        val ids = mutableListOf("c", "a")
        val next = replaceGroupMembership(before, "h", ids)
        ids.clear()
        assertEquals(listOf("c", "a"), next.groups.last().memberIds)
    }

    @Test fun activeAdditionAndOverlapDoNotReorderOtherGroupMembers() {
        val next = replaceGroupMembership(seed(), "h", listOf("c", "a"))
        assertEquals(listOf("a", "b"), next.groups.first().memberIds)
        assertEquals(listOf("c", "a"), next.groups.last().memberIds)
    }
}
