package com.example.paysnap.data.local.contract

/**
 * Dependency-free storage records, NOT Room entities or persisted tables.
 * Raw input may be invalid: [PeopleStorageSnapshot.toDomainState] validates the entire
 * snapshot before it can become domain state. No identity or text is normalized.
 */
data class PersonRecord(val id: String, val displayName: String, val isActive: Boolean)

data class GroupRecord(val id: String, val name: String)

/** Order is local to a group, nonnegative and unique; gaps are allowed after removal. */
data class GroupMembershipRecord(val groupId: String, val personId: String, val memberOrder: Int)

data class RetiredGroupIdRecord(val id: String)
