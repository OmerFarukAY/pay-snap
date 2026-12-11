package com.omerfarukay.paysnap.features.groups.domain

/**
 * Role-Based Access Control (RBAC) engine for group operations.
 * Exact 1:1 port of lib/features/groups/domain/group_rbac.dart.
 */
class GroupRbac(
    val group: GroupModel,
    val members: List<GroupMember>,
    val currentUserId: String,
) {
    val activeMembers: List<GroupMember>
        get() = members.filter { !it.hasLeft && !it.isGuest }

    val currentMember: GroupMember?
        get() = activeMembers.firstOrNull { it.uid == currentUserId }

    val isCreatorInGroup: Boolean
        get() = activeMembers.any { it.uid == group.createdBy || it.isCreator }

    val creatorMember: GroupMember?
        get() = activeMembers.firstOrNull { it.uid == group.createdBy || it.isCreator }

    val isCurrentUserCreator: Boolean
        get() {
            val m = currentMember ?: return false
            return m.uid == group.createdBy || m.isCreator
        }

    val isCurrentUserAdmin: Boolean
        get() {
            val m = currentMember ?: return false
            if (isCurrentUserCreator) return false
            return m.isAdmin
        }

    val isCurrentUserMember: Boolean
        get() {
            val m = currentMember ?: return false
            return !isCurrentUserCreator && !isCurrentUserAdmin
        }

    val isCurrentUserAdminOrCreator: Boolean
        get() = isCurrentUserCreator || isCurrentUserAdmin

    val activeAdminCount: Int
        get() = activeMembers.count { it.isAdmin }

    fun canKick(target: GroupMember): Boolean {
        if (currentMember == null || target.hasLeft || target.uid == currentUserId) {
            return false
        }
        val targetIsCreator = target.uid == group.createdBy || target.isCreator
        if (isCurrentUserCreator) return true
        if (isCurrentUserAdmin) return !targetIsCreator && !target.isAdmin
        return false
    }

    val canAddMembers: Boolean get() = isCurrentUserAdminOrCreator
    val canAcceptInvitations: Boolean get() = isCurrentUserAdminOrCreator

    val isCurrentUserEffectiveLeader: Boolean
        get() = isCurrentUserCreator || (isCurrentUserAdmin && !isCreatorInGroup)

    fun canPromoteToAdmin(target: GroupMember): Boolean {
        if (!isCurrentUserEffectiveLeader || target.hasLeft || target.uid == currentUserId) {
            return false
        }
        val targetIsCreator = target.uid == group.createdBy || target.isCreator
        return !targetIsCreator && target.role == MemberRole.MEMBER
    }

    fun canDemoteFromAdmin(target: GroupMember): Boolean {
        if (!isCurrentUserEffectiveLeader || target.hasLeft || target.uid == currentUserId) {
            return false
        }
        val targetIsCreator = target.uid == group.createdBy || target.isCreator
        return !targetIsCreator && target.isAdmin
    }

    val canLeave: Boolean
        get() {
            if (currentMember == null) return false
            if (isCurrentUserCreator) return activeAdminCount >= 1
            if (isCurrentUserAdmin) {
                return if (isCreatorInGroup) true else activeAdminCount > 1
            }
            return isCreatorInGroup || activeAdminCount >= 1
        }

    val isBlockedCreatorMustPromoteAdmin: Boolean
        get() = currentMember != null && isCurrentUserCreator && activeAdminCount == 0

    val isBlockedLastAdmin: Boolean
        get() = currentMember != null && (
            (isCurrentUserAdmin && !isCreatorInGroup && activeAdminCount <= 1) ||
                (!isCreatorInGroup && activeAdminCount == 0)
            )

    val canDeleteGroup: Boolean
        get() {
            if (currentMember == null) return false
            return if (isCreatorInGroup) isCurrentUserCreator else isCurrentUserAdmin
        }

    fun resolveRole(member: GroupMember): MemberRole = when {
        member.uid == group.createdBy || member.isCreator -> MemberRole.OWNER
        member.isAdmin -> MemberRole.ADMIN
        else -> MemberRole.MEMBER
    }
}
