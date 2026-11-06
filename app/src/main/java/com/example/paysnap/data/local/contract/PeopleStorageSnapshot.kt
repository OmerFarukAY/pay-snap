package com.example.paysnap.data.local.contract

/**
 * Detached in-memory transport for a future storage adapter; does not save anything.
 * People/group list order is significant and preserved. A future reader must supply
 * these lists in a stable order; unordered SQL results are not a valid ordering policy.
 * Membership rows may arrive unordered: conversion uses their explicit memberOrder.
 * Retired IDs have set semantics, but duplicate raw rows are rejected on conversion.
 */
class PeopleStorageSnapshot(
    people: List<PersonRecord> = emptyList(),
    groups: List<GroupRecord> = emptyList(),
    memberships: List<GroupMembershipRecord> = emptyList(),
    retiredGroupIds: List<RetiredGroupIdRecord> = emptyList()
) {
    private val personSnapshot = people.toList()
    private val groupSnapshot = groups.toList()
    private val membershipSnapshot = memberships.toList()
    private val retiredSnapshot = retiredGroupIds.toList()

    val people: List<PersonRecord>
        get() = personSnapshot.toList()
    val groups: List<GroupRecord>
        get() = groupSnapshot.toList()
    val memberships: List<GroupMembershipRecord>
        get() = membershipSnapshot.toList()
    val retiredGroupIds: List<RetiredGroupIdRecord>
        get() = retiredSnapshot.toList()
}
