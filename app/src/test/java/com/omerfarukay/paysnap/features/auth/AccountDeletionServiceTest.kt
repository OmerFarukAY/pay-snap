package com.omerfarukay.paysnap.features.auth

import android.content.Context
import com.google.firebase.auth.AuthCredential
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.core.errors.AuthCancelledException
import com.omerfarukay.paysnap.core.errors.AuthReauthRequiredException
import com.omerfarukay.paysnap.features.auth.data.AuthRepository
import com.omerfarukay.paysnap.features.auth.domain.AccountDeletionService
import com.omerfarukay.paysnap.features.auth.domain.UserProfile
import com.omerfarukay.paysnap.features.groups.data.GroupRepository
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.domain.JoinRequestModel
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Date

class AccountDeletionServiceTest {

    private val now = Date()

    private fun group(id: String, createdBy: String, memberUids: List<String>) = GroupModel(
        id = id,
        name = "Group $id",
        defaultCurrency = "TRY",
        inviteCode = "DNK-7X2K9P",
        createdBy = createdBy,
        createdAt = now,
        updatedAt = now,
        memberCount = memberUids.size,
        memberUids = memberUids,
    )

    @Test
    fun executeFullDeletion_blocksBeforeReauthOrDeletionWhenOwnedGroupHasOtherActiveMembers() = runTest {
        val events = mutableListOf<String>()
        val authRepo = FakeAuthRepo(events)
        val groupRepo = FakeGroupRepo(
            events = events,
            ownedGroups = listOf(group("g1", "u1", listOf("u1", "u2"))),
            membersByGroup = mapOf(
                "g1" to listOf(
                    GroupMember("u1", "Owner", MemberRole.OWNER, now),
                    GroupMember("u2", "Alice", MemberRole.MEMBER, now),
                )
            ),
        )

        val service = AccountDeletionService(authRepo, groupRepo)
        try {
            service.executeFullDeletion("u1", null)
            fail("Expected ownership-transfer-required exception")
        } catch (e: AppException) {
            assertEquals("ownership-transfer-required", e.code)
        }

        // Neither re-auth nor any destructive call should have executed
        assertTrue(events.isEmpty())
    }

    @Test
    fun executeFullDeletion_whenReauthCancelled_destroysZeroGroupsOrUserDocs() = runTest {
        val events = mutableListOf<String>()
        val authRepo = FakeAuthRepo(events, reauthError = AuthCancelledException())
        val groupRepo = FakeGroupRepo(
            events = events,
            ownedGroups = listOf(group("solo", "u1", listOf("u1"))),
            memberOnlyGroupIds = listOf("shared"),
            membersByGroup = mapOf("solo" to listOf(GroupMember("u1", "Owner", MemberRole.OWNER, now))),
        )

        val service = AccountDeletionService(authRepo, groupRepo)
        try {
            service.executeFullDeletion("u1", null)
            fail("Expected AuthCancelledException")
        } catch (_: AuthCancelledException) {
            // Expected
        }

        assertEquals(listOf("ensureRecentLogin"), events)
    }

    @Test
    fun executeFullDeletion_whenReauthRequiredFails_destroysZeroGroupsOrUserDocs() = runTest {
        val events = mutableListOf<String>()
        val authRepo = FakeAuthRepo(events, reauthError = AuthReauthRequiredException())
        val groupRepo = FakeGroupRepo(
            events = events,
            ownedGroups = listOf(group("solo", "u1", listOf("u1"))),
            memberOnlyGroupIds = listOf("shared"),
            membersByGroup = mapOf("solo" to listOf(GroupMember("u1", "Owner", MemberRole.OWNER, now))),
        )

        val service = AccountDeletionService(authRepo, groupRepo)
        try {
            service.executeFullDeletion("u1", null)
            fail("Expected AuthReauthRequiredException")
        } catch (_: AuthReauthRequiredException) {
            // Expected
        }

        assertEquals(listOf("ensureRecentLogin"), events)
    }

    @Test
    fun executeFullDeletion_runsStrictOrder_reauthThenCleanupThenUserDocThenAuthDelete() = runTest {
        val events = mutableListOf<String>()
        val authRepo = FakeAuthRepo(events)
        val groupRepo = FakeGroupRepo(
            events = events,
            ownedGroups = listOf(group("solo", "u1", listOf("u1"))),
            memberOnlyGroupIds = listOf("shared"),
            membersByGroup = mapOf("solo" to listOf(GroupMember("u1", "Owner", MemberRole.OWNER, now))),
        )

        val service = AccountDeletionService(authRepo, groupRepo)
        service.executeFullDeletion("u1", null)

        assertEquals(
            listOf(
                "ensureRecentLogin",
                "deleteGroup:solo",
                "leaveGroupAsNonOwner:shared:true",
                "anonymizeSettlements:shared",
                "deleteUserDocument:u1",
                "deleteFirebaseAuthAccount",
            ),
            events,
        )
    }

    @Test
    fun executeFullDeletion_whenGroupCleanupFails_abortsBeforeDeletingUserDocOrAuthAccount() = runTest {
        val events = mutableListOf<String>()
        val authRepo = FakeAuthRepo(events)
        val groupRepo = FakeGroupRepo(
            events = events,
            ownedGroups = listOf(group("solo", "u1", listOf("u1"))),
            membersByGroup = mapOf("solo" to listOf(GroupMember("u1", "Owner", MemberRole.OWNER, now))),
            deleteGroupError = AppException("Permission denied", code = "permission-denied"),
        )

        val service = AccountDeletionService(authRepo, groupRepo)
        try {
            service.executeFullDeletion("u1", null)
            fail("Expected group deletion failure to propagate")
        } catch (e: AppException) {
            assertEquals("permission-denied", e.code)
        }

        assertEquals(listOf("ensureRecentLogin", "deleteGroup:solo"), events)
    }

