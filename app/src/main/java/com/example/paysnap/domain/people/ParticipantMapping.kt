package com.example.paysnap.domain.people

import com.example.paysnap.domain.calculator.SplitParticipant

/** Preserves identity exactly; display names never participate in financial identity. */
fun Person.toSplitParticipant(): SplitParticipant = SplitParticipant(id)

/**
 * Resolves references against a supplied person snapshot and preserves group member order.
 * Unknown members and duplicate IDs in the supplied people are rejected; none are silently
 * dropped or replaced. Does not require the group to contain every supplied person.
 * Empty groups yield no participants; a calculator requiring a nonempty list still rejects it.
 */
fun PersonGroup.toSplitParticipants(people: List<Person>): List<SplitParticipant> {
    val peopleById = HashMap<String, Person>()
    for (person in people) {
        require(peopleById.put(person.id, person) == null) { "Person IDs must be unique." }
    }
    return memberIds.map { memberId ->
        requireNotNull(peopleById[memberId]) { "A group member is missing from the supplied people." }
            .toSplitParticipant()
    }
}
