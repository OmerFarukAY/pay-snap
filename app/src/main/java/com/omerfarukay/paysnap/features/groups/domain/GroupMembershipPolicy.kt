package com.omerfarukay.paysnap.features.groups.domain

/**
 * Pure membership evaluation rules used to determine whether live Firestore data
 * indicates the current user has left, been removed from, or lost access to a group.
 */
object GroupMembershipPolicy {

    /**
     * Returns true when the latest observed group/members snapshot suggests the user
     * might no longer be an active member. Callers should confirm against the server
     * before locking the UI into a permanent "removed from group" state.
     */
    fun isRemovedCandidate(
        group: GroupModel?,
        members: List<GroupMember>,
        currentUserUid: String,
    ): Boolean {
        if (currentUserUid.isBlank()) return false
        if (group == null) return true
        if (group.memberUids.isNotEmpty() && currentUserUid !in group.memberUids) return true
        if (members.isNotEmpty() && members.none { it.uid == currentUserUid && !it.hasLeft }) return true
        return false
    }

    /**
     * Evaluates authoritative server-fetched group and member documents.
     * Returns true only when the server positively confirms the user is no longer
     * an active member (or the group has been deleted).
     */
    fun isServerConfirmedRemoved(
        groupExists: Boolean,
        groupMemberUids: List<String>,
        memberDocExists: Boolean,
        memberHasLeft: Boolean,
        currentUserUid: String,
    ): Boolean {
        if (currentUserUid.isBlank()) return false
        if (!groupExists) return true
        if (groupMemberUids.isNotEmpty() && currentUserUid !in groupMemberUids) return true
        if (!memberDocExists || memberHasLeft) return true
        return false
    }

    /**
     * Returns true when a group document returned right after join-request approval
     * confirms the newly approved user is already visible as a member.
     */
    fun isApprovedGroupReadyForUser(
        group: GroupModel?,
        userUid: String,
    ): Boolean {
        if (group == null || userUid.isBlank()) return false
        return group.memberUids.isEmpty() || userUid in group.memberUids
    }
}
