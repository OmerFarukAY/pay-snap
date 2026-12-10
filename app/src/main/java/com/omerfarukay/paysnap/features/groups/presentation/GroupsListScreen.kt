package com.omerfarukay.paysnap.features.groups.presentation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.core.ui.DenkErrorView
import com.omerfarukay.paysnap.core.ui.DenkGroupsListSkeleton
import com.omerfarukay.paysnap.core.ui.DenkLogo
import com.omerfarukay.paysnap.core.utils.ToastManager
import com.omerfarukay.paysnap.features.auth.domain.UserProfile
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.domain.JoinRequestModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupsListScreen(
    currentUser: UserProfile,
    groupsViewModel: GroupsViewModel,
    onGroupSelected: (GroupModel) -> Unit,
) {
    val uiState by groupsViewModel.uiState.collectAsStateWithLifecycle()
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var showActionSheet by remember { mutableStateOf(false) }
    var showCreateSheet by remember { mutableStateOf(false) }
    var showJoinSheet by remember { mutableStateOf(false) }
    var pendingCancelTarget by remember { mutableStateOf<JoinRequestModel?>(null) }

    val approvedSuffix = stringResource(R.string.join_request_approved)
    val cancelledToast = stringResource(R.string.join_request_cancelled)

    LaunchedEffect(groupsViewModel) {
        groupsViewModel.approvedGroupNavigation.collect { group ->
            AppHaptics.medium(view)
            ToastManager.showSuccess("${group.name}: $approvedSuffix!")
            onGroupSelected(group)
        }
    }

    val bgGradient = if (colors.isDark) {
        Brush.verticalGradient(
            listOf(AppColors.DarkBg, AppColors.DarkSurfaceSubtle.copy(alpha = 0.3f))
        )
    } else {
        Brush.verticalGradient(listOf(AppColors.LightBg, Color(0xFFF8FAFC)))
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                title = { DenkLogo(size = 32.dp, showBackground = false) },
                actions = {
                    IconButton(onClick = { showActionSheet = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.create_group),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgGradient)
                .padding(innerPadding),
        ) {
            when {
                uiState.isLoading -> DenkGroupsListSkeleton()
                uiState.error != null -> DenkErrorView(
                    message = context.localizedErrorMessage(uiState.error),
                    onRetry = { groupsViewModel.retryLoadGroups() },
                )
                uiState.groups.isEmpty() && uiState.pendingRequests.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colorScheme.primary.copy(alpha = 0.1f))
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SpaceDashboard,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(48.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                        Text(
                            text = stringResource(R.string.no_groups_title),
                            textAlign = TextAlign.Center,
                            style = AppTypography.H1.copy(fontSize = 28.sp, color = colors.textPrimary),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.no_groups_subtitle),
                            textAlign = TextAlign.Center,
                            style = AppTypography.BodyMedium.copy(
                                color = colors.textPrimary.copy(alpha = 0.6f),
                            ),
                        )
                        Spacer(modifier = Modifier.height(48.dp))
                        DashboardActionCard(
                            icon = Icons.Rounded.GroupAdd,
                            title = stringResource(R.string.create_group),
                            subtitle = stringResource(R.string.dashboard_create_group_subtitle),
                            isPrimary = true,
                            onClick = { showCreateSheet = true },
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        DashboardActionCard(
                            icon = Icons.Rounded.Key,
                            title = stringResource(R.string.join_group),
                            subtitle = stringResource(R.string.dashboard_join_group_subtitle),
                            isPrimary = false,
                            onClick = { showJoinSheet = true },
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (uiState.pendingRequests.isNotEmpty()) {
                            item(key = "pending_requests_section") {
                                PendingRequestsSection(
                                    requests = uiState.pendingRequests,
                                    onCancelClick = { pendingCancelTarget = it },
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                        }
                        if (uiState.groups.isEmpty()) {
                            item(key = "empty_groups_with_pending") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = stringResource(R.string.no_groups_title),
                                        style = AppTypography.H3.copy(color = colors.textPrimary),
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = stringResource(R.string.pending_approval_card_subtitle),
                                        style = AppTypography.BodySmall.copy(color = colors.textSecondary),
                                    )
                                }
                            }
                        } else {
                            items(uiState.groups, key = { it.id }) { group ->
                                GroupListCard(
                                    group = group,
                                    currentUserId = currentUser.uid,
                                    groupsViewModel = groupsViewModel,
                                    onClick = { onGroupSelected(group) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showActionSheet) {
        GroupActionSheet(
            onCreateGroup = { showCreateSheet = true },
            onJoinGroup = { showJoinSheet = true },
            onDismiss = { showActionSheet = false },
        )
    }

    if (showCreateSheet) {
        CreateGroupSheet(
            currentUser = currentUser,
            onCreateGroup = { name, currency, creator ->
                groupsViewModel.createGroup(
                    name = name,
                    defaultCurrency = currency,
                    creator = creator,
                )
            },
            onCreated = { created -> onGroupSelected(created) },
            onDismiss = { showCreateSheet = false },
        )
    }

    if (showJoinSheet) {
        JoinGroupSheet(
            currentUser = currentUser,
            onResolveInvite = { code, uid ->
                groupsViewModel.resolveInviteAndStatus(code, uid)
            },
            onSubmitJoinRequest = { inviteCode, user ->
                groupsViewModel.createJoinRequest(inviteCode, user)
            },
            onDismiss = { showJoinSheet = false },
        )
    }

    pendingCancelTarget?.let { req ->
        AlertDialog(
            onDismissRequest = { pendingCancelTarget = null },
            containerColor = colors.surface,
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = stringResource(R.string.cancel_request_button),
                    style = AppTypography.H3.copy(color = colors.textPrimary),
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.pending_approval_card_subtitle),
                    style = AppTypography.BodyMedium.copy(
                        color = colors.textPrimary.copy(alpha = 0.75f),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingCancelTarget = null
                        scope.launch {
                            try {
                                groupsViewModel.cancelJoinRequest(req.groupId, req.uid)
                                ToastManager.showInfo(cancelledToast)
                            } catch (e: Throwable) {
                                ToastManager.showError(context.localizedErrorMessage(e))
                            }
                        }
                    },
                ) {
                    Text(
                        text = stringResource(R.string.common_delete),
                        color = colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingCancelTarget = null }) {
                    Text(
                        text = stringResource(R.string.common_cancel),
                        color = colors.textPrimary.copy(alpha = 0.8f),
                    )
                }
            },
        )
    }
}

@Composable
private fun PendingRequestsSection(
    requests: List<JoinRequestModel>,
    onCancelClick: (JoinRequestModel) -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val amber = if (colors.isDark) Color(0xFFFBBF24) else Color(0xFFD97706)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.PendingActions,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.pending_approval_card_title),
                style = AppTypography.H3.copy(color = colors.textPrimary),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        requests.forEach { req ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        colorScheme.surfaceContainerHighest.copy(
                            alpha = if (colors.isDark) 0.35f else 0.5f,
                        )
                    )
                    .border(
                        1.dp,
                        colorScheme.outlineVariant.copy(alpha = if (colors.isDark) 0.25f else 0.4f),
                        RoundedCornerShape(12.dp),
                    )
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(amber.copy(alpha = 0.15f))
                        .padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HourglassTop,
                        contentDescription = null,
                        tint = amber,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = req.groupName?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.join_request_pending),
                        style = AppTypography.BodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        ),
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.pending_approval_card_subtitle),
                        style = AppTypography.LabelSmall.copy(
                            color = colors.textPrimary.copy(alpha = 0.6f),
                        ),
                    )
                }
                TextButton(
                    onClick = { onCancelClick(req) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.cancel_request_button),
                        color = colorScheme.error,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupListCard(
    group: GroupModel,
    currentUserId: String,
    groupsViewModel: GroupsViewModel,
    onClick: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current

    val activeMemberCount by remember(group.id) {
        groupsViewModel.watchActiveMemberCount(group)
    }.collectAsStateWithLifecycle(initialValue = group.memberCount)

    val pendingCount by remember(group.id, currentUserId) {
        groupsViewModel.watchPendingRequestsCountForGroup(group, currentUserId)
    }.collectAsStateWithLifecycle(initialValue = 0)

    val badgeText = formatJoinRequestsBadge(pendingCount)
    val membersCountText = pluralStringResource(R.plurals.members_count, activeMemberCount, activeMemberCount)
    val copiedToast = stringResource(R.string.invite_code_copied)

    DenkCard(
        onClick = onClick,
        padding = PaddingValues(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    colorScheme.primary.copy(alpha = 0.2f),
                                    colorScheme.primary.copy(alpha = 0.05f),
                                )
                            )
                        )
                        .border(1.dp, colorScheme.primary.copy(alpha = 0.1f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Groups,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.name,
                        style = AppTypography.H3.copy(color = colors.textPrimary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "$membersCountText • ${group.defaultCurrency}",
                        style = AppTypography.BodySmall.copy(
                            color = colors.textPrimary.copy(alpha = 0.6f),
                        ),
                    )
                }
                if (pendingCount > 0) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFFF3B30))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonAdd,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = badgeText,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = Color.Gray,
                    modifier = Modifier.size(20.dp),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${stringResource(R.string.invite_code_label)}: ${group.inviteCode}",
                    style = AppTypography.LabelSmall.copy(
                        color = colors.textPrimary.copy(alpha = 0.7f),
                        fontFamily = FontFamily.Monospace,
                    ),
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("invite_code", group.inviteCode))
                            ToastManager.showSuccess(copiedToast)
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.copy_action),
                        style = AppTypography.LabelSmall.copy(color = colorScheme.primary),
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isPrimary: Boolean,
    onClick: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val bgColor = if (isPrimary) colorScheme.primary else colors.surface
    val textColor = if (isPrimary) colorScheme.onPrimary else colorScheme.onSurface

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = bgColor,
        border = if (!isPrimary) BorderStroke(1.dp, colors.border) else null,
        shadowElevation = if (!colors.isDark && isPrimary) 6.dp else 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (isPrimary) Color.White.copy(alpha = 0.2f)
                        else colorScheme.primary.copy(alpha = 0.1f)
                    )
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isPrimary) Color.White else colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(modifier = Modifier.width(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = AppTypography.H3.copy(
                        color = textColor,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                    ),
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    style = AppTypography.BodySmall.copy(
                        color = textColor.copy(alpha = 0.7f),
                        fontSize = 14.sp,
                    ),
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (isPrimary) Color.White.copy(alpha = 0.15f) else colors.bg
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = if (isPrimary) Color.White else textColor.copy(alpha = 0.5f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
