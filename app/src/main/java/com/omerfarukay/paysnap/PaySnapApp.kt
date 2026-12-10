package com.omerfarukay.paysnap

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.omerfarukay.paysnap.core.network.NetworkStatusViewModel
import com.omerfarukay.paysnap.core.theme.DenkTheme
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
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
import com.omerfarukay.paysnap.features.receipts.domain.model.ConfirmedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.presentation.ReceiptArchiveViewModel
import com.omerfarukay.paysnap.features.receipts.presentation.ReceiptItemSplitScreen
import com.omerfarukay.paysnap.features.receipts.presentation.ReceiptScannerScreen
import com.omerfarukay.paysnap.features.receipts.presentation.ReceiptVerificationScreen
import com.omerfarukay.paysnap.features.settings.presentation.SettingsScreen
import com.omerfarukay.paysnap.features.settlements.presentation.SettlementViewModel
import com.omerfarukay.paysnap.features.splash.presentation.SplashScreen
import com.omerfarukay.paysnap.widget.WidgetActions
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
                                )
                            }
                        }
                    }
                }

                OfflineBanner(isOffline = splashDone && !isOnline)
                DenkToastOverlay()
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
    groupsViewModel: GroupsViewModel = hiltViewModel(),
    expenseViewModel: ExpenseViewModel = hiltViewModel(),
    settlementViewModel: SettlementViewModel = hiltViewModel(),
    receiptArchiveViewModel: ReceiptArchiveViewModel = hiltViewModel(),
) {
    val navController = rememberNavController()
    val groupsState by groupsViewModel.uiState.collectAsStateWithLifecycle()

    var activeGroup by remember { mutableStateOf<GroupModel?>(null) }
    var activeExpenseMembers by remember { mutableStateOf<List<GroupMember>>(emptyList()) }
    var activeExpenseCurrency by remember { mutableStateOf<String?>(null) }
    var editingExpense by remember { mutableStateOf<ExpenseModel?>(null) }
    var detailExpense by remember { mutableStateOf<ExpenseModel?>(null) }

    // Receipt OCR -> Verify -> Item Split flow handoff state
    var pendingVerifySessionId by remember { mutableStateOf("") }
    var pendingParsedReceipt by remember { mutableStateOf<ParsedReceipt?>(null) }
    var pendingReceiptImageUri by remember { mutableStateOf<String?>(null) }
    var pendingAutoTriggerAi by remember { mutableStateOf(false) }
    var pendingConfirmedReceipt by remember { mutableStateOf<ConfirmedReceipt?>(null) }

    // Handle one-tap quick actions from the Jetpack Glance home-screen widget
    LaunchedEffect(widgetCommand?.nonce, groupsState.isLoading, groupsState.groups) {
        val cmd = widgetCommand ?: return@LaunchedEffect
        if (groupsState.isLoading) return@LaunchedEffect

        val targetGroup = groupsState.groups.firstOrNull { it.id == cmd.groupId }
            ?: groupsState.groups.firstOrNull()
        onWidgetCommandConsumed()
        if (targetGroup == null) return@LaunchedEffect

        val dashboard = runCatching {
            groupsViewModel.watchGroupDashboardData(targetGroup.id).firstOrNull()
        }.getOrNull()

        activeGroup = targetGroup
        activeExpenseMembers = dashboard?.members.orEmpty()
        activeExpenseCurrency = targetGroup.defaultCurrency
        editingExpense = null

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
    ) {
        composable(AppRoutes.MAIN) {
            MainNavigationScreen(
                groupsTab = {
                    GroupsListScreen(
                        currentUser = currentUser,
                        groupsViewModel = groupsViewModel,
                        onGroupSelected = { group ->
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
            val group = activeGroup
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
                        editingExpense = null
                        navController.navigate(AppRoutes.ADD_EXPENSE)
                    },
                    onOpenScanReceipt = { members, currencyCode ->
                        activeExpenseMembers = members
                        activeExpenseCurrency = currencyCode
                        navController.navigate(AppRoutes.RECEIPT_SCANNER)
                    },
                    onOpenExpenseDetail = { expense, members ->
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
            }
        }

        composable(AppRoutes.GROUP_SETTINGS) {
            val group = activeGroup
            if (group != null) {
                GroupSettingsScreen(
                    group = group,
                    currentUserId = currentUser.uid,
                    groupsViewModel = groupsViewModel,
                    onBack = { navController.popBackStack() },
                    onExitedGroup = {
                        activeGroup = null
                        navController.popBackStack(AppRoutes.MAIN, inclusive = false)
                    },
                )
            }
        }

        composable(AppRoutes.ADD_EXPENSE) {
            val group = activeGroup
            if (group != null) {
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
                        editingExpense = null
                        if (saved && wasEditing) {
                            navController.popBackStack(AppRoutes.GROUP_DASHBOARD, inclusive = false)
                        } else {
                            navController.popBackStack()
                        }
                    },
                )
            }
        }

        composable(AppRoutes.EXPENSE_DETAIL) {
            val group = activeGroup
            val expense = detailExpense
            if (group != null && expense != null) {
                val archivedReceipt by remember(expense.id) {
                    receiptArchiveViewModel.observeReceiptForExpense(expense.id)
                }.collectAsStateWithLifecycle(initialValue = null)

                ExpenseDetailScreen(
                    expense = expense,
                    group = group,
                    members = activeExpenseMembers,
                    archivedReceipt = archivedReceipt,
                    onEdit = {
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
            }
        }

        composable(AppRoutes.RECEIPT_SCANNER) {
            ReceiptScannerScreen(
                onBack = { navController.popBackStack() },
                onProceedToVerify = { parsed, imageUri, autoTriggerAi ->
                    pendingVerifySessionId = UUID.randomUUID().toString()
                    pendingParsedReceipt = parsed
                    pendingReceiptImageUri = imageUri
                    pendingAutoTriggerAi = autoTriggerAi
                    navController.navigate(AppRoutes.RECEIPT_VERIFY)
                },
            )
        }

        composable(AppRoutes.RECEIPT_VERIFY) {
            val parsed = pendingParsedReceipt
            if (parsed != null) {
                ReceiptVerificationScreen(
                    sessionId = pendingVerifySessionId,
                    initialReceipt = parsed,
                    imageUriString = pendingReceiptImageUri,
                    autoTriggerAi = pendingAutoTriggerAi,
                    onBack = { navController.popBackStack() },
                    onConfirmReceipt = { confirmed, imageUri ->
                        pendingConfirmedReceipt = confirmed
                        pendingReceiptImageUri = imageUri
                        navController.navigate(AppRoutes.RECEIPT_SPLIT)
                    },
                )
            }
        }

        composable(AppRoutes.RECEIPT_SPLIT) {
            val group = activeGroup
            val confirmed = pendingConfirmedReceipt
            if (group != null && confirmed != null) {
                ReceiptItemSplitScreen(
                    group = group,
                    members = activeExpenseMembers,
                    currentUserId = currentUser.uid,
                    initialCurrencyCode = activeExpenseCurrency,
                    confirmedReceipt = confirmed,
                    imageUriString = pendingReceiptImageUri,
                    onBack = { navController.popBackStack() },
                    onSaveReceiptExpense = { expense, archiveRecord, sourceImageUri ->
                        expenseViewModel.addExpense(expense)
                        receiptArchiveViewModel.saveReceiptArchive(archiveRecord, sourceImageUri)
                    },
                    onSaved = {
                        pendingParsedReceipt = null
                        pendingConfirmedReceipt = null
                        pendingReceiptImageUri = null
                        navController.popBackStack(AppRoutes.GROUP_DASHBOARD, inclusive = false)
                    },
                )
            }
        }
    }
}
