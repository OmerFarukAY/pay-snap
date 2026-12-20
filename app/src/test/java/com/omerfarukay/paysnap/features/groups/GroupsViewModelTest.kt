package com.omerfarukay.paysnap.features.groups

import android.content.Context
import android.content.ContextWrapper
import com.google.firebase.auth.AuthCredential
import androidx.lifecycle.ViewModelStore
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.features.auth.data.AuthRepository
import com.omerfarukay.paysnap.features.auth.domain.UserProfile
import com.omerfarukay.paysnap.features.expenses.data.ExpenseRepository
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import com.omerfarukay.paysnap.features.groups.data.GroupRepository
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.domain.GuestParticipant
import com.omerfarukay.paysnap.features.groups.domain.JoinRequestModel
import com.omerfarukay.paysnap.features.groups.domain.JoinRequestStatus
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import com.omerfarukay.paysnap.features.groups.presentation.GroupsViewModel
import com.omerfarukay.paysnap.features.settlements.data.SettlementRepository
import com.omerfarukay.paysnap.features.settlements.domain.SettlementRecord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Date

@OptIn(ExperimentalCoroutinesApi::class)
class GroupsViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val viewModelStore = ViewModelStore()
    private val now = Date()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        testDispatcher.scheduler.advanceUntilIdle()
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        authRepo: FakeAuthRepository = FakeAuthRepository(),
        groupRepo: FakeGroupRepository = FakeGroupRepository(),
        expenseRepo: FakeExpenseRepository = FakeExpenseRepository(),
        settlementRepo: FakeSettlementRepository = FakeSettlementRepository(),
    ): GroupsViewModel {
        val context = TestFilesContext(tempFolder.newFolder())
        return GroupsViewModel(
            appContext = context,
            authRepository = authRepo,
            groupRepository = groupRepo,
            expenseRepository = expenseRepo,
            settlementRepository = settlementRepo,
        ).also { viewModelStore.put("vm_${System.nanoTime()}", it) }
    }

    private fun sampleGroup(
        id: String = "g1",
        createdBy: String = "owner",
        memberUids: List<String> = listOf("owner", "u1"),
        memberCount: Int = memberUids.size,
    ) = GroupModel(
        id = id,
        name = "Denk Test",
        defaultCurrency = "TRY",
        inviteCode = "DNK-123456",
        createdBy = createdBy,
        createdAt = now,
        updatedAt = now,
        memberCount = memberCount,
        memberUids = memberUids,
    )

    private fun sampleJoinRequest(
        groupId: String = "g1",
        uid: String = "u1",
        status: JoinRequestStatus = JoinRequestStatus.PENDING,
    ) = JoinRequestModel(
        id = uid,
        groupId = groupId,
        uid = uid,
        displayName = "Joiner",
        status = status,
        inviteCode = "DNK-123456",
        createdAt = now,
        updatedAt = now,
        groupName = "Denk Test",
        defaultCurrency = "TRY",
    )

    @Test
    fun signedOutState_setsIsLoadingFalseWithEmptyGroupsAndPendingRequests() = runTest(testDispatcher) {
        val authRepo = FakeAuthRepository(initialUid = null)
        val viewModel = createViewModel(authRepo = authRepo)

        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertTrue(state.groups.isEmpty())
        assertTrue(state.pendingRequests.isEmpty())
        assertNull(state.error)
    }

    @Test
    fun signedInState_emitsGroupsAndFiltersPendingRequestsOnly() = runTest(testDispatcher) {
        val authRepo = FakeAuthRepository(initialUid = "u1")
        val groupRepo = FakeGroupRepository()
        val group = sampleGroup("g1")
        val pending = sampleJoinRequest("g2", "u1", JoinRequestStatus.PENDING)
        val rejected = sampleJoinRequest("g3", "u1", JoinRequestStatus.REJECTED)
        val cancelled = sampleJoinRequest("g4", "u1", JoinRequestStatus.CANCELLED)

        groupRepo.userGroupsFlow.value = listOf(group)
        groupRepo.userJoinRequestsFlow.value = listOf(pending, rejected, cancelled)

        val viewModel = createViewModel(authRepo = authRepo, groupRepo = groupRepo)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals(listOf(group), state.groups)
        assertEquals(listOf(pending), state.pendingRequests)
        assertNull(state.error)
    }

    @Test
    fun watchUserGroupsError_populatesErrorAndRetryLoadGroupsRecovers() = runTest(testDispatcher) {
        val authRepo = FakeAuthRepository(initialUid = "u1")
        val groupRepo = FakeGroupRepository()
        val group = sampleGroup("g1")
        var shouldThrow = true
        groupRepo.watchUserGroupsFactory = {
            if (shouldThrow) {
                flow { throw AppException("Network unavailable", "unavailable") }
            } else {
                flowOf(listOf(group))
            }
        }

        val viewModel = createViewModel(authRepo = authRepo, groupRepo = groupRepo)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals("unavailable", (viewModel.uiState.value.error as? AppException)?.code)

        shouldThrow = false
        viewModel.retryLoadGroups()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.error)
        assertEquals(listOf(group), viewModel.uiState.value.groups)
    }

    @Test
    fun handleApprovedRequest_happyPath_deletesMirrorAndEmitsNavigation() = runTest(testDispatcher) {
        val authRepo = FakeAuthRepository(initialUid = "u1")
        val groupRepo = FakeGroupRepository()
        val readyGroup = sampleGroup("g1", memberUids = listOf("owner", "u1"))
        groupRepo.getGroupHandler = { readyGroup }

        val viewModel = createViewModel(authRepo = authRepo, groupRepo = groupRepo)
        val emitted = mutableListOf<GroupModel>()
        val collectJob = launch { viewModel.approvedGroupNavigation.collect { emitted.add(it) } }
        runCurrent()

        groupRepo.userJoinRequestsFlow.value = listOf(
            sampleJoinRequest("g1", "u1", JoinRequestStatus.APPROVED)
        )
        advanceUntilIdle()

        assertEquals(listOf("g1" to "u1"), groupRepo.deletedUserJoinRequests)
        assertEquals(listOf(readyGroup), emitted)
        collectJob.cancel()
    }

    @Test
    fun handleApprovedRequest_transientRace_retriesAfterDelayAndEmitsNavigation() = runTest(testDispatcher) {
        val authRepo = FakeAuthRepository(initialUid = "u1")
        val groupRepo = FakeGroupRepository()
        val staleGroup = sampleGroup("g1", memberUids = listOf("owner"))
        val readyGroup = sampleGroup("g1", memberUids = listOf("owner", "u1"))
        var calls = 0
        groupRepo.getGroupHandler = {
            calls += 1
            if (calls == 1) staleGroup else readyGroup
        }

        val viewModel = createViewModel(authRepo = authRepo, groupRepo = groupRepo)
        val emitted = mutableListOf<GroupModel>()
        val collectJob = launch { viewModel.approvedGroupNavigation.collect { emitted.add(it) } }
        runCurrent()

        groupRepo.userJoinRequestsFlow.value = listOf(
            sampleJoinRequest("g1", "u1", JoinRequestStatus.APPROVED)
        )
        runCurrent()

        assertEquals(1, calls)
        assertTrue(emitted.isEmpty())

        advanceTimeBy(300L)
        advanceUntilIdle()

        assertEquals(2, calls)
        assertEquals(listOf("g1" to "u1"), groupRepo.deletedUserJoinRequests)
        assertEquals(listOf(readyGroup), emitted)
        collectJob.cancel()
    }

    @Test
    fun handleApprovedRequest_doubleFailure_cleansUpMirrorWithoutNavigating() = runTest(testDispatcher) {
        val authRepo = FakeAuthRepository(initialUid = "u1")
        val groupRepo = FakeGroupRepository()
        var calls = 0
        groupRepo.getGroupHandler = {
            calls += 1
            throw AppException("Permission denied", "permission-denied")
        }

        val viewModel = createViewModel(authRepo = authRepo, groupRepo = groupRepo)
        val emitted = mutableListOf<GroupModel>()
        val collectJob = launch { viewModel.approvedGroupNavigation.collect { emitted.add(it) } }
        runCurrent()

        groupRepo.userJoinRequestsFlow.value = listOf(
            sampleJoinRequest("g1", "u1", JoinRequestStatus.APPROVED)
        )
        advanceTimeBy(300L)
        advanceUntilIdle()

        assertEquals(2, calls)
        assertEquals(listOf("g1" to "u1"), groupRepo.deletedUserJoinRequests)
        assertTrue(emitted.isEmpty())
        collectJob.cancel()
    }

    @Test
    fun handleApprovedRequest_deduplicatesConcurrentEmissionsForSameGroup() = runTest(testDispatcher) {
        val authRepo = FakeAuthRepository(initialUid = "u1")
        val groupRepo = FakeGroupRepository()
        val gate = CompletableDeferred<Unit>()
        val readyGroup = sampleGroup("g1", memberUids = listOf("owner", "u1"))
        var getGroupCalls = 0
        groupRepo.getGroupHandler = {
            getGroupCalls += 1
            gate.await()
            readyGroup
        }

        val viewModel = createViewModel(authRepo = authRepo, groupRepo = groupRepo)
        val emitted = mutableListOf<GroupModel>()
        val collectJob = launch { viewModel.approvedGroupNavigation.collect { emitted.add(it) } }
        runCurrent()

        // First emission starts handling g1 and suspends at gate.await()
        groupRepo.userJoinRequestsFlow.value = listOf(
            sampleJoinRequest("g1", "u1", JoinRequestStatus.APPROVED)
        )
        runCurrent()

        // Second emission (e.g., user_groups updated concurrently) arrives while g1 is in flight
        groupRepo.userGroupsFlow.value = listOf(readyGroup)
        runCurrent()

        assertEquals(1, getGroupCalls)

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, getGroupCalls)
        assertEquals(1, emitted.size)
        collectJob.cancel()
    }

    @Test
    fun confirmRemovedFromGroup_forwardsRepositoryServerCheckResult() = runTest(testDispatcher) {
        val groupRepo = FakeGroupRepository()
        val viewModel = createViewModel(groupRepo = groupRepo)

        groupRepo.serverRemovedResult = false
        assertFalse(viewModel.confirmRemovedFromGroup("g1", "u1"))

        groupRepo.serverRemovedResult = true
        assertTrue(viewModel.confirmRemovedFromGroup("g1", "u1"))

        assertEquals(listOf("g1" to "u1", "g1" to "u1"), groupRepo.serverRemovedChecks)
    }

    @Test
    fun watchGroupDashboardData_combinesAllStreamsAndProjectsGuestsIntoFinancialMembers() = runTest(testDispatcher) {
        val groupRepo = FakeGroupRepository()
        val expenseRepo = FakeExpenseRepository()
        val settlementRepo = FakeSettlementRepository()
        val group = sampleGroup("g1")
        val member = GroupMember("u1", "Alice", MemberRole.OWNER, now)
        val guest = GuestParticipant("guest:12345678-0000-4000-8000-000000000001", "Bob")
        val expense = ExpenseModel(
            id = "e1",
            groupId = "g1",
            title = "Coffee",
            category = ExpenseCategory.FOOD,
            currency = "TRY",
            totalMinor = 1000L,
            date = now,
            splitMethod = SplitMethod.EQUAL,
            payers = mapOf("u1" to 1000L),
            participants = listOf("u1", guest.id),
            splits = mapOf("u1" to 500L, guest.id to 500L),
            createdBy = "u1",
            createdAt = now,
            updatedAt = now,
        )
        val settlement = SettlementRecord(
            id = "s1",
            groupId = "g1",
            fromUid = guest.id,
            fromName = "Bob",
            toUid = "u1",
            toName = "Alice",
            amountMinor = 500L,
            currency = "TRY",
            settledAt = now,
            createdBy = "u1",
        )

        groupRepo.groupFlow.value = group
        groupRepo.membersFlow.value = listOf(member)
        groupRepo.guestsFlow.value = listOf(guest)
        expenseRepo.expensesFlow.value = listOf(expense)
        settlementRepo.settlementsFlow.value = listOf(settlement)

        val viewModel = createViewModel(
            groupRepo = groupRepo,
            expenseRepo = expenseRepo,
            settlementRepo = settlementRepo,
        )
        val data = viewModel.watchGroupDashboardData("g1").first()

        assertEquals(group, data.group)
        assertEquals(listOf(member), data.members)
        assertEquals(listOf(expense), data.expenses)
        assertEquals(listOf(settlement), data.settlements)
        assertEquals(listOf(guest), data.guests)
        assertEquals(2, data.financialMembers.size)
        assertEquals(guest.id, data.financialMembers[1].uid)
        assertEquals("Bob", data.financialMembers[1].displayName)
    }

    @Test
    fun watchPendingRequestsCountForGroup_respectsRoleAndActiveStatus() = runTest(testDispatcher) {
        val groupRepo = FakeGroupRepository()
        val group = sampleGroup("g1", createdBy = "owner")
        groupRepo.groupJoinRequestsFlow.value = listOf(
            sampleJoinRequest("g1", "u3"),
            sampleJoinRequest("g1", "u4"),
        )
        val viewModel = createViewModel(groupRepo = groupRepo)

        // Creator sees count immediately
        assertEquals(2, viewModel.watchPendingRequestsCountForGroup(group, "owner").first())
        assertEquals(1, groupRepo.watchGroupJoinRequestsCalls)

        // Active admin sees count
        groupRepo.membersFlow.value = listOf(
            GroupMember("owner", "Owner", MemberRole.OWNER, now),
            GroupMember("admin1", "Admin", MemberRole.ADMIN, now),
            GroupMember("adminLeft", "Left Admin", MemberRole.ADMIN, now, leftAt = now),
            GroupMember("member1", "Member", MemberRole.MEMBER, now),
        )
        assertEquals(2, viewModel.watchPendingRequestsCountForGroup(group, "admin1").first())
        assertEquals(2, groupRepo.watchGroupJoinRequestsCalls)

        // Regular member, departed admin, and blank user get 0 without subscribing to joinRequests
        assertEquals(0, viewModel.watchPendingRequestsCountForGroup(group, "member1").first())
        assertEquals(0, viewModel.watchPendingRequestsCountForGroup(group, "adminLeft").first())
        assertEquals(0, viewModel.watchPendingRequestsCountForGroup(group, "").first())
        assertEquals(2, groupRepo.watchGroupJoinRequestsCalls)
    }

    @Test
    fun watchActiveMemberCount_excludesLeftMembersAndFallsBackOnError() = runTest(testDispatcher) {
        val groupRepo = FakeGroupRepository()
        val group = sampleGroup("g1", memberCount = 7)
        groupRepo.membersFlow.value = listOf(
            GroupMember("u1", "A", MemberRole.OWNER, now),
            GroupMember("u2", "B", MemberRole.MEMBER, now),
            GroupMember("u3", "C", MemberRole.MEMBER, now, leftAt = now),
        )
        val viewModel = createViewModel(groupRepo = groupRepo)

        assertEquals(2, viewModel.watchActiveMemberCount(group).first())

        groupRepo.watchGroupMembersFactory = { flow { throw AppException("fail", "unavailable") } }
        assertEquals(7, viewModel.watchActiveMemberCount(group).first())
    }

    @Test
    fun resolveInviteAndStatus_skipsJoinRequestLookupForExistingMemberAndBlankUid() = runTest(testDispatcher) {
        val groupRepo = FakeGroupRepository()
        val group = sampleGroup("g1")
        val pending = sampleJoinRequest("g1", "u2")
        groupRepo.resolvedInviteGroup = group
        groupRepo.joinRequestByKey["g1" to "u2"] = pending

        val viewModel = createViewModel(groupRepo = groupRepo)

        // Already a member -> skips getJoinRequest
        groupRepo.memberCheckByKey["g1" to "u1"] = true
        val alreadyMemberPreview = viewModel.resolveInviteAndStatus("DNK-123456", "u1")
        assertTrue(alreadyMemberPreview.isAlreadyMember)
        assertNull(alreadyMemberPreview.existingRequest)
        assertEquals(0, groupRepo.getJoinRequestCalls)

        // Not a member -> fetches getJoinRequest
        groupRepo.memberCheckByKey["g1" to "u2"] = false
        val nonMemberPreview = viewModel.resolveInviteAndStatus("DNK-123456", "u2")
        assertFalse(nonMemberPreview.isAlreadyMember)
        assertEquals(pending, nonMemberPreview.existingRequest)
        assertEquals(1, groupRepo.getJoinRequestCalls)

        // Blank UID -> skips both membership and join request checks
        val anonPreview = viewModel.resolveInviteAndStatus("DNK-123456", "")
        assertFalse(anonPreview.isAlreadyMember)
        assertNull(anonPreview.existingRequest)
        assertEquals(1, groupRepo.getJoinRequestCalls)
    }

    private class TestFilesContext(private val tempDir: File) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = tempDir
    }

    private class FakeAuthRepository(initialUid: String? = null) : AuthRepository {
        override val authStateChanges = MutableStateFlow(initialUid)
        override val linkedProvidersChanges = MutableStateFlow<List<String>>(emptyList())
        override val currentUid: String? get() = authStateChanges.value
        override val isAnonymous: Boolean = true
        override val isRecentLogin: Boolean = true
        override val linkedProviderIds: List<String> = emptyList()
        override val currentEmail: String? = null
        override suspend fun ensureAnonymousUser(): String = currentUid ?: "u1"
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

    private class FakeGroupRepository : GroupRepository {
        val userGroupsFlow = MutableStateFlow<List<GroupModel>>(emptyList())
        val userJoinRequestsFlow = MutableStateFlow<List<JoinRequestModel>>(emptyList())
        val groupFlow = MutableStateFlow<GroupModel?>(null)
        val membersFlow = MutableStateFlow<List<GroupMember>>(emptyList())
        val guestsFlow = MutableStateFlow<List<GuestParticipant>>(emptyList())
        val groupJoinRequestsFlow = MutableStateFlow<List<JoinRequestModel>>(emptyList())

        var watchUserGroupsFactory: ((String) -> Flow<List<GroupModel>>)? = null
        var watchGroupMembersFactory: ((String) -> Flow<List<GroupMember>>)? = null
        var getGroupHandler: suspend (String) -> GroupModel? = { groupFlow.value }
        var serverRemovedResult: Boolean = false
        var resolvedInviteGroup: GroupModel? = null
        val memberCheckByKey = mutableMapOf<Pair<String, String>, Boolean>()
        val joinRequestByKey = mutableMapOf<Pair<String, String>, JoinRequestModel?>()

        val deletedUserJoinRequests = mutableListOf<Pair<String, String>>()
        val serverRemovedChecks = mutableListOf<Pair<String, String>>()
        var watchGroupJoinRequestsCalls = 0
        var getJoinRequestCalls = 0

        override fun watchUserGroups(uid: String): Flow<List<GroupModel>> =
            watchUserGroupsFactory?.invoke(uid) ?: userGroupsFlow

        override fun watchUserJoinRequests(uid: String): Flow<List<JoinRequestModel>> = userJoinRequestsFlow

        override fun watchGroup(groupId: String): Flow<GroupModel?> = groupFlow

        override suspend fun getGroup(groupId: String): GroupModel? = getGroupHandler(groupId)

        override fun watchGroupMembers(groupId: String): Flow<List<GroupMember>> =
            watchGroupMembersFactory?.invoke(groupId) ?: membersFlow

        override fun watchGuests(groupId: String): Flow<List<GuestParticipant>> = guestsFlow

        override fun watchGroupJoinRequests(groupId: String): Flow<List<JoinRequestModel>> {
            watchGroupJoinRequestsCalls += 1
            return groupJoinRequestsFlow
        }

        override suspend fun deleteUserJoinRequest(groupId: String, uid: String) {
            deletedUserJoinRequests.add(groupId to uid)
        }

        override suspend fun isUserRemovedFromGroupOnServer(groupId: String, uid: String): Boolean {
            serverRemovedChecks.add(groupId to uid)
            return serverRemovedResult
        }

        override suspend fun resolveInviteCode(inviteCode: String): GroupModel =
            resolvedInviteGroup ?: error("resolvedInviteGroup not set")

        override suspend fun checkIfUserIsMember(groupId: String, uid: String): Boolean =
            memberCheckByKey[groupId to uid] ?: false

        override suspend fun getJoinRequest(groupId: String, uid: String): JoinRequestModel? {
            getJoinRequestCalls += 1
            return joinRequestByKey[groupId to uid]
        }

        override suspend fun saveGuest(groupId: String, guestId: String?, name: String) = Unit
        override suspend fun archiveGuest(groupId: String, guestId: String) = Unit
        override suspend fun restoreGuest(groupId: String, guestId: String) = Unit
        override suspend fun renameGroup(groupId: String, name: String) = Unit
        override suspend fun deleteGroup(groupId: String) = Unit
        override suspend fun createGroup(name: String, description: String?, defaultCurrency: String, creator: UserProfile): GroupModel =
            error("unused")
        override suspend fun createJoinRequest(inviteCode: String, user: UserProfile): JoinRequestModel = error("unused")
        override suspend fun approveJoinRequest(groupId: String, request: JoinRequestModel, approvedBy: String) = Unit
        override suspend fun rejectJoinRequest(groupId: String, requestUid: String, rejectedBy: String) = Unit
        override suspend fun undoRejectJoinRequest(groupId: String, requestUid: String) = Unit
        override suspend fun cancelJoinRequest(groupId: String, uid: String) = Unit
        override suspend fun leaveGroup(groupId: String, uid: String) = Unit
        override suspend fun removeMember(groupId: String, uid: String, removedBy: String?) = Unit
        override suspend fun getOwnedGroups(uid: String): List<GroupModel> = emptyList()
        override suspend fun getMemberOnlyGroupIds(uid: String): List<String> = emptyList()
        override suspend fun transferOwnership(groupId: String, currentOwnerUid: String, newOwnerUid: String, newOwnerDisplayName: String) = Unit
        override suspend fun getGroupMembersList(groupId: String): List<GroupMember> = emptyList()
        override suspend fun leaveGroupAsNonOwner(groupId: String, uid: String, isAccountDeletion: Boolean) = Unit
        override suspend fun anonymizeUserInSettlements(groupId: String, uid: String) = Unit
        override suspend fun updateMemberRole(groupId: String, uid: String, newRole: MemberRole) = Unit
        override fun clearCache() = Unit
    }

    private class FakeExpenseRepository : ExpenseRepository {
        val expensesFlow = MutableStateFlow<List<ExpenseModel>>(emptyList())
        override suspend fun addExpense(expense: ExpenseModel) = Unit
        override suspend fun createReceiptExpenseIfAbsentOrMatches(expense: ExpenseModel): Boolean = true
        override suspend fun updateExpense(expense: ExpenseModel) = Unit
        override suspend fun deleteExpense(groupId: String, expenseId: String) = Unit
        override fun watchGroupExpenses(groupId: String): Flow<List<ExpenseModel>> = expensesFlow
        override suspend fun getGroupExpenses(groupId: String): List<ExpenseModel> = emptyList()
    }

    private class FakeSettlementRepository : SettlementRepository {
        val settlementsFlow = MutableStateFlow<List<SettlementRecord>>(emptyList())
        override fun watchGroupSettlements(groupId: String): Flow<List<SettlementRecord>> = settlementsFlow
        override suspend fun recordSettlement(settlement: SettlementRecord) = Unit
        override suspend fun deleteSettlement(groupId: String, settlementId: String) = Unit
    }
}