    private class FakeAuthRepo(
        private val events: MutableList<String>,
        private val reauthError: Throwable? = null,
    ) : AuthRepository {
        override val authStateChanges: Flow<String?> = emptyFlow()
        override val linkedProvidersChanges: Flow<List<String>> = emptyFlow()
        override val currentUid: String? = "u1"
        override val isAnonymous: Boolean = false
        override val isRecentLogin: Boolean = false
        override val linkedProviderIds: List<String> = listOf("google.com")
        override val currentEmail: String? = "u1@example.com"

        override suspend fun ensureRecentLoginForDeletion(activityContext: Context?) {
            events.add("ensureRecentLogin")
            reauthError?.let { throw it }
        }

        override suspend fun deleteUserDocument(uid: String) {
            events.add("deleteUserDocument:$uid")
        }

        override suspend fun deleteFirebaseAuthAccount(activityContext: Context?) {
            events.add("deleteFirebaseAuthAccount")
        }

        override suspend fun ensureAnonymousUser(): String = "u1"
        override suspend fun fetchUserProfile(): UserProfile? = null
        override suspend fun saveUserProfile(profile: UserProfile) = Unit
        override suspend fun updateDisplayName(newName: String) = Unit
        override suspend fun updatePreferredCurrency(currencyCode: String) = Unit
        override suspend fun updateLanguageCode(languageCode: String) = Unit
        override suspend fun deleteAccount(activityContext: Context?) = Unit
        override suspend fun linkGoogleAccount(activityContext: Context) = Unit
        override suspend fun linkCredential(credential: AuthCredential) = Unit
        override suspend fun signInWithExistingCredential(credential: AuthCredential) = Unit
        override suspend fun signInWithGoogle(activityContext: Context) = Unit
        override suspend fun signOut() = Unit
    }

    private class FakeGroupRepo(
        private val events: MutableList<String>,
        private val ownedGroups: List<GroupModel> = emptyList(),
        private val memberOnlyGroupIds: List<String> = emptyList(),
        private val membersByGroup: Map<String, List<GroupMember>> = emptyMap(),
        private val deleteGroupError: Throwable? = null,
    ) : GroupRepository {
        override fun watchGuests(groupId: String) = error("Unused in account deletion")
        override suspend fun saveGuest(groupId: String, guestId: String?, name: String) = error("Unused in account deletion")
        override suspend fun archiveGuest(groupId: String, guestId: String) = error("Unused in account deletion")
        override suspend fun restoreGuest(groupId: String, guestId: String) = error("Unused in account deletion")
        override suspend fun renameGroup(groupId: String, name: String) = error("Unused in account deletion")
        override suspend fun getOwnedGroups(uid: String): List<GroupModel> = ownedGroups
        override suspend fun getMemberOnlyGroupIds(uid: String): List<String> = memberOnlyGroupIds
        override suspend fun getGroupMembersList(groupId: String): List<GroupMember> =
            membersByGroup[groupId].orEmpty()

        override suspend fun deleteGroup(groupId: String) {
            events.add("deleteGroup:$groupId")
            deleteGroupError?.let { throw it }
        }

        override suspend fun leaveGroupAsNonOwner(groupId: String, uid: String, isAccountDeletion: Boolean) {
            events.add("leaveGroupAsNonOwner:$groupId:$isAccountDeletion")
        }

        override suspend fun anonymizeUserInSettlements(groupId: String, uid: String) {
            events.add("anonymizeSettlements:$groupId")
        }

        override fun watchUserGroups(uid: String): Flow<List<GroupModel>> = emptyFlow()
        override fun watchGroup(groupId: String): Flow<GroupModel?> = emptyFlow()
        override suspend fun getGroup(groupId: String): GroupModel? = null
        override suspend fun createGroup(name: String, description: String?, defaultCurrency: String, creator: UserProfile): GroupModel =
            throw UnsupportedOperationException()
        override suspend fun resolveInviteCode(inviteCode: String): GroupModel = throw UnsupportedOperationException()
        override suspend fun createJoinRequest(inviteCode: String, user: UserProfile): JoinRequestModel =
            throw UnsupportedOperationException()
        override fun watchGroupJoinRequests(groupId: String): Flow<List<JoinRequestModel>> = emptyFlow()
        override fun watchUserJoinRequests(uid: String): Flow<List<JoinRequestModel>> = emptyFlow()
        override suspend fun approveJoinRequest(groupId: String, request: JoinRequestModel, approvedBy: String) = Unit
        override suspend fun rejectJoinRequest(groupId: String, requestUid: String, rejectedBy: String) = Unit
        override suspend fun undoRejectJoinRequest(groupId: String, requestUid: String) = Unit
        override suspend fun getJoinRequest(groupId: String, uid: String): JoinRequestModel? = null
        override suspend fun cancelJoinRequest(groupId: String, uid: String) = Unit
        override suspend fun deleteUserJoinRequest(groupId: String, uid: String) = Unit
        override fun watchGroupMembers(groupId: String): Flow<List<GroupMember>> = emptyFlow()
        override suspend fun checkIfUserIsMember(groupId: String, uid: String): Boolean = false
        override suspend fun leaveGroup(groupId: String, uid: String) = Unit
        override suspend fun removeMember(groupId: String, uid: String, removedBy: String?) = Unit
        override suspend fun transferOwnership(groupId: String, currentOwnerUid: String, newOwnerUid: String, newOwnerDisplayName: String) = Unit
        override suspend fun updateMemberRole(groupId: String, uid: String, newRole: MemberRole) = Unit
        override fun clearCache() = Unit
    }
}
