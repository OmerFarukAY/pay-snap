package com.omerfarukay.paysnap

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.omerfarukay.paysnap.core.network.NetworkStatusViewModel
import com.omerfarukay.paysnap.core.theme.DenkTheme
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.DenkErrorView
import com.omerfarukay.paysnap.core.ui.DenkLoadingView
import com.omerfarukay.paysnap.core.ui.DenkToastOverlay
import com.omerfarukay.paysnap.core.ui.MainNavigationScreen
import com.omerfarukay.paysnap.core.ui.OfflineBanner
import com.omerfarukay.paysnap.features.auth.domain.UserProfile
import com.omerfarukay.paysnap.features.auth.presentation.AuthViewModel
import com.omerfarukay.paysnap.features.auth.presentation.OnboardingDisplayNameScreen
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.presentation.AddExpenseScreen
import com.omerfarukay.paysnap.features.expenses.presentation.ExpenseDetailScreen
import com.omerfarukay.paysnap.features.expenses.presentation.ExpenseViewModel
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.presentation.GroupDashboardScreen
import com.omerfarukay.paysnap.features.groups.presentation.GroupSettingsScreen
import com.omerfarukay.paysnap.features.groups.presentation.GroupsListScreen
import com.omerfarukay.paysnap.features.groups.presentation.GroupsViewModel
import com.omerfarukay.paysnap.features.groups.presentation.JoinGroupSheet
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSavePhase
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSaveScope
import com.omerfarukay.paysnap.features.receipts.presentation.ReceiptArchiveViewModel
import com.omerfarukay.paysnap.features.receipts.presentation.ReceiptItemSplitScreen
import com.omerfarukay.paysnap.features.receipts.presentation.ReceiptScannerScreen
import com.omerfarukay.paysnap.features.receipts.presentation.ReceiptVerificationScreen
import com.omerfarukay.paysnap.features.settings.presentation.SettingsScreen
import com.omerfarukay.paysnap.features.settlements.presentation.SettlementViewModel
import com.omerfarukay.paysnap.features.splash.presentation.SplashScreen
import com.omerfarukay.paysnap.widget.WidgetActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.firstOrNull
import java.util.UUID

private object AppRoutes {
    const val MAIN = "main"
    const val GROUP_DASHBOARD = "group_dashboard"
    const val GROUP_SETTINGS = "group_settings"
    const val ADD_EXPENSE = "add_expense"
    const val EXPENSE_DETAIL = "expense_detail"
    const val RECEIPT_SCANNER = "receipt_scanner"
    const val RECEIPT_VERIFY = "receipt_verify"
    const val RECEIPT_SPLIT = "receipt_split"
}

@Composable
fun PaySnapApp(
    authViewModel: AuthViewModel = hiltViewModel(),
    networkStatusViewModel: NetworkStatusViewModel = hiltViewModel(),
    widgetCommand: PendingWidgetCommand? = null,
    onWidgetCommandConsumed: () -> Unit = {},
    inviteCommand: PendingInviteCommand? = null,
    onInviteCommandConsumed: () -> Unit = {},
) {
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val isOnline by networkStatusViewModel.isOnline.collectAsStateWithLifecycle()
    var splashDone by rememberSaveable { mutableStateOf(false) }

    DenkTheme(themeMode = authState.themeMode) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = DenkThemeTokens.colors.bg,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Crossfade(
                    targetState = splashDone,
                    animationSpec = tween(durationMillis = 500),
                    label = "splashCrossfade",
                ) { finished ->
                    if (!finished) {
                        SplashScreen(
                            isAuthReady = !authState.isLoading,
                            onFinished = { splashDone = true },
                        )
                    } else {
                        val profile = authState.profile
                        when {
                            authState.isLoading -> DenkLoadingView()
                            profile == null || profile.displayName.trim().isEmpty() -> {
                                OnboardingDisplayNameScreen(
                                    isGoogleSigningIn = authState.isGoogleSigningIn,
                                    onSetDisplayName = { name, currency, lang ->
                                        authViewModel.setDisplayName(name, currency, lang)
                                    },
                                    onGoogleSignIn = { activityCtx ->
                                        authViewModel.signInWithGoogle(activityCtx)
                                    },
                                )
                            }
                            else -> androidx.compose.runtime.key(profile.uid) {
                                AuthenticatedNavGraph(
                                    currentUser = profile,
                                    authViewModel = authViewModel,
                                    widgetCommand = widgetCommand,
                                    onWidgetCommandConsumed = onWidgetCommandConsumed,
                                    inviteCommand = inviteCommand,
                                    onInviteCommandConsumed = onInviteCommandConsumed,
                                )
                            }
                        }
                    }
                }

                val showOfflineBanner = splashDone && !isOnline
                OfflineBanner(isOffline = showOfflineBanner)
                DenkToastOverlay(isOfflineBannerVisible = showOfflineBanner)
            }
        }
    }
}

