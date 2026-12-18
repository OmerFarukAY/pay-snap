package com.omerfarukay.paysnap.features.groups

import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupMembershipPolicy
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class GroupMembershipPolicyTest {
    private val now = Date()

    private fun sampleGroup(memberUids: List<String> = listOf("owner", "joiner")) = GroupModel(
        id = "g1",
        name = "Denk Test",
        defaultCurrency = "TRY",
        inviteCode = "DNK-123456",
        createdBy = "owner",
        createdAt = now,
        updatedAt = now,
        memberCount = memberUids.size,
        memberUids = memberUids,
    )

    private fun member(uid: String, role: MemberRole = MemberRole.MEMBER, leftAt: Date? = null) = GroupMember(
        uid = uid,
        displayName = uid,
        role = role,
        joinedAt = now,
        leftAt = leftAt,
    )

    @Test
    fun isRemovedCandidate_falseForActiveNewlyJoinedMember() {
        val group = sampleGroup(listOf("owner", "joiner"))
        val members = listOf(member("owner", MemberRole.OWNER), member("joiner"))

        assertFalse(GroupMembershipPolicy.isRemovedCandidate(group, members, "joiner"))
    }

    @Test
    fun isRemovedCandidate_falseWhenMembersNotLoadedYetAndUserInMemberUids() {
        val group = sampleGroup(listOf("owner", "joiner"))

        assertFalse(GroupMembershipPolicy.isRemovedCandidate(group, emptyList(), "joiner"))
    }

    @Test
    fun isRemovedCandidate_trueWhenGroupIsNullOrUserMissingOrLeft() {
        val groupWithoutJoiner = sampleGroup(listOf("owner"))
        val groupWithJoiner = sampleGroup(listOf("owner", "joiner"))

        assertTrue(GroupMembershipPolicy.isRemovedCandidate(null, emptyList(), "joiner"))
        assertTrue(GroupMembershipPolicy.isRemovedCandidate(groupWithoutJoiner, emptyList(), "joiner"))
        assertTrue(
            GroupMembershipPolicy.isRemovedCandidate(
                group = groupWithJoiner,
                members = listOf(member("owner", MemberRole.OWNER), member("joiner", leftAt = now)),
                currentUserUid = "joiner",
            )
        )
        assertTrue(
            GroupMembershipPolicy.isRemovedCandidate(
                group = groupWithJoiner,
                members = listOf(member("owner", MemberRole.OWNER)),
                currentUserUid = "joiner",
            )
        )
    }

    @Test
    fun isRemovedCandidate_falseWhenUidIsBlank() {
        assertFalse(GroupMembershipPolicy.isRemovedCandidate(null, emptyList(), ""))
    }

    @Test
    fun isServerConfirmedRemoved_falseWhenServerConfirmsActiveMembership() {
        assertFalse(
            GroupMembershipPolicy.isServerConfirmedRemoved(
                groupExists = true,
                groupMemberUids = listOf("owner", "joiner"),
                memberDocExists = true,
                memberHasLeft = false,
                currentUserUid = "joiner",
            )
        )
    }

    @Test
    fun isServerConfirmedRemoved_trueWhenDeletedUnlistedMissingOrSoftLeft() {
        assertTrue(
            GroupMembershipPolicy.isServerConfirmedRemoved(
                groupExists = false,
                groupMemberUids = emptyList(),
                memberDocExists = false,
                memberHasLeft = false,
                currentUserUid = "joiner",
            )
        )
        assertTrue(
            GroupMembershipPolicy.isServerConfirmedRemoved(
                groupExists = true,
                groupMemberUids = listOf("owner"),
                memberDocExists = true,
                memberHasLeft = false,
                currentUserUid = "joiner",
            )
        )
        assertTrue(
            GroupMembershipPolicy.isServerConfirmedRemoved(
                groupExists = true,
                groupMemberUids = listOf("owner", "joiner"),
                memberDocExists = false,
                memberHasLeft = false,
                currentUserUid = "joiner",
            )
        )
        assertTrue(
            GroupMembershipPolicy.isServerConfirmedRemoved(
                groupExists = true,
                groupMemberUids = listOf("owner", "joiner"),
                memberDocExists = true,
                memberHasLeft = true,
                currentUserUid = "joiner",
            )
        )
    }

    @Test
    fun isApprovedGroupReadyForUser_requiresUserPresenceWhenMemberUidsPopulated() {
        assertTrue(GroupMembershipPolicy.isApprovedGroupReadyForUser(sampleGroup(listOf("owner", "joiner")), "joiner"))
        assertTrue(GroupMembershipPolicy.isApprovedGroupReadyForUser(sampleGroup(emptyList()), "joiner"))
        assertFalse(GroupMembershipPolicy.isApprovedGroupReadyForUser(sampleGroup(listOf("owner")), "joiner"))
        assertFalse(GroupMembershipPolicy.isApprovedGroupReadyForUser(null, "joiner"))
        assertFalse(GroupMembershipPolicy.isApprovedGroupReadyForUser(sampleGroup(listOf("owner", "joiner")), ""))
    }
}
