package com.omerfarukay.paysnap.features.groups.presentation

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omerfarukay.paysnap.widget.WidgetSummaryStore
import dagger.hilt.android.qualifiers.ApplicationContext
import com.omerfarukay.paysnap.features.auth.data.AuthRepository
import com.omerfarukay.paysnap.features.auth.domain.UserProfile
import com.omerfarukay.paysnap.features.expenses.data.ExpenseRepository
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.groups.data.GroupRepository
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupMembershipPolicy
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.domain.JoinRequestModel
import com.omerfarukay.paysnap.features.groups.domain.JoinRequestStatus
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import com.omerfarukay.paysnap.features.settlements.data.SettlementRepository
import com.omerfarukay.paysnap.features.settlements.domain.SettlementRecord
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import com.omerfarukay.paysnap.features.groups.domain.GuestParticipant
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

fun formatJoinRequestsBadge(count: Int): String = when {
    count <= 0 -> ""
    count > 4 -> "+4"
    else -> count.toString()
}

data class GroupDashboardData(
    val group: GroupModel?,
    val members: List<GroupMember>,
    val expenses: List<ExpenseModel>,
    val settlements: List<SettlementRecord>,
    val guests: List<GuestParticipant> = emptyList(),
) {
    val financialMembers: List<GroupMember> = members + guests.map { it.asFinancialMember() }
}

data class JoinInvitePreview(
    val group: GroupModel,
    val isAlreadyMember: Boolean,
    val existingRequest: JoinRequestModel?,
)

