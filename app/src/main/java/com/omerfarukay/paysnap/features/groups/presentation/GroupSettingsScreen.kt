package com.omerfarukay.paysnap.features.groups.presentation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.RemoveModerator
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stars
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.errors.localizedErrorMessage
import com.omerfarukay.paysnap.core.theme.AppColors
import com.omerfarukay.paysnap.core.theme.AppHaptics
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.AppLoader
import com.omerfarukay.paysnap.core.ui.AppLoadingOverlay
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.core.utils.ToastManager
import com.omerfarukay.paysnap.features.expenses.domain.GroupBalanceCalculator
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupMembershipPolicy
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.domain.GroupRbac
import com.omerfarukay.paysnap.features.groups.domain.GroupRenamePolicy
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupSettingsScreen(
    group: GroupModel,
    currentUserId: String,
    groupsViewModel: GroupsViewModel,
    onBack: () -> Unit,
    onExitedGroup: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val dashboardData by remember(group.id) {
        groupsViewModel.watchGroupDashboardData(group.id)
    }.collectAsStateWithLifecycle(initialValue = null)

    val effectiveGroup = dashboardData?.group ?: group
    var renameInput by remember(group.id) { mutableStateOf<String?>(null) }
    var renameError by remember(group.id) { mutableStateOf<String?>(null) }
    var isRenaming by remember(group.id) { mutableStateOf(false) }
    var isCopied by remember { mutableStateOf(false) }
    var showJoinRequestsSheet by remember { mutableStateOf(false) }
    var showQrInviteSheet by remember { mutableStateOf(false) }
    var loadingOverlayMessage by remember { mutableStateOf<String?>(null) }

    var roleDialogState by remember { mutableStateOf<Pair<GroupMember, MemberRole>?>(null) }
    var kickTarget by remember { mutableStateOf<GroupMember?>(null) }
    var showLeaveDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val roleUpdatedToast = stringResource(R.string.role_updated_success)
    val cannotRemoveBalanceToast = stringResource(R.string.cannot_remove_member_balance)
    val cannotLeaveBalanceToast = stringResource(R.string.cannot_leave_group_balance)
    val cannotLeaveCreatorMsg = stringResource(R.string.cannot_leave_creator_must_promote_admin)
    val cannotLeaveLastAdminMsg = stringResource(R.string.cannot_leave_last_admin)
    val removingProgress = stringResource(R.string.removing_member_progress)
    val leavingProgress = stringResource(R.string.leaving_group_progress)
    val deletingProgress = stringResource(R.string.deleting_group_progress)

    LaunchedEffect(isCopied) {
        if (isCopied) {
            delay(2000L)
            isCopied = false
        }
    }

    Scaffold(
        containerColor = colors.bg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.group_settings_title),
                        style = AppTypography.H3.copy(color = colors.textPrimary),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
            )
        },
    ) { innerPadding ->
        val data = dashboardData
        if (data == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                AppLoader()
            }
        } else {
            val rbac = remember(effectiveGroup, data.members, currentUserId) {
                GroupRbac(effectiveGroup, data.members, currentUserId)
            }
            val isRemovedCandidate = GroupMembershipPolicy.isRemovedCandidate(
                group = data.group,
                members = data.members,
                currentUserUid = currentUserId,
            )
            LaunchedEffect(group.id, currentUserId, isRemovedCandidate, loadingOverlayMessage) {
                if (isRemovedCandidate && loadingOverlayMessage == null) {
                    if (groupsViewModel.confirmRemovedFromGroup(group.id, currentUserId)) {
                        onExitedGroup()
                    }
                }
            }
            val currentMember = rbac.currentMember
            val canRename = GroupRenamePolicy.canRename(
                uid = currentUserId,
                creatorUid = effectiveGroup.createdBy,
                listedMember = currentUserId in effectiveGroup.memberUids,
                activeMember = currentMember != null,
                admin = currentMember?.isAdmin == true,
            )
            val pendingRequestsFlow = remember(effectiveGroup.id, rbac.canAcceptInvitations) {
                if (rbac.canAcceptInvitations) {
                    groupsViewModel.watchGroupJoinRequests(effectiveGroup.id)
                } else {
                    kotlinx.coroutines.flow.flowOf(emptyList())
                }
            }
            val pendingRequests by pendingRequestsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

            val draft = renameInput
            if (canRename && draft != null) {
                AlertDialog(
                    onDismissRequest = { if (!isRenaming) renameInput = null },
                    title = { Text(stringResource(R.string.group_rename)) },
                    text = {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { renameInput = it; renameError = null },
                            label = { Text(stringResource(R.string.group_name_label)) },
                            singleLine = true,
                            enabled = !isRenaming,
                            isError = renameError != null,
                            supportingText = renameError?.let { message -> { Text(message) } },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    confirmButton = {
                        TextButton(
                            enabled = !isRenaming && GroupRenamePolicy.validName(draft) != null,
                            onClick = {
                                isRenaming = true
                                scope.launch {
                                    try {
                                        groupsViewModel.renameGroup(effectiveGroup.id, draft)
                                        renameInput = null
                                    } catch (error: CancellationException) {
                                        throw error
                                    } catch (error: Exception) {
                                        renameError = context.localizedErrorMessage(error)
                                    } finally {
                                        isRenaming = false
                                    }
                                }
                            },
                        ) { Text(stringResource(R.string.common_save)) }
                    },
                    dismissButton = {
                        TextButton(enabled = !isRenaming, onClick = { renameInput = null }) {
                            Text(stringResource(R.string.common_cancel))
                        }
                    },
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                // SECTION 1: GROUP INFO & INVITE
                item {
                    DenkCard(
                        padding = PaddingValues(18.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(colorScheme.primary.copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Group,
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = effectiveGroup.name,
                                        style = AppTypography.H3.copy(color = colors.textPrimary),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val activeCount = rbac.activeMembers.size
                                    Text(
                                        text = "${pluralStringResource(R.plurals.members_count, activeCount, activeCount)} • ${effectiveGroup.defaultCurrency}",
                                        style = AppTypography.BodySmall.copy(
                                            color = colors.textPrimary.copy(alpha = 0.55f),
                                        ),
                                    )
                                }
                                if (canRename) {
                                    IconButton(onClick = {
                                        renameError = null
                                        renameInput = effectiveGroup.name
                                    }) {
                                        Icon(
                                            Icons.Rounded.Edit,
                                            contentDescription = stringResource(R.string.group_rename),
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            HorizontalDivider(color = colors.border)
                            Spacer(modifier = Modifier.height(14.dp))

                            // Invite code row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.invite_code_label),
                                    style = AppTypography.BodyMedium.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = colors.textPrimary,
                                    ),
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            AppHaptics.light(view)
                                            showQrInviteSheet = true
                                        },
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.QrCode2,
                                            contentDescription = stringResource(R.string.qr_invite_title),
                                            tint = colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(
                                                if (isCopied) AppColors.Positive.copy(alpha = 0.12f)
                                                else colorScheme.surfaceContainerHighest
                                            )
                                            .border(
                                                1.dp,
                                                if (isCopied) AppColors.Positive.copy(alpha = 0.3f) else colors.border,
                                                RoundedCornerShape(20.dp),
                                            )
                                            .clickable {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                cm.setPrimaryClip(ClipData.newPlainText("invite_code", effectiveGroup.inviteCode))
                                                AppHaptics.light(view)
                                                isCopied = true
                                            }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = if (isCopied) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            tint = if (isCopied) AppColors.Positive else colorScheme.primary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = effectiveGroup.inviteCode,
                                            style = AppTypography.monetary(
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isCopied) AppColors.Positive else colors.textPrimary,
                                            ),
                                        )
                                    }
                                }
                            }

                            if (rbac.canAcceptInvitations) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { showJoinRequestsSheet = true }
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Outlined.PersonAdd,
                                            contentDescription = null,
                                            tint = colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.join_requests_title),
                                            style = AppTypography.BodyMedium.copy(
                                                fontWeight = FontWeight.Medium,
                                                color = colors.textPrimary,
                                            ),
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (pendingRequests.isNotEmpty()) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color(0xFFFF3B30))
                                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                            ) {
                                                Text(
                                                    text = formatJoinRequestsBadge(pendingRequests.size),
                                                    style = AppTypography.LabelSmall.copy(
                                                        color = Color.White,
                                                        fontWeight = FontWeight.Bold,
                                                    ),
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(4.dp))
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = colors.textPrimary.copy(alpha = 0.4f),
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // SECTION 2: MEMBERS & ROLES
                item {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.members_and_roles),
                                style = AppTypography.H3.copy(color = colors.textPrimary),
                            )
                            Text(
                                text = "${rbac.activeMembers.size}",
                                style = AppTypography.BodySmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary.copy(alpha = 0.5f),
                                ),
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.members_and_roles_subtitle),
                            style = AppTypography.BodySmall.copy(
                                color = colors.textPrimary.copy(alpha = 0.55f),
                            ),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            rbac.activeMembers.forEach { member ->
                                MemberSettingsTile(
                                    member = member,
                                    group = effectiveGroup,
                                    rbac = rbac,
                                    onPromote = { roleDialogState = member to MemberRole.ADMIN },
                                    onDemote = { roleDialogState = member to MemberRole.MEMBER },
                                    onKick = {
                                        val canLeave = GroupBalanceCalculator.canMemberLeave(
                                            uid = member.uid,
                                            expenses = data.expenses,
                                            members = data.members,
                                            defaultCurrency = effectiveGroup.defaultCurrency,
                                            settlements = data.settlements,
                                        )
                                        if (!canLeave) {
                                            ToastManager.showError(cannotRemoveBalanceToast)
                                        } else {
                                            kickTarget = member
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                if (canRename || data.guests.isNotEmpty()) {
                    item {
                        GroupGuestsCard(
                            guests = data.guests,
                            canManage = canRename,
                            onSave = { id, name -> groupsViewModel.saveGuest(effectiveGroup.id, id, name) },
                            onArchive = { id -> groupsViewModel.archiveGuest(effectiveGroup.id, id) },
                            onRestore = { id -> groupsViewModel.restoreGuest(effectiveGroup.id, id) },
                        )
                    }
                }

                // SECTION 3: DANGER ZONE
                item {
                    val canLeave = rbac.canLeave
                    val leaveBlockedReason = if (!canLeave) {
                        if (rbac.isBlockedCreatorMustPromoteAdmin) cannotLeaveCreatorMsg
                        else cannotLeaveLastAdminMsg
                    } else null

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.danger_zone),
                            style = AppTypography.H3.copy(color = colorScheme.error),
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        // Leave Group card
                        DenkCard(
                            padding = PaddingValues(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                                        contentDescription = null,
                                        tint = if (canLeave) colorScheme.error else colors.textPrimary.copy(alpha = 0.4f),
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = stringResource(R.string.leave_group),
                                        modifier = Modifier.weight(1f),
                                        style = AppTypography.BodyMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (canLeave) colorScheme.error else colors.textPrimary.copy(alpha = 0.4f),
                                        ),
                                    )
                                    FilledTonalButton(
                                        onClick = {
                                            if (!canLeave) {
                                                ToastManager.showError(leaveBlockedReason ?: cannotLeaveLastAdminMsg)
                                                return@FilledTonalButton
                                            }
                                            val zeroBal = GroupBalanceCalculator.canMemberLeave(
                                                uid = currentUserId,
                                                expenses = data.expenses,
                                                members = data.members,
                                                defaultCurrency = effectiveGroup.defaultCurrency,
                                                settlements = data.settlements,
                                            )
                                            if (!zeroBal) {
                                                ToastManager.showError(cannotLeaveBalanceToast)
                                            } else {
                                                showLeaveDialog = true
                                            }
                                        },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = if (canLeave) colorScheme.error.copy(alpha = 0.1f)
                                            else colorScheme.surfaceContainerHighest,
                                            contentColor = if (canLeave) colorScheme.error
                                            else colors.textPrimary.copy(alpha = 0.4f),
                                        ),
                                    ) {
                                        Text(text = stringResource(R.string.leave_group_action))
                                    }
                                }
                                if (leaveBlockedReason != null) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = leaveBlockedReason,
                                        style = AppTypography.LabelSmall.copy(
                                            color = colorScheme.error,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                    )
                                }
                            }
                        }

                        if (com.omerfarukay.paysnap.BuildConfig.DENK_PERSONAL_PILOT && rbac.canDeleteGroup) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(stringResource(R.string.receipt_pilot_destructive_disabled), style = AppTypography.BodySmall)
                        }
                        if (rbac.canDeleteGroup && !com.omerfarukay.paysnap.BuildConfig.DENK_PERSONAL_PILOT) {
                            Spacer(modifier = Modifier.height(12.dp))
                            DenkCard(
                                padding = PaddingValues(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteForever,
                                        contentDescription = null,
                                        tint = colorScheme.error,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = stringResource(R.string.delete_group),
                                        modifier = Modifier.weight(1f),
                                        style = AppTypography.BodyMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            color = colorScheme.error,
                                        ),
                                    )
                                    Button(
                                        onClick = { showDeleteDialog = true },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colorScheme.error,
                                            contentColor = colorScheme.onError,
                                        ),
                                    ) {
                                        Text(text = stringResource(R.string.common_delete))
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }

            if (showQrInviteSheet) {
        GroupQrInviteSheet(
            groupName = effectiveGroup.name,
            inviteCode = effectiveGroup.inviteCode,
            onDismiss = { showQrInviteSheet = false },
        )
    }

    if (showJoinRequestsSheet) {
                JoinRequestsSheet(
                    group = effectiveGroup,
                    currentUserUid = currentUserId,
                    requestsFlow = pendingRequestsFlow,
                    onApprove = { req ->
                        groupsViewModel.approveJoinRequest(effectiveGroup.id, req, currentUserId)
                    },
                    onReject = { reqUid ->
                        groupsViewModel.rejectJoinRequest(effectiveGroup.id, reqUid, currentUserId)
                    },
                    onUndoReject = { reqUid ->
                        groupsViewModel.undoRejectJoinRequest(effectiveGroup.id, reqUid)
                    },
                    onDismiss = { showJoinRequestsSheet = false },
                )
            }
        }
    }

    roleDialogState?.let { (member, targetRole) ->
        val isPromote = targetRole == MemberRole.ADMIN
        AlertDialog(
            onDismissRequest = { roleDialogState = null },
            title = {
                Text(text = stringResource(if (isPromote) R.string.make_admin else R.string.remove_admin))
            },
            text = {
                Text(
                    text = stringResource(
                        if (isPromote) R.string.make_admin_confirm else R.string.remove_admin_confirm,
                        member.displayName,
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        roleDialogState = null
                        AppHaptics.medium(view)
                        scope.launch {
                            try {
                                groupsViewModel.updateMemberRole(effectiveGroup.id, member.uid, targetRole)
                                ToastManager.showSuccess(roleUpdatedToast)
                            } catch (e: Throwable) {
                                ToastManager.showError(context.localizedErrorMessage(e))
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { roleDialogState = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    kickTarget?.let { member ->
        AlertDialog(
            onDismissRequest = { kickTarget = null },
            title = { Text(stringResource(R.string.remove_member)) },
            text = { Text(stringResource(R.string.remove_member_confirm_message, member.displayName)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        kickTarget = null
                        AppHaptics.heavy(view)
                        scope.launch {
                            loadingOverlayMessage = removingProgress
                            try {
                                groupsViewModel.removeMember(effectiveGroup.id, member.uid, currentUserId)
                            } catch (e: Throwable) {
                                ToastManager.showError(context.localizedErrorMessage(e))
                            } finally {
                                loadingOverlayMessage = null
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.remove_member), color = colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { kickTarget = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text(stringResource(R.string.leave_group)) },
            text = { Text(stringResource(R.string.leave_group_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLeaveDialog = false
                        AppHaptics.heavy(view)
                        scope.launch {
                            loadingOverlayMessage = leavingProgress
                            try {
                                groupsViewModel.leaveGroup(effectiveGroup.id, currentUserId)
                                loadingOverlayMessage = null
                                onExitedGroup()
                            } catch (e: Throwable) {
                                loadingOverlayMessage = null
                                ToastManager.showError(context.localizedErrorMessage(e))
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.leave_group), color = colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.delete_group)) },
            text = { Text(stringResource(R.string.delete_group_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        AppHaptics.heavy(view)
                        scope.launch {
                            loadingOverlayMessage = deletingProgress
                            try {
                                groupsViewModel.deleteGroup(effectiveGroup.id)
                                loadingOverlayMessage = null
                                onExitedGroup()
                            } catch (e: Throwable) {
                                loadingOverlayMessage = null
                                ToastManager.showError(context.localizedErrorMessage(e))
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.common_delete), color = colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    AppLoadingOverlay(visible = loadingOverlayMessage != null, message = loadingOverlayMessage)
}

@Composable
private fun MemberSettingsTile(
    member: GroupMember,
    group: GroupModel,
    rbac: GroupRbac,
    onPromote: () -> Unit,
    onDemote: () -> Unit,
    onKick: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val isMe = member.uid == rbac.currentUserId
    val isCreator = member.uid == group.createdBy || member.isCreator
    val isAdmin = !isCreator && member.isAdmin
    val canPromote = rbac.canPromoteToAdmin(member)
    val canDemote = rbac.canDemoteFromAdmin(member)
    val canKick = rbac.canKick(member)
    val hasActions = canPromote || canDemote || canKick
    var menuExpanded by remember { mutableStateOf(false) }

    DenkCard(
        padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = member.displayName.firstOrNull()?.uppercase() ?: "?",
                    style = AppTypography.H3.copy(color = colorScheme.primary, fontSize = 15.sp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isMe) "${member.displayName} ${stringResource(R.string.member_you_suffix).trim()}" else member.displayName,
                    style = AppTypography.BodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                RoleBadge(isCreator = isCreator, isAdmin = isAdmin)
            }
            if (hasActions) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.member_options),
                            tint = colors.textPrimary.copy(alpha = 0.7f),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = colors.surface,
                    ) {
                        if (canPromote) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.make_admin), style = AppTypography.BodyMedium) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.AdminPanelSettings,
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onPromote()
                                },
                            )
                        }
                        if (canDemote) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.remove_admin), style = AppTypography.BodyMedium) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.RemoveModerator,
                                        contentDescription = null,
                                        tint = colors.textPrimary.copy(alpha = 0.7f),
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDemote()
                                },
                            )
                        }
                        if (canKick) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.remove_member),
                                        style = AppTypography.BodyMedium.copy(
                                            color = colorScheme.error,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.PersonRemove,
                                        contentDescription = null,
                                        tint = colorScheme.error,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onKick()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoleBadge(isCreator: Boolean, isAdmin: Boolean) {
    val colorScheme = MaterialTheme.colorScheme
    val colors = DenkThemeTokens.colors
    when {
        isCreator -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.warningBg)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Stars,
                    contentDescription = null,
                    tint = colors.warningFg,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.role_creator),
                    style = AppTypography.LabelSmall.copy(
                        color = colors.warningFg,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
        }
        isAdmin -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(colorScheme.primary.copy(alpha = 0.12f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.role_admin),
                    style = AppTypography.LabelSmall.copy(
                        color = colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
        }
        else -> {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = stringResource(R.string.role_member),
                    style = AppTypography.LabelSmall.copy(
                        color = colors.textPrimary.copy(alpha = 0.6f),
                        fontWeight = FontWeight.Medium,
                    ),
                )
            }
        }
    }
}
