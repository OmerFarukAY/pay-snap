package com.example.paysnap.domain.calculator

/** A participant identified independently of their display name. IDs are case-sensitive. */
data class SplitParticipant(val id: String) {
    init {
        require(id.isNotBlank()) { "Participant ID must not be blank." }
    }
}
