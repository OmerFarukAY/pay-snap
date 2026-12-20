package com.omerfarukay.paysnap.features.auth

import android.content.Context
import com.google.firebase.Timestamp
import com.google.firebase.auth.AuthCredential
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.features.auth.data.AuthRepository
import com.omerfarukay.paysnap.features.auth.domain.AccountDeletionService
import com.omerfarukay.paysnap.features.auth.domain.UserProfile
import com.omerfarukay.paysnap.features.groups.data.GroupRepository
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.domain.GuestParticipant
import com.omerfarukay.paysnap.features.groups.domain.JoinRequestModel
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Date

class UserProfileAndAuthEdgeCasesTest {

    private val now = Date(1_700_000_000_000L)

    @Test
    fun userProfile_toMapAndFromMap_roundTripsAndAppliesFallbacks() {
        val original = UserProfile(
            uid = "u1",
            displayName = "Omer",
            preferredCurrency = "EUR",
            languageCode = "tr",
            createdAt = now,
            updatedAt = now,
        )
        val parsed = UserProfile.fromMap(original.toMap(), "ignored-doc-id")
        assertEquals(original, parsed)

        val fallback = UserProfile.fromMap(emptyMap(), "doc-123")
        assertEquals("doc-123", fallback.uid)
        assertEquals("", fallback.displayName)
        assertEquals("TRY", fallback.preferredCurrency)
        assertEquals("en", fallback.languageCode)
        assertNotNull(fallback.createdAt)
        assertNotNull(fallback.updatedAt)
    }

    @Test
    fun userProfile_fromMap_parsesAllSupportedDateFormats() {
        val tsDate = Date(1_700_000_123_000L)
        val millis = 1_700_000_456_789L

        val withTimestamp = UserProfile.fromMap(
            mapOf("createdAt" to Timestamp(tsDate), "updatedAt" to tsDate),
            "u1",
        )
        assertEquals(tsDate.time, withTimestamp.createdAt.time)
        assertEquals(tsDate.time, withTimestamp.updatedAt.time)

        val withLongAndUtcIso = UserProfile.fromMap(
            mapOf(
                "createdAt" to millis,
                "updatedAt" to "2026-05-10T12:30:45.123Z",
            ),
            "u1",
        )
        assertEquals(millis, withLongAndUtcIso.createdAt.time)
        assertTrue(withLongAndUtcIso.updatedAt.time > 0L)

        val withOffsetAndInvalid = UserProfile.fromMap(
            mapOf(
                "createdAt" to "2026-05-10T12:30:45+03:00",
                "updatedAt" to "not-a-date",
            ),
            "u1",
        )
        assertTrue(withOffsetAndInvalid.createdAt.time > 0L)
        assertNotNull(withOffsetAndInvalid.updatedAt)

        val withUtcNoMillisAndOffsetMillis = UserProfile.fromMap(
            mapOf(
                "createdAt" to "2026-05-10T12:30:45Z",
                "updatedAt" to "2026-05-10T12:30:45.500+03:00",
            ),
            "u1",
        )
        assertTrue(withUtcNoMillisAndOffsetMillis.createdAt.time > 0L)
        assertTrue(withUtcNoMillisAndOffsetMillis.updatedAt.time > 0L)
    }

    @Test
    fun accountDeletionService_softLeftOtherMembersDoNotBlockOwnedGroupDeletion() = runTest {
        val group = GroupModel(
            id = "g-solo",
            name = "Solo",
            defaultCurrency = "TRY",
            inviteCode = "DNK-123456",
            createdBy = "u1",
            createdAt = now,
            updatedAt = now,
            memberCount = 1,
            memberUids = listOf("u1"),
        )
        val groupRepo = FakeGroupRepo(
            ownedGroups = listOf(group),
            membersByGroup = mapOf(
                "g-solo" to listOf(
                    GroupMember("u1", "Owner", MemberRole.OWNER, now),
                    GroupMember("u2", "Former Member", MemberRole.MEMBER, now, leftAt = now),
                )
            ),
        )
        val service = AccountDeletionService(FakeAuthRepo(), groupRepo)

        val blocks = service.analyzeOwnershipBlocks("u1")
        assertTrue(blocks.isEmpty())

        service.cleanupUserGroups("u1", continueOnError = false)
        assertEquals(listOf("g-solo"), groupRepo.deletedGroups)
    }