data class GroupsListUiState(
    val isLoading: Boolean = true,
    val groups: List<GroupModel> = emptyList(),
    val pendingRequests: List<JoinRequestModel> = emptyList(),
    val error: Throwable? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GroupsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val authRepository: AuthRepository,
    private val groupRepository: GroupRepository,
    private val expenseRepository: ExpenseRepository,
    private val settlementRepository: SettlementRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(GroupsListUiState())
    val uiState: StateFlow<GroupsListUiState> = _uiState.asStateFlow()

    private val _approvedGroupNavigation = MutableSharedFlow<GroupModel>(extraBufferCapacity = 4)
    val approvedGroupNavigation: SharedFlow<GroupModel> = _approvedGroupNavigation.asSharedFlow()

    private val refreshTrigger = MutableStateFlow(0)
    private val handlingApprovedGroupIds = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            combine(authRepository.authStateChanges, refreshTrigger) { uid, _ -> uid }
                .flatMapLatest { uid ->
                    if (uid.isNullOrBlank()) {
                        handlingApprovedGroupIds.clear()
                        flowOf(GroupsListUiState(isLoading = false) to emptyList<JoinRequestModel>())
                    } else {
                        combine(
                            groupRepository.watchUserGroups(uid),
                            groupRepository.watchUserJoinRequests(uid),
                        ) { groups, requests ->
                            val approved = requests.filter { it.status == JoinRequestStatus.APPROVED }
                            val state = GroupsListUiState(
                                isLoading = false,
                                groups = groups,
                                pendingRequests = requests.filter { it.status == JoinRequestStatus.PENDING },
                                error = null,
                            )
                            state to approved
                        }.catch { err ->
                            emit(GroupsListUiState(isLoading = false, error = err) to emptyList())
                        }
                    }
                }
                .collect { (state, approvedRequests) ->
                    _uiState.value = state
                    approvedRequests.firstOrNull { it.groupId !in handlingApprovedGroupIds }?.let { req ->
                        handlingApprovedGroupIds.add(req.groupId)
                        handleApprovedRequest(req)
                    }
                    if (!state.isLoading && state.error == null) {
                        viewModelScope.launch {
                            runCatching {
                                WidgetSummaryStore.syncFromGroups(appContext, state.groups)
                            }
                        }
                    }
                }
        }
    }

    private fun handleApprovedRequest(req: JoinRequestModel) {
        viewModelScope.launch {
            try {
                var group = try {
                    groupRepository.getGroup(req.groupId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
                if (!GroupMembershipPolicy.isApprovedGroupReadyForUser(group, req.uid)) {
                    delay(300L)
                    group = try {
                        groupRepository.getGroup(req.groupId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        null
                    }
                }
                runCatching {
                    groupRepository.deleteUserJoinRequest(req.groupId, req.uid)
                }
                if (GroupMembershipPolicy.isApprovedGroupReadyForUser(group, req.uid) && group != null) {
                    _approvedGroupNavigation.emit(group)
                }
            } finally {
                handlingApprovedGroupIds.remove(req.groupId)
            }
        }
    }

    suspend fun confirmRemovedFromGroup(groupId: String, uid: String): Boolean =
        groupRepository.isUserRemovedFromGroupOnServer(groupId, uid)

    fun retryLoadGroups() {
        _uiState.update { it.copy(isLoading = true, error = null) }
        refreshTrigger.value += 1
    }

    fun watchActiveMemberCount(group: GroupModel): Flow<Int> =
        groupRepository.watchGroupMembers(group.id)
            .map { members -> members.count { !it.hasLeft } }
            .catch { emit(group.memberCount) }

    fun watchPendingRequestsCountForGroup(group: GroupModel, currentUserId: String): Flow<Int> {
        if (currentUserId.isBlank()) return flowOf(0)
        val isCreator = group.createdBy == currentUserId
        if (isCreator) {
            return groupRepository.watchGroupJoinRequests(group.id)
                .map { it.size }
                .catch { emit(0) }
        }
        return groupRepository.watchGroupMembers(group.id)
            .flatMapLatest { members ->
                val isAdminOrOwner = members.any { it.uid == currentUserId && !it.hasLeft && (it.isAdmin || it.isOwner) }
                if (isAdminOrOwner) {
                    groupRepository.watchGroupJoinRequests(group.id).map { it.size }
                } else {
                    flowOf(0)
                }
            }
            .catch { emit(0) }
    }

    fun watchGroupJoinRequests(groupId: String): Flow<List<JoinRequestModel>> =
        groupRepository.watchGroupJoinRequests(groupId)

    fun watchGroupDashboardData(groupId: String): Flow<GroupDashboardData> = combine(
        groupRepository.watchGroup(groupId),
        groupRepository.watchGroupMembers(groupId),
        expenseRepository.watchGroupExpenses(groupId),
        settlementRepository.watchGroupSettlements(groupId),
        groupRepository.watchGuests(groupId),
    ) { group, members, expenses, settlements, guests ->
        GroupDashboardData(
            group = group,
            members = members,
            expenses = expenses,
            settlements = settlements,
            guests = guests,
        )
    }

    suspend fun saveGuest(groupId: String, id: String?, name: String) = groupRepository.saveGuest(groupId, id, name)

    suspend fun archiveGuest(groupId: String, id: String) = groupRepository.archiveGuest(groupId, id)

    suspend fun restoreGuest(groupId: String, id: String) = groupRepository.restoreGuest(groupId, id)

    suspend fun renameGroup(groupId: String, name: String) = groupRepository.renameGroup(groupId, name)

    suspend fun createGroup(
        name: String,
        description: String? = null,
        defaultCurrency: String,
        creator: UserProfile,
    ): GroupModel = groupRepository.createGroup(
        name = name,
        description = description,
        defaultCurrency = defaultCurrency,
        creator = creator,
    )

    suspend fun resolveInviteAndStatus(inviteCode: String, userUid: String?): JoinInvitePreview {
        val group = groupRepository.resolveInviteCode(inviteCode)
        var isMember = false
        var existingRequest: JoinRequestModel? = null
        if (!userUid.isNullOrBlank()) {
            isMember = groupRepository.checkIfUserIsMember(group.id, userUid)
            if (!isMember) {
                existingRequest = groupRepository.getJoinRequest(group.id, userUid)
            }
        }
        return JoinInvitePreview(
            group = group,
            isAlreadyMember = isMember,
            existingRequest = existingRequest,
        )
    }

    suspend fun createJoinRequest(inviteCode: String, user: UserProfile): JoinRequestModel =
        groupRepository.createJoinRequest(inviteCode = inviteCode, user = user)

    suspend fun cancelJoinRequest(groupId: String, uid: String) {
        groupRepository.cancelJoinRequest(groupId = groupId, uid = uid)
    }

    suspend fun approveJoinRequest(groupId: String, request: JoinRequestModel, approvedBy: String) {
        groupRepository.approveJoinRequest(
            groupId = groupId,
            request = request,
            approvedBy = approvedBy,
        )
    }

    suspend fun rejectJoinRequest(groupId: String, requestUid: String, rejectedBy: String) {
        groupRepository.rejectJoinRequest(
            groupId = groupId,
            requestUid = requestUid,
            rejectedBy = rejectedBy,
        )
    }

    suspend fun undoRejectJoinRequest(groupId: String, requestUid: String) {
        groupRepository.undoRejectJoinRequest(groupId = groupId, requestUid = requestUid)
    }

    suspend fun updateMemberRole(groupId: String, uid: String, newRole: MemberRole) {
        groupRepository.updateMemberRole(groupId = groupId, uid = uid, newRole = newRole)
    }

    suspend fun removeMember(groupId: String, uid: String, removedBy: String) {
        groupRepository.removeMember(groupId = groupId, uid = uid, removedBy = removedBy)
    }

    suspend fun leaveGroup(groupId: String, uid: String) {
        groupRepository.leaveGroup(groupId = groupId, uid = uid)
    }

    suspend fun deleteGroup(groupId: String) {
        groupRepository.deleteGroup(groupId = groupId)
    }
}
