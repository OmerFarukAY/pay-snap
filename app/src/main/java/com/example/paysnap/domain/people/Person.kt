package com.example.paysnap.domain.people

/**
 * A person's caller-supplied stable ID and display name. No ID/time is generated here.
 * IDs are case-sensitive, whitespace/control-free opaque strings. Names must be nonblank,
 * trimmed and control-free; internal spaces, Unicode and case are preserved exactly.
 * Validation rejects noncanonical input instead of silently rewriting identity or text.
 */
data class Person(val id: String, val displayName: String) {
    init {
        requirePeopleId(id)
        requirePeopleName(displayName)
    }

    /** A new value with the same identity; existing allocations remain attached to that ID. */
    fun renamed(displayName: String): Person = copy(displayName = displayName)
}

internal fun requirePeopleId(id: String) {
    require(id.isNotBlank() && id.none { it.isWhitespace() || it.isISOControl() }) {
        "ID must not be blank or contain whitespace/control characters."
    }
}

internal fun requirePeopleName(name: String) {
    require(name.isNotBlank() && name == name.trim() && name.none { it.isISOControl() }) {
        "Name must be nonblank, trimmed and control-free."
    }
}