    @Test
    fun accountDeletionService_cleanupUserGroups_respectsContinueOnErrorFlag() = runTest {
        val owned1 = GroupModel("g1", "G1", null, "TRY", "DNK-111111", "u1", now, now, 1, listOf("u1"))
        val owned2 = GroupModel("g2", "G2", null, "TRY", "DNK-222222", "u1", now, now, 1, listOf("u1"))

        val groupRepoFailFast = FakeGroupRepo(
            ownedGroups = listOf(owned1, owned2),
            memberOnlyGroupIds = listOf("m1", "m2"),
            membersByGroup = mapOf(
                "g1" to listOf(GroupMember("u1", "Owner", MemberRole.OWNER, now)),
                "g2" to listOf(GroupMember("u1", "Owner", MemberRole.OWNER, now)),
            ),
            failDeleteForGroupId = "g1",
            failLeaveForGroupId = "m1",
        )
        val failFastService = AccountDeletionService(FakeAuthRepo(), groupRepoFailFast)
        try {
            failFastService.cleanupUserGroups("u1", continueOnError = false)
            fail("Expected AppException when continueOnError = false")
        } catch (e: AppException) {
            assertEquals("delete-failed", e.code)
        }
        assertTrue(groupRepoFailFast.deletedGroups.isEmpty())
        assertTrue(groupRepoFailFast.leftGroups.isEmpty())

        val groupRepoBestEffort = FakeGroupRepo(
            ownedGroups = listOf(owned1, owned2),
            memberOnlyGroupIds = listOf("m1", "m2"),
            membersByGroup = mapOf(
                "g1" to listOf(GroupMember("u1", "Owner", MemberRole.OWNER, now)),
                "g2" to listOf(GroupMember("u1", "Owner", MemberRole.OWNER, now)),
            ),
            failDeleteForGroupId = "g1",
            failLeaveForGroupId = "m1",
        )
        val bestEffortService = AccountDeletionService(FakeAuthRepo(), groupRepoBestEffort)
        bestEffortService.cleanupUserGroups("u1", continueOnError = true)
        assertEquals(listOf("g2"), groupRepoBestEffort.deletedGroups)
        assertEquals(listOf("m2"), groupRepoBestEffort.leftGroups)
        assertEquals(listOf("m1", "m2"), groupRepoBestEffort.anonymizedGroups)
    }

    private class FakeAuthRepo : AuthRepository {
        override val authStateChanges: Flow<String?> = emptyFlow()
        override val linkedProvidersChanges: Flow<List<String>> = emptyFlow()
        override val currentUid: String? = "u1"
        override val isAnonymous: Boolean = false
        override val isRecentLogin: Boolean = true
        override val linkedProviderIds: List<String> = emptyList()
        override val currentEmail: String? = null
        override suspend fun ensureAnonymousUser(): String = "u1"
        override suspend fun fetchUserProfile(): UserProfile? = null
        override suspend fun saveUserProfile(profile: UserProfile) = Unit
        override suspend fun updateDisplayName(newName: String) = Unit
        override suspend fun updatePreferredCurrency(currencyCode: String) = Unit
        override suspend fun updateLanguageCode(languageCode: String) = Unit
        override suspend fun deleteAccount(activityContext: Context?) = Unit
        override suspend fun ensureRecentLoginForDeletion(activityContext: Context?) = Unit
        override suspend fun deleteFirebaseAuthAccount(activityContext: Context?) = Unit
        override suspend fun deleteUserDocument(uid: String) = Unit
        override suspend fun linkGoogleAccount(activityContext: Context) = Unit
        override suspend fun linkCredential(credential: AuthCredential) = Unit
        override suspend fun signInWithExistingCredential(credential: AuthCredential) = Unit
        override suspend fun signInWithGoogle(activityContext: Context) = Unit
        override suspend fun signOut() = Unit
    }

    private class FakeGroupRepo(
        private val ownedGroups: List<GroupModel> = emptyList(),
        private val memberOnlyGroupIds: List<String> = emptyList(),
        private val membersByGroup: Map<String, List<GroupMember>> = emptyMap(),
        private val failDeleteForGroupId: String? = null,
        private val failLeaveForGroupId: String? = null,
    ) : GroupRepository {
        val deletedGroups = mutableListOf<String>()
        val leftGroups = mutableListOf<String>()
        val anonymizedGroups = mutableListOf<String>()

        override suspend fun getOwnedGroups(uid: String): List<GroupModel> = ownedGroups
        override suspend fun getMemberOnlyGroupIds(uid: String): List<String> = memberOnlyGroupIds
        override suspend fun getGroupMembersList(groupId: String): List<GroupMember> =
            membersByGroup[groupId].orEmpty()

        override suspend fun deleteGroup(groupId: String) {
            if (groupId == failDeleteForGroupId) throw AppException("Delete failed", "delete-failed")
            deletedGroups.add(groupId)
        }

        override suspend fun leaveGroupAsNonOwner(groupId: String, uid: String, isAccountDeletion: Boolean) {
            if (groupId == failLeaveForGroupId) throw AppException("Leave failed", "leave-failed")
            leftGroups.add(groupId)
        }

        override suspend fun anonymizeUserInSettlements(groupId: String, uid: String) {
            anonymizedGroups.add(groupId)
        }

        override fun watchGuests(groupId: String): Flow<List<GuestParticipant>> = emptyFlow()
        override suspend fun saveGuest(groupId: String, guestId: String?, name: String) = Unit
        override suspend fun archiveGuest(groupId: String, guestId: String) = Unit
        override suspend fun restoreGuest(groupId: String, guestId: String) = Unit
        override suspend fun renameGroup(groupId: String, name: String) = Unit
        override fun watchUserGroups(uid: String): Flow<List<GroupModel>> = emptyFlow()
        override fun watchGroup(groupId: String): Flow<GroupModel?> = emptyFlow()
        override suspend fun getGroup(groupId: String): GroupModel? = null
        override suspend fun createGroup(name: String, description: String?, defaultCurrency: String, creator: UserProfile): GroupModel =
            error("unused")
        override suspend fun resolveInviteCode(inviteCode: String): GroupModel = error("unused")
        override suspend fun createJoinRequest(inviteCode: String, user: UserProfile): JoinRequestModel = error("unused")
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
