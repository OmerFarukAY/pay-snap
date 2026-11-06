package com.example.paysnap.ui.people

import com.example.paysnap.domain.people.ManagedPerson
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.domain.people.Person
import com.example.paysnap.domain.people.requirePeopleName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleUiStateTest {
    @Test fun validationAcceptsExactlyTheExistingDomainPolicy() {
        val inputs = listOf("", "  ", " Ahmet", "Ahmet ", "A\nB", "A\tB", "Çağrı Öztürk", "Ali\u00a0Veli", "👩 Deniz", "A".repeat(5_000))
        for (input in inputs) {
            val domainAccepts = try { requirePeopleName(input); true } catch (_: IllegalArgumentException) { false }
            assertEquals(input, domainAccepts, personNameError(input) == null)
        }
    }

    @Test fun validationExplainsBlankEdgesAndControlCharactersWithoutStackTrace() {
        assertEquals("Bir kişi adı yaz.", personNameError(" "))
        assertTrue(personNameError(" Ad ")!!.contains("boşluk"))
        assertTrue(personNameError("A\nB")!!.contains("kontrol"))
        assertNull(personNameError("İpek"))
    }

    @Test fun turkishSearchUsesActiveOnlyDomainSemanticsAndPreservesOrder() {
        val people = listOf(PersonUiModel("1", "Işıl", true), PersonUiModel("2", "İpek", true),
            PersonUiModel("3", "İPEK", false), PersonUiModel("4", "ipek", true))
        assertEquals(listOf("2", "4"), PeopleUiState(people, query = "İPEK").filteredPeople().map { it.id })
        assertEquals(listOf("1"), PeopleUiState(people, query = "ış").filteredPeople().map { it.id })
        assertTrue(PeopleUiState(people, query = "isil").filteredPeople().isEmpty())
    }

    @Test fun searchIsLiteralAccentsSignificantAndRejectsControls() {
        val people = listOf(PersonUiModel("1", "Çağrı [A].*", true))
        assertEquals(people, PeopleUiState(people, query = "[a].*").filteredPeople())
        assertTrue(PeopleUiState(people, query = "cagri").filteredPeople().isEmpty())
        assertThrows(IllegalArgumentException::class.java) { PeopleUiState(people, query = "\n").filteredPeople() }
    }

    @Test fun statusFiltersDoNotReorderPeopleAndSearchClearlyUsesActiveSubset() {
        val people = listOf(PersonUiModel("b", "Same", false), PersonUiModel("a", "Same", true))
        assertEquals(people, PeopleUiState(people).filteredPeople())
        assertEquals(listOf("b"), PeopleUiState(people, filter = PeopleFilter.INACTIVE).filteredPeople().map { it.id })
        assertEquals(listOf("a"), PeopleUiState(people, filter = PeopleFilter.ACTIVE).filteredPeople().map { it.id })
        assertEquals(listOf("a"), PeopleUiState(people, query = "same", filter = PeopleFilter.INACTIVE).filteredPeople().map { it.id })
        assertFalse(isSearching("   "))
    }

    @Test fun stateDetachesInputCollectionsAndRejectsDuplicateIdentity() {
        val source = mutableListOf(PersonUiModel("a", "Name", true), PersonUiModel("b", "Name", false))
        val state = PeopleUiState(source)
        source.clear()
        (state.people as MutableList).clear()
        assertEquals(2, state.people.size)
        assertEquals(1, state.activeCount)
        assertThrows(IllegalArgumentException::class.java) { PeopleUiState(listOf(state.people[0], state.people[0])) }
    }

    @Test fun avatarColorIndexHandlesMinimumIntHashAndRemainsStableAfterRename() {
        val id = "polygenelubricants"
        assertEquals(Int.MIN_VALUE, id.hashCode())
        assertTrue(avatarColorIndex(id) in 0..5)
        val before = PersonUiModel(id, "Before", true)
        val after = before.copy(displayName = "After")
        assertEquals(avatarColorIndex(before.id), avatarColorIndex(after.id))
        assertThrows(IllegalArgumentException::class.java) { avatarColorIndex(id, 0) }
    }

    @Test fun initialsSupportTurkishCasingAndWholeUnicodeCodePoints() {
        assertEquals("Iİ", personInitials("ışıl ipek"))
        assertEquals("ÇÖ", personInitials("Çağrı Uzun Öztürk"))
        assertEquals("👩D", personInitials("👩 Deniz"))
        assertEquals("?", personInitials(""))
    }

    @Test fun domainProjectionRetainsIdentityStatusAndInsertionOrder() {
        val domain = PeopleManagementState(listOf(ManagedPerson(Person("b", "Same"), false), ManagedPerson(Person("a", "Same"))))
        assertEquals(listOf(PersonUiModel("b", "Same", false), PersonUiModel("a", "Same", true)), domain.toPeopleUiModels())
    }

    @Test fun invalidUiModelsAndNegativeCompletionSequencesAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { PersonUiModel("bad id", "Name", true) }
        assertThrows(IllegalArgumentException::class.java) { PersonUiModel("a", " Name ", true) }
        assertThrows(IllegalArgumentException::class.java) { PeopleActionResult(-1, true) }
        assertNotNull(PeopleActionResult(0, false))
    }
}
