package com.example.paysnap.domain.people

/**
 * An ordered group of distinct person IDs, with no ownership of person records.
 * Empty groups are valid drafts. Membership is independent of display names and may
 * overlap other groups. Input and output lists are copied to protect this snapshot.
 * IDs/names follow Person's text rules; referential integrity against actual people is
 * checked by toSplitParticipants(people), not by this standalone value's constructor.
 *
 * A regular class avoids a generated data-class copy exposing the stored member list.
 */
class PersonGroup(
    val id: String,
    val name: String,
    memberIds: List<String> = emptyList()
) {
    private val memberSnapshot = memberIds.toList()

    val memberIds: List<String>
        get() = memberSnapshot.toList()

    init {
        requirePeopleId(id)
        requirePeopleName(name)
        memberSnapshot.forEach(::requirePeopleId)
        require(memberSnapshot.size == memberSnapshot.toSet().size) {
            "A person cannot occur twice in the same group."
        }
    }

    /** Produces a new value with the same group ID and member order, without persistence. */
    fun renamed(name: String): PersonGroup = PersonGroup(id, name, memberSnapshot)
}
