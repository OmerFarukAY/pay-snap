package com.example.paysnap.domain.people

/** Directory status kept separately from the existing identity/display-name model. */
data class ManagedPerson(val person: Person, val isActive: Boolean = true)
