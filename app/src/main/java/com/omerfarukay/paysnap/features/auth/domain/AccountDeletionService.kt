package com.omerfarukay.paysnap.features.auth.domain

import android.content.Context
import android.util.Log
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.core.errors.PresentationSafety
import com.omerfarukay.paysnap.features.auth.data.AuthRepository
import com.omerfarukay.paysnap.features.groups.data.GroupRepository
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import javax.inject.Inject
import javax.inject.Singleton

data class OwnedGroupBlock(
    val group: GroupModel,
    val eligibleNewOwners: List<GroupMember>,
)

/**
 * Orchestrates the multi-step account deletion flow.
 * Exact 1:1 port of lib/features/auth/domain/account_deletion_service.dart.
 */
@Singleton
class AccountDeletionService @Inject constructor(
    private val authRepo: AuthRepository,
    private val groupRepo: GroupRepository,
) {
    suspend fun analyzeOwnershipBlocks(uid: String): List<OwnedGroupBlock> {
        val ownedGroups = groupRepo.getOwnedGroups(uid)
        val blocks = mutableListOf<OwnedGroupBlock>()
        for (group in ownedGroups) {
            val members = groupRepo.getGroupMembersList(group.id)
            val eligibleOwners = members.filter { it.uid != uid && !it.hasLeft }
            if (eligibleOwners.isNotEmpty()) {
                blocks.add(OwnedGroupBlock(group = group, eligibleNewOwners = eligibleOwners))
            }
        }
        return blocks
    }

    suspend fun cleanupUserGroups(uid: String, continueOnError: Boolean = false) {
        PresentationSafety.requireDestructiveActionAllowed()
        val blocks = analyzeOwnershipBlocks(uid)
        if (blocks.isNotEmpty()) {
            throw AppException(
                message = "Ownership transfer required before account deletion.",
                code = "ownership-transfer-required",
            )
        }

        val ownedGroups = groupRepo.getOwnedGroups(uid)
        val memberOnlyGroupIds = groupRepo.getMemberOnlyGroupIds(uid)

        for (group in ownedGroups) {
            try {
                groupRepo.deleteGroup(group.id)
            } catch (e: Throwable) {
                if (!continueOnError) throw e
                Log.w(TAG, "Failed to delete owned group ${group.id}: ${e.message}")
            }
        }

        for (groupId in memberOnlyGroupIds) {
            try {
                groupRepo.leaveGroupAsNonOwner(
                    groupId = groupId,
                    uid = uid,
                    isAccountDeletion = true,
                )
            } catch (e: Throwable) {
                if (!continueOnError) throw e
                Log.w(TAG, "Failed to leave group $groupId: ${e.message}")
            }
            try {
                groupRepo.anonymizeUserInSettlements(groupId = groupId, uid = uid)
            } catch (e: Throwable) {
                if (!continueOnError) throw e
                Log.w(TAG, "Failed to anonymize settlements in $groupId: ${e.message}")
            }
        }
    }

    suspend fun executeFullDeletion(uid: String, activityContext: Context?) {
        PresentationSafety.requireDestructiveActionAllowed()
        // 1. Validate ownership transfer blocks BEFORE any destructive operation
        val blocks = analyzeOwnershipBlocks(uid)
        if (blocks.isNotEmpty()) {
            throw AppException(
                message = "Ownership transfer required before account deletion.",
                code = "ownership-transfer-required",
            )
        }

        // 2. Ensure recent login / re-authenticate BEFORE destroying any user or group data
        authRepo.ensureRecentLoginForDeletion(activityContext)

        // 3. Clean up owned solo groups and soft-leave shared groups
        cleanupUserGroups(uid = uid, continueOnError = false)

        // 4. Anonymize user document and delete user subcollections (chunked)
        authRepo.deleteUserDocument(uid)

        // 5. Delete Firebase Auth account
        authRepo.deleteFirebaseAuthAccount(activityContext)
    }

    companion object {
        private const val TAG = "AccountDeletionService"
    }
}
