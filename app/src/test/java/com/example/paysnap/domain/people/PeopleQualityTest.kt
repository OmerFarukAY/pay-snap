package com.example.paysnap.domain.people

import com.example.paysnap.domain.calculator.BillSplitCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleQualityTest {
    @Test fun siblingSnapshotsEvolveIndependently() {
        val service = PeopleManagement { "new" }
        val initial = seed()
        val original = digest(initial)
        val renamed = service.renamePerson(initial, "a", "Updated")
        val archived = service.deactivatePerson(initial, "b")
        val removed = service.removeMember(initial, "g", "a")
        assertEquals(original, digest(initial))
        assertEquals("Updated", renamed.findPerson("a")!!.person.displayName)
        assertTrue(renamed.findPerson("b")!!.isActive)
        assertEquals("Ahmet", archived.findPerson("a")!!.person.displayName)
        assertFalse(archived.findPerson("b")!!.isActive)
        assertEquals(listOf("b"), removed.groups.single().memberIds)
        assertEquals(listOf("a", "b"), archived.groups.single().memberIds)
    }

    @Test fun collectionProtectionWorksForEmptySingletonAndMultipleElements() {
        for (size in listOf(0, 1, 3)) {
            val people = List(size) { ManagedPerson(Person("p-$it", "Person $it")) }.toMutableList()
            val members = people.map { it.person.id }.toMutableList()
            val groups = mutableListOf(PersonGroup("g", "Group", members))
            val retired = List(size) { "retired-$it" }.toMutableSet()
            val state = PeopleManagementState(people, groups, retired)
            val before = digest(state)
            people.clear()
            groups.clear()
            members.clear()
            retired.clear()
            attemptCollectionMutation { (state.people as MutableList).clear() }
            attemptCollectionMutation { (state.activePeople as MutableList).clear() }
            attemptCollectionMutation { (state.groups as MutableList).clear() }
            attemptCollectionMutation { (state.retiredGroupIds as MutableSet).clear() }
            attemptCollectionMutation { (state.groups.single().memberIds as MutableList).clear() }
            attemptCollectionMutation { (state.groupMembers("g") as MutableList).clear() }
            attemptCollectionMutation { (state.participantsForGroup("g") as MutableList).clear() }
            assertEquals(before, digest(state))
        }
    }

    @Test fun externalGeneratorExceptionLeavesRichStateAndPastSharesUnchanged() {
        val source = seed()
        val before = digest(source)
        val oldShares = BillSplitCalculator.splitEqually(101L, source.participantsForGroup("g"))
        val failure = IllegalStateException("Injected generator failure")
        val service = PeopleManagement { throw failure }
        val thrown = assertThrows(IllegalStateException::class.java) { service.createPerson(source, "Person") }
        assertTrue(thrown === failure)
        assertThrows(IllegalStateException::class.java) { service.createGroup(source, "Group", listOf("a")) }
        assertEquals(before, digest(source))
        assertEquals(listOf(51L, 50L), oldShares.map { it.amountKurus })
    }

    @Test fun failureAfterGeneratorChangesExternalInputStillPreservesDirectory() {
        val source = seed()
        val before = digest(source)
        val members = mutableListOf("a")
        val service = PeopleManagement {
            members.clear()
            throw IllegalStateException("Provider unavailable")
        }
        assertThrows(IllegalStateException::class.java) { service.createGroup(source, "Group", members) }
        assertTrue(members.isEmpty()) // External side effects are explicitly not rolled back.
        assertEquals(before, digest(source))
    }

    @Test fun groupMemberRecordCopiesCannotWriteThroughIntoDirectory() {
        val source = seed()
        val first = source.groupMembers("g").first()
        val copied = first.copy(person = first.person.renamed("Changed"), isActive = false)
        assertFalse(copied.isActive)
        assertEquals("Ahmet", source.groupMembers("g").first().person.displayName)
        assertTrue(source.groupMembers("g").first().isActive)
    }

    @Test fun allIsoControlCharactersAreRejectedAtTextBoundaries() {
        val service = PeopleManagement { "new" }
        val state = seed()
        val controls = (0..159).map { it.toChar() }.filter { Character.isISOControl(it) }
        assertEquals(65, controls.size)
        for (control in controls) {
            val text = "A${control}B"
            invalid { Person(text, "Name") }
            invalid { Person("id", text) }
            invalid { PersonGroup("new", text) }
            invalid { PersonGroup("new", "Group", listOf(text)) }
            invalid { state.searchPeople(text) }
            invalid { service.renamePerson(state, "a", text) }
        }
    }

    @Test fun unicodeWhitespaceFollowsDocumentedIdentityAndNamePolicy() {
        for (space in listOf('\u00A0', '\u2003', '\u202F', '\u3000')) {
            invalid { Person("a${space}b", "Name") }
            invalid { Person("new", space.toString()) }
            invalid { seed().searchPeople(space.toString()) }
        }
        val person = Person("new", "Ali\u00A0Veli")
        assertEquals("Ali\u00A0Veli", person.displayName)
    }

    @Test fun veryLongNamesIdsAndSearchQueriesRemainExact() {
        val id = "person-" + "x".repeat(4_096)
        val name = "A".repeat(65_536) + " İpek"
        val service = PeopleManagement { id }
        val state = service.createPerson(PeopleManagementState(), name)
        assertEquals(id.length, state.activePeople.single().id.length)
        assertEquals(name.length, state.findPerson(id)!!.person.displayName.length)
        assertEquals(id, state.searchPeople("ipek").single().id)
        assertEquals(id, state.searchPeople("a".repeat(32_768)).single().id)
        val renamed = service.renamePerson(state, id, "B".repeat(65_536))
        assertEquals(id, renamed.activePeople.single().id)
        assertEquals(name.length, state.activePeople.single().displayName.length)
    }

    @Test fun punctuationEmojiAndTurkishDiacriticsAreSearchedLiterally() {
        val state = PeopleManagementState(listOf(
            ManagedPerson(Person("a", "Çağrı Öztürk")),
            ManagedPerson(Person("b", "O'Neil [A].*")),
            ManagedPerson(Person("c", "👩‍💻 Deniz"))
        ))
        assertEquals("a", state.searchPeople("ÇAĞRI").single().id)
        assertTrue(state.searchPeople("cagri").isEmpty())
        assertEquals("b", state.searchPeople("[a].*").single().id)
        assertEquals("c", state.searchPeople("👩‍💻").single().id)
        assertTrue(state.searchPeople(".+").isEmpty())
    }

    @Test fun unicodeCanonicalFormsArePreservedWithoutSilentNormalization() {
        val composed = Person("é", "Şule")
        val decomposed = Person("e\u0301", "S\u0327ule")
        val state = PeopleManagementState(listOf(ManagedPerson(composed), ManagedPerson(decomposed)))
        assertEquals(composed, state.searchPeople("şule").single())
        assertEquals(decomposed, state.searchPeople("s\u0327ule").single())
        assertEquals(composed, state.findPerson("é")!!.person)
        assertEquals(decomposed, state.findPerson("e\u0301")!!.person)
    }

    @Test fun inactiveMemberAtAnyPositionBlocksWholeGroupEvenForZeroBill() {
        for (count in listOf(1, 3, 7)) {
            val people = List(count) { ManagedPerson(Person("p-$it", "Person $it")) }
            val initial = PeopleManagementState(people, listOf(PersonGroup("g", "Group", people.map { it.person.id })))
            val oldShares = BillSplitCalculator.splitEqually(0L, initial.participantsForGroup("g"))
            val service = PeopleManagement()
            for (index in people.indices) {
                val archived = service.deactivatePerson(initial, "p-$index")
                invalid { BillSplitCalculator.splitEqually(0L, archived.participantsForGroup("g")) }
                assertEquals(count, archived.groupMembers("g").size)
                assertEquals(count, oldShares.size)
                assertEquals(0L, oldShares.sumOf { it.amountKurus })
            }
        }
    }

    @Test fun deterministicOperationMatrixPreservesAllDirectoryInvariants() {
        for (count in listOf(0, 1, 3, 7)) {
            var next = 0
            val service = PeopleManagement { "key-${++next}" }
            var current = PeopleManagementState()
            val history = mutableListOf<Pair<PeopleManagementState, DirectoryDigest>>()
            fun step(transform: (PeopleManagementState) -> PeopleManagementState) {
                history.add(current to digest(current))
                current = transform(current)
                assertDirectory(current)
                history.forEach { (snapshot, expected) -> assertEquals(expected, digest(snapshot)) }
            }
            repeat(count) { index -> step { service.createPerson(it, "Person $index") } }
            val ids = current.activePeople.map { it.id }
            step { service.createGroup(it, "Target", ids) }
            val target = current.groups.last().id
            step { service.createGroup(it, "Other", ids.filterIndexed { index, _ -> index % 2 == 0 }) }
            val other = current.groups.last().id
            val otherMembers = current.findGroup(other)!!.memberIds
            step { service.createGroup(it, "Destination") }
            val destination = current.groups.last().id
            for (id in ids) {
                step { service.renamePerson(it, id, "Updated $id") }
                step { service.deactivatePerson(it, id) }
                val beforeFailure = digest(current)
                invalid { service.addMember(current, destination, id) }
                assertEquals(beforeFailure, digest(current))
                step { service.activatePerson(it, id) }
                step { service.removeMember(it, target, id) }
                step { service.addMember(it, destination, id) }
                assertEquals(otherMembers, current.findGroup(other)!!.memberIds)
            }
            assertTrue(current.findGroup(target)!!.memberIds.isEmpty())
            assertEquals(ids, current.findGroup(destination)!!.memberIds)
            step { service.renameGroup(it, target, "Empty draft") }
            step { service.deleteGroup(it, target) }
            assertTrue(target in current.retiredGroupIds)
            assertEquals(count, current.people.size)
            invalid { PeopleManagement { target }.createGroup(current, "Reused") }
        }
    }

    @Test fun retiredIdSurvivesEveryUnrelatedMutation() {
        var next = 0
        val service = PeopleManagement { "new-${++next}" }
        var state = seed()
        fun step(transform: (PeopleManagementState) -> PeopleManagementState) {
            state = transform(state)
            assertTrue("retired" in state.retiredGroupIds)
            assertDirectory(state)
        }
        step { service.createPerson(it, "Added") }
        step { service.renamePerson(it, "a", "Updated") }
        step { service.deactivatePerson(it, "a") }
        step { service.activatePerson(it, "a") }
        step { service.createGroup(it, "Second") }
        step { service.renameGroup(it, "g", "Renamed") }
        step { service.addMember(it, "g", "c") }
        step { service.removeMember(it, "g", "a") }
        step { service.deleteGroup(it, "g") }
        assertTrue("g" in state.retiredGroupIds)
    }

    @Test fun invalidOperationChainPreservesRichStateAndPastFinancialSnapshot() {
        val service = PeopleManagement { "new" }
        val state = service.deactivatePerson(seed(), "c")
        val original = digest(state)
        val oldShares = BillSplitCalculator.splitEqually(101L, state.participantsForGroup("g"))
        val attempts: List<() -> Unit> = listOf(
            { service.renamePerson(state, "missing", "Name") },
            { service.renameGroup(state, "g", " ") },
            { service.addMember(state, "g", "c") },
            { service.removeMember(state, "g", "c") },
            { service.createGroup(state, "Group", listOf("a", "a")) },
            { PeopleManagement { "retired" }.createPerson(state, "Name") },
            { PeopleManagement { "a" }.createGroup(state, "Group") },
            { state.searchPeople("\n") }
        )
        for (attempt in attempts) {
            invalid(attempt)
            assertEquals(original, digest(state))
            assertEquals(oldShares, BillSplitCalculator.splitEqually(101L, state.participantsForGroup("g")))
        }
    }

    @Test fun changingExportedRecordIdentityCannotRedirectExistingGroupReferences() {
        val source = seed()
        val original = digest(source)
        val redirected = source.people.map { record ->
            if (record.person.id == "a") record.copy(person = record.person.copy(id = "replacement")) else record
        }
        invalid { PeopleManagementState(redirected, source.groups, source.retiredGroupIds) }
        assertEquals(original, digest(source))
    }

    @Test fun legacyMappingStaysIdentityOnlyWhileDirectoryEnforcesActivity() {
        val archived = PeopleManagement().deactivatePerson(seed(), "a")
        val person = archived.findPerson("a")!!.person
        assertEquals("a", person.toSplitParticipant().id)
        assertEquals(listOf("a", "b"), archived.findGroup("g")!!.toSplitParticipants(archived.people.map { it.person }).map { it.id })
        invalid { archived.participantForPerson("a") }
        invalid { archived.participantsForGroup("g") }
    }

    @Test fun emptyingOneGroupDoesNotAlterAnotherGroupOrOldSplit() {
        val service = PeopleManagement()
        val initial = PeopleManagementState(seed().people,
            listOf(PersonGroup("g", "One", listOf("a", "b")), PersonGroup("h", "Two", listOf("a", "c"))))
        val oldShares = BillSplitCalculator.splitEqually(1L, initial.participantsForGroup("g"))
        val emptied = service.removeMember(service.removeMember(initial, "g", "a"), "g", "b")
        invalid { BillSplitCalculator.splitEqually(1L, emptied.participantsForGroup("g")) }
        assertEquals(listOf("a", "c"), emptied.participantsForGroup("h").map { it.id })
        assertEquals(listOf(1L, 0L), oldShares.map { it.amountKurus })
    }

    private fun seed() = PeopleManagementState(
        listOf(ManagedPerson(Person("a", "Ahmet")), ManagedPerson(Person("b", "Mehmet")), ManagedPerson(Person("c", "Ayşe"))),
        listOf(PersonGroup("g", "Group", listOf("a", "b"))), setOf("retired")
    )

    private data class GroupDigest(val id: String, val name: String, val members: List<String>)
    private data class DirectoryDigest(val people: List<ManagedPerson>, val groups: List<GroupDigest>, val retired: Set<String>)
    private fun digest(state: PeopleManagementState) = DirectoryDigest(
        state.people, state.groups.map { GroupDigest(it.id, it.name, it.memberIds) }, state.retiredGroupIds
    )

    private fun assertDirectory(state: PeopleManagementState) {
        val personIds = state.people.map { it.person.id }
        val allIds = personIds + state.groups.map { it.id } + state.retiredGroupIds
        assertEquals(allIds.size, allIds.toSet().size)
        for (group in state.groups) {
            assertEquals(group.memberIds.size, group.memberIds.toSet().size)
            assertTrue(group.memberIds.all { it in personIds })
            val members = state.groupMembers(group.id)
            assertEquals(group.memberIds, members.map { it.person.id })
            if (members.any { !it.isActive }) {
                invalid { state.participantsForGroup(group.id) }
            } else if (members.isNotEmpty()) {
                val shares = BillSplitCalculator.splitEqually(10_001L, state.participantsForGroup(group.id))
                assertEquals(group.memberIds, shares.map { it.participant.id })
                assertEquals(10_001L, shares.fold(0L) { sum, share -> Math.addExact(sum, share.amountKurus) })
            }
        }
    }

    private fun attemptCollectionMutation(block: () -> Unit) {
        try {
            block()
        } catch (_: UnsupportedOperationException) {
            // An unmodifiable view is safe too; the owner must remain unchanged.
        } catch (_: ClassCastException) {
            // Kotlin read-only empty collections may reject the mutable cast itself.
        }
    }

    private fun invalid(block: () -> Unit) { assertThrows(IllegalArgumentException::class.java, block) }
}