@Composable
private fun AuthenticatedNavGraph(
    currentUser: UserProfile,
    authViewModel: AuthViewModel,
    widgetCommand: PendingWidgetCommand? = null,
    onWidgetCommandConsumed: () -> Unit = {},
    inviteCommand: PendingInviteCommand? = null,
    onInviteCommandConsumed: () -> Unit = {},
    groupsViewModel: GroupsViewModel = hiltViewModel(),
    expenseViewModel: ExpenseViewModel = hiltViewModel(),
    settlementViewModel: SettlementViewModel = hiltViewModel(),
    receiptArchiveViewModel: ReceiptArchiveViewModel = hiltViewModel(),
) {
    val navController = rememberNavController()
    val groupsState by groupsViewModel.uiState.collectAsStateWithLifecycle()

    var activeGroupId by rememberSaveable { mutableStateOf<String?>(null) }
    var activeGroup by remember { mutableStateOf<GroupModel?>(null) }
    var activeExpenseMembers by remember { mutableStateOf<List<GroupMember>>(emptyList()) }
    var activeExpenseCurrency by rememberSaveable { mutableStateOf<String?>(null) }
    var editingExpenseId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingExpense by remember { mutableStateOf<ExpenseModel?>(null) }
    var detailExpenseId by rememberSaveable { mutableStateOf<String?>(null) }
    var detailExpense by remember { mutableStateOf<ExpenseModel?>(null) }
    var deepLinkInviteCode by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(inviteCommand?.nonce) {
        val cmd = inviteCommand ?: return@LaunchedEffect
        deepLinkInviteCode = cmd.inviteCode
        onInviteCommandConsumed()
        navController.popBackStack(AppRoutes.MAIN, inclusive = false)
    }

    // Rehydrate activeGroup after process death once groups finish loading
    LaunchedEffect(activeGroupId, groupsState.groups) {
        val targetId = activeGroupId ?: return@LaunchedEffect
        val found = groupsState.groups.firstOrNull { it.id == targetId }
        if (found != null && activeGroup?.id != found.id) {
            activeGroup = found
        }
    }

    // Receipt OCR -> Verify -> Item Split flow handoff state
    var pendingVerifySessionId by rememberSaveable { mutableStateOf("") }
    var pendingVerificationScope by remember { mutableStateOf<ReceiptSaveScope?>(null) }
    var pendingParsedReceipt by remember { mutableStateOf<ParsedReceipt?>(null) }
    var pendingReceiptImageUri by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingAutoTriggerAi by rememberSaveable { mutableStateOf(false) }
    val receiptSessions by receiptArchiveViewModel.sessions.collectAsStateWithLifecycle()

    fun returnToReceiptGroup() {
        if (!navController.popBackStack(AppRoutes.GROUP_DASHBOARD, inclusive = false)) {
            navController.popBackStack(AppRoutes.MAIN, inclusive = false)
        }
    }

    // Handle one-tap quick actions from the Jetpack Glance home-screen widget
    LaunchedEffect(widgetCommand?.nonce, groupsState.isLoading, groupsState.groups) {
        val cmd = widgetCommand ?: return@LaunchedEffect
        if (groupsState.isLoading) return@LaunchedEffect

        val targetGroup = groupsState.groups.firstOrNull { it.id == cmd.groupId }
            ?: groupsState.groups.firstOrNull()
        if (targetGroup == null) {
            onWidgetCommandConsumed()
            return@LaunchedEffect
        }

        // Load members BEFORE consuming widgetCommand so the LaunchedEffect is not cancelled mid-flight
        val dashboard = try {
            groupsViewModel.watchGroupDashboardData(targetGroup.id).firstOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

        activeGroupId = targetGroup.id
        activeGroup = targetGroup
        activeExpenseMembers = dashboard?.financialMembers.orEmpty()
        activeExpenseCurrency = targetGroup.defaultCurrency
        editingExpenseId = null
        editingExpense = null

        onWidgetCommandConsumed()

        navController.popBackStack(AppRoutes.MAIN, inclusive = false)
        navController.navigate(AppRoutes.GROUP_DASHBOARD)
        when (cmd.action) {
            WidgetActions.ACTION_SCAN_RECEIPT -> navController.navigate(AppRoutes.RECEIPT_SCANNER)
            WidgetActions.ACTION_ADD_EXPENSE -> navController.navigate(AppRoutes.ADD_EXPENSE)
        }
    }

    NavHost(
        navController = navController,
        startDestination = AppRoutes.MAIN,
        enterTransition = {
            fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                slideInHorizontally(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    initialOffsetX = { fullWidth -> (fullWidth * 0.08f).toInt() },
                )
        },
        exitTransition = {
            fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)) +
                slideOutHorizontally(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    targetOffsetX = { fullWidth -> -(fullWidth * 0.05f).toInt() },
                )
        },
        popEnterTransition = {
            fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                slideInHorizontally(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    initialOffsetX = { fullWidth -> -(fullWidth * 0.05f).toInt() },
                )
        },
        popExitTransition = {
            fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)) +
                slideOutHorizontally(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    targetOffsetX = { fullWidth -> (fullWidth * 0.08f).toInt() },
                )
        },
    ) {
        composable(AppRoutes.MAIN) {
            MainNavigationScreen(
                groupsTab = {
                    GroupsListScreen(
                        currentUser = currentUser,
                        groupsViewModel = groupsViewModel,
                        onGroupSelected = { group ->
                            activeGroupId = group.id
                            activeGroup = group
                            navController.navigate(AppRoutes.GROUP_DASHBOARD)
                        },
                    )
                },
                settingsTab = {
                    SettingsScreen(authViewModel = authViewModel)
                },
            )
        }

        composable(AppRoutes.GROUP_DASHBOARD) {
            val group = activeGroup ?: activeGroupId?.let { id ->
                groupsState.groups.firstOrNull { it.id == id }
            }
            if (group != null) {
                GroupDashboardScreen(
                    group = group,
                    currentUser = currentUser,
                    groupsViewModel = groupsViewModel,
                    onBack = { navController.popBackStack(AppRoutes.MAIN, inclusive = false) },
                    onOpenSettings = { navController.navigate(AppRoutes.GROUP_SETTINGS) },
                    onOpenAddExpense = { members, currencyCode ->
                        activeExpenseMembers = members
                        activeExpenseCurrency = currencyCode
                        editingExpenseId = null
                        editingExpense = null
                        navController.navigate(AppRoutes.ADD_EXPENSE)
                    },
                    onOpenScanReceipt = { members, currencyCode ->
                        activeExpenseMembers = members
                        activeExpenseCurrency = currencyCode
                        navController.navigate(AppRoutes.RECEIPT_SCANNER)
                    },
                    onOpenExpenseDetail = { expense, members ->
                        detailExpenseId = expense.id
                        detailExpense = expense
                        activeExpenseMembers = members
                        navController.navigate(AppRoutes.EXPENSE_DETAIL)
                    },
                    onRecordSettlement = { record ->
                        settlementViewModel.recordSettlement(record)
                    },
                    onDeleteSettlement = { groupId, settlementId ->
                        settlementViewModel.deleteSettlement(groupId, settlementId)
                    },
                )
            } else if (activeGroupId != null && groupsState.isLoading) {
                DenkLoadingView()
            } else {
                LaunchedEffect(Unit) {
                    navController.popBackStack(AppRoutes.MAIN, inclusive = false)
                }
            }
        }

        composable(AppRoutes.GROUP_SETTINGS) {
            val group = activeGroup ?: activeGroupId?.let { id ->
                groupsState.groups.firstOrNull { it.id == id }
            }
            if (group != null) {
                GroupSettingsScreen(
                    group = group,
                    currentUserId = currentUser.uid,
                    groupsViewModel = groupsViewModel,
                    onBack = { navController.popBackStack() },
                    onExitedGroup = {
                        activeGroupId = null
                        activeGroup = null
                        navController.popBackStack(AppRoutes.MAIN, inclusive = false)
                    },
                )
            } else if (activeGroupId != null && groupsState.isLoading) {
                DenkLoadingView()
            } else {
                LaunchedEffect(Unit) {
                    navController.popBackStack(AppRoutes.MAIN, inclusive = false)
                }
            }
        }

        composable(AppRoutes.ADD_EXPENSE) {
            val group = activeGroup ?: activeGroupId?.let { id ->
                groupsState.groups.firstOrNull { it.id == id }
            }
            if (group != null) {
                var rehydrating by remember(group.id, editingExpenseId) {
                    mutableStateOf(activeExpenseMembers.isEmpty() || (editingExpenseId != null && editingExpense == null))
                }
                LaunchedEffect(group.id, editingExpenseId, rehydrating) {
                    if (!rehydrating) return@LaunchedEffect
                    val dashboard = try {
                        groupsViewModel.watchGroupDashboardData(group.id).firstOrNull()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    if (dashboard != null) {
                        activeExpenseMembers = dashboard.financialMembers
                        val editId = editingExpenseId
                        if (editId != null && editingExpense == null) {
                            editingExpense = dashboard.expenses.firstOrNull { it.id == editId }
                        }
                    }
                    rehydrating = false
                }
                if (rehydrating) {
                    DenkLoadingView()
                } else {
                    AddExpenseScreen(
                        group = group,
                        members = activeExpenseMembers,
                        currentUserId = currentUser.uid,
                        initialExpense = editingExpense,
                        initialCurrency = activeExpenseCurrency,
                        onScanReceipt = if (editingExpense == null) {
                            { navController.navigate(AppRoutes.RECEIPT_SCANNER) }
                        } else null,
                        onSaveExpense = { expense, isEdit ->
                            if (isEdit) {
                                expenseViewModel.updateExpense(expense)
                            } else {
                                expenseViewModel.addExpense(expense)
                            }
                        },
                        onDismiss = { saved ->
                            val wasEditing = editingExpense != null
                            editingExpenseId = null
                            editingExpense = null
                            if (saved && wasEditing) {
                                navController.popBackStack(AppRoutes.GROUP_DASHBOARD, inclusive = false)
                            } else {
                                navController.popBackStack()
                            }
                        },
                    )
                }
            } else if (activeGroupId != null && groupsState.isLoading) {
                DenkLoadingView()
            } else {
                LaunchedEffect(Unit) {
                    navController.popBackStack(AppRoutes.MAIN, inclusive = false)
                }
            }
        }

        composable(AppRoutes.EXPENSE_DETAIL) {
            val group = activeGroup ?: activeGroupId?.let { id ->
                groupsState.groups.firstOrNull { it.id == id }
            }
            if (group != null) {
                val liveDashboard by remember(group.id) {
                    groupsViewModel.watchGroupDashboardData(group.id)
                }.collectAsStateWithLifecycle(initialValue = null)

                val targetExpenseId = detailExpenseId ?: detailExpense?.id
                val liveExpense = liveDashboard?.expenses?.firstOrNull { it.id == targetExpenseId }
                val liveMembers = liveDashboard?.financialMembers?.takeIf { it.isNotEmpty() } ?: activeExpenseMembers
                val expense = liveExpense ?: detailExpense

                LaunchedEffect(liveExpense, liveMembers) {
                    if (liveExpense != null) detailExpense = liveExpense
                    if (liveMembers.isNotEmpty()) activeExpenseMembers = liveMembers
                }

                if (expense == null && liveDashboard == null) {
                    DenkLoadingView()
                } else if (expense != null) {
                    val archivedReceipt by remember(expense.id) {
                        receiptArchiveViewModel.observeReceiptForExpense(expense.id)
                    }.collectAsStateWithLifecycle(initialValue = null)

                    ExpenseDetailScreen(
                        expense = expense,
                        group = liveDashboard?.group ?: group,
                        members = liveMembers,
                        archivedReceipt = archivedReceipt,
                        onEdit = {
                            editingExpenseId = expense.id
                            editingExpense = expense
                            activeExpenseCurrency = expense.currency
                            navController.navigate(AppRoutes.ADD_EXPENSE)
                        },
                        onDelete = {
                            expenseViewModel.deleteExpense(group.id, expense.id)
                            receiptArchiveViewModel.deleteReceiptForExpense(expense.id)
                        },
                        onBack = { navController.popBackStack() },
                    )
                } else {
                    LaunchedEffect(Unit) {
                        navController.popBackStack()
                    }
                }
            } else if (activeGroupId != null && groupsState.isLoading) {
                DenkLoadingView()
            } else {
                LaunchedEffect(Unit) {
                    navController.popBackStack(AppRoutes.MAIN, inclusive = false)
                }
            }
        }

        composable(AppRoutes.RECEIPT_SCANNER) {
            val groupId = activeGroupId
            val session = groupId?.let { receiptSessions[currentUser.uid to it] }
            if (session?.needsResume == true) {
                LaunchedEffect(session) {
                    pendingVerifySessionId = session.scope.sessionId
                    navController.navigate(AppRoutes.RECEIPT_SPLIT) {
                        popUpTo(AppRoutes.RECEIPT_SCANNER) { inclusive = true }
                    }
                }
            } else if (session == null && groupId != null &&
                receiptArchiveViewModel.requiresRecoveryNotice(groupId, currentUser.uid)
            ) {
                DenkErrorView(
                    message = stringResource(R.string.receipt_save_recovery_unavailable),
                    onRetry = {
                        receiptArchiveViewModel.acknowledgeRecoveryNotice(groupId, currentUser.uid)
                        returnToReceiptGroup()
                    },
                    retryLabel = stringResource(R.string.common_confirm),
                )
            } else {
                ReceiptScannerScreen(
                    onBack = { navController.popBackStack() },
                    onProceedToVerify = { parsed, imageUri, autoTriggerAi ->
                        if (groupId != null && groupId == activeGroupId) {
                            val scope = ReceiptSaveScope(UUID.randomUUID().toString(), groupId, currentUser.uid)
                            pendingVerifySessionId = scope.sessionId
                            pendingVerificationScope = scope
                            pendingParsedReceipt = parsed
                            pendingReceiptImageUri = imageUri
                            pendingAutoTriggerAi = autoTriggerAi
                            navController.navigate(AppRoutes.RECEIPT_VERIFY)
                        }
                    },
                )
            }
        }

        composable(AppRoutes.RECEIPT_VERIFY) {
            val parsed = pendingParsedReceipt
            val scope = pendingVerificationScope?.takeIf {
                it.ownerUid == currentUser.uid && it.groupId == activeGroupId && it.sessionId == pendingVerifySessionId
            }
            if (parsed != null && scope != null) {
                ReceiptVerificationScreen(
                    sessionId = pendingVerifySessionId,
                    initialReceipt = parsed,
                    imageUriString = pendingReceiptImageUri,
                    autoTriggerAi = pendingAutoTriggerAi,
                    onBack = { navController.popBackStack() },
                    onConfirmReceipt = { confirmed, imageUri ->
                        val group = activeGroup?.takeIf { it.id == activeGroupId }
                            ?: groupsState.groups.firstOrNull { it.id == activeGroupId }
                        if (group != null && receiptArchiveViewModel.openReceiptSplit(
                                scope = scope,
                                group = group,
                                members = activeExpenseMembers,
                                initialCurrencyCode = activeExpenseCurrency,
                                receipt = confirmed,
                                imageUri = imageUri,
                            )
                        ) {
                            pendingReceiptImageUri = imageUri
                            navController.navigate(AppRoutes.RECEIPT_SPLIT)
                        }
                    },
                )
            } else {
                LaunchedEffect(Unit) {
                    if (!navController.popBackStack(AppRoutes.RECEIPT_SCANNER, inclusive = false)) {
                        navController.popBackStack(AppRoutes.MAIN, inclusive = false)
                    }
                }
            }
        }

        composable(AppRoutes.RECEIPT_SPLIT) {
            val scope = activeGroupId?.let { ReceiptSaveScope(pendingVerifySessionId, it, currentUser.uid) }
            val session = scope?.let { receiptSessions[it.ownerUid to it.groupId] }?.takeIf { it.scope == scope }

            if (session != null) {
                ReceiptItemSplitScreen(
                    session = session,
                    onBack = {
                        if (session.operation.state.value.phase == ReceiptSavePhase.DRAFT) {
                            navController.popBackStack()
                        } else {
                            returnToReceiptGroup()
                        }
                    },
                    onSave = { draft -> receiptArchiveViewModel.saveReceipt(session, draft) },
                    onSaved = {
                        if (receiptArchiveViewModel.finishReceipt(session)) {
                            pendingVerificationScope = null
                            pendingParsedReceipt = null
                            pendingReceiptImageUri = null
                            returnToReceiptGroup()
                            true
                        } else {
                            false
                        }
                    },
                )
            } else if (scope != null && receiptArchiveViewModel.requiresRecoveryNotice(scope.groupId, scope.ownerUid)) {
                DenkErrorView(
                    message = stringResource(R.string.receipt_save_recovery_unavailable),
                    onRetry = {
                        receiptArchiveViewModel.acknowledgeRecoveryNotice(scope.groupId, scope.ownerUid)
                        returnToReceiptGroup()
                    },
                    retryLabel = stringResource(R.string.common_confirm),
                )
            } else {
                LaunchedEffect(Unit) { returnToReceiptGroup() }
            }
        }
    }

    if (deepLinkInviteCode != null) {
        JoinGroupSheet(
            currentUser = currentUser,
            initialInviteCode = deepLinkInviteCode,
            onResolveInvite = { code, uid ->
                groupsViewModel.resolveInviteAndStatus(code, uid)
            },
            onSubmitJoinRequest = { inviteCode, user ->
                groupsViewModel.createJoinRequest(inviteCode, user)
            },
            onDismiss = { deepLinkInviteCode = null },
        )
    }
}
