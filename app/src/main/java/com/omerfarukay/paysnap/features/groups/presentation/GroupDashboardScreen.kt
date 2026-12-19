package com.omerfarukay.paysnap.features.groups.presentation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.core.errors.localizedErrorMessage
import com.omerfarukay.paysnap.core.theme.AppColors
import com.omerfarukay.paysnap.core.theme.AppHaptics
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.DenkBalancePill
import com.omerfarukay.paysnap.core.ui.DenkButton
import com.omerfarukay.paysnap.core.ui.DenkButtonVariant
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.core.ui.DenkCurrencyPicker
import com.omerfarukay.paysnap.core.ui.DenkDashboardSkeleton
import com.omerfarukay.paysnap.core.ui.DenkEmptyState
import com.omerfarukay.paysnap.core.ui.DenkErrorView
import com.omerfarukay.paysnap.core.ui.DenkPickerPill
import com.omerfarukay.paysnap.core.utils.ToastManager
import com.omerfarukay.paysnap.features.auth.domain.UserProfile
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.GroupBalanceCalculator
import com.omerfarukay.paysnap.features.expenses.presentation.ExpenseItemTile
import com.omerfarukay.paysnap.features.expenses.presentation.GroupInsightsSheet
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupMembershipPolicy
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.settlements.domain.SettlementEngine
import com.omerfarukay.paysnap.features.settlements.domain.SettlementRecord
import com.omerfarukay.paysnap.features.settlements.domain.SettlementTransaction
import com.omerfarukay.paysnap.features.settlements.presentation.ShareGroupSummarySheet
import com.omerfarukay.paysnap.widget.WidgetSummaryStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GroupDashboardScreen(
    group: GroupModel,
    currentUser: UserProfile,
    groupsViewModel: GroupsViewModel,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAddExpense: (members: List<GroupMember>, currencyCode: String) -> Unit,
    onOpenScanReceipt: (members: List<GroupMember>, currencyCode: String) -> Unit,
    onOpenExpenseDetail: (expense: ExpenseModel, members: List<GroupMember>) -> Unit,
    onRecordSettlement: suspend (SettlementRecord) -> Unit,
    onDeleteSettlement: suspend (groupId: String, settlementId: String) -> Unit = { _, _ -> },
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var dashboardReloadNonce by remember(group.id) { mutableIntStateOf(0) }
    val dashboardData by remember(group.id, dashboardReloadNonce) {
        groupsViewModel.watchGroupDashboardData(group.id)
    }.collectAsStateWithLifecycle(initialValue = null)

    val effectiveGroup = dashboardData?.group ?: group

    val pendingRequestsCount by remember(effectiveGroup.id, effectiveGroup.createdBy, currentUser.uid) {
        groupsViewModel.watchPendingRequestsCountForGroup(effectiveGroup, currentUser.uid)
    }.collectAsStateWithLifecycle(initialValue = 0)

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<ExpenseCategory?>(null) }
    var selectedMemberUid by remember { mutableStateOf<String?>(null) }
    var selectedViewCurrency by rememberSaveable { mutableStateOf<String?>(null) }
    var isKickedOrLeft by remember(group.id) { mutableStateOf(false) }
    var removalRecheckAttempts by remember(group.id) { mutableIntStateOf(0) }
    var showQrInviteSheet by remember { mutableStateOf(false) }
    val inFlightSettlementKeys = remember { mutableStateListOf<String>() }

    val settlementCompletedToast = stringResource(R.string.settlement_completed)
    val deletedUserLabel = stringResource(R.string.deleted_user_label)
    val leftSuffix = " ${stringResource(R.string.member_left_suffix).trim()}"
    val youLabel = stringResource(R.string.you_label)
    val youSuffix = " ${stringResource(R.string.member_you_suffix).trim()}"

    val liveData = dashboardData
    val isRemovedCandidate = liveData != null &&
        GroupMembershipPolicy.isRemovedCandidate(
            group = liveData.group,
            members = liveData.members,
            currentUserUid = currentUser.uid,
        )

    LaunchedEffect(group.id, currentUser.uid, liveData != null, isRemovedCandidate) {
        if (liveData == null) return@LaunchedEffect
        if (!isRemovedCandidate) {
            isKickedOrLeft = false
            removalRecheckAttempts = 0
        } else {
            val confirmedRemoved = groupsViewModel.confirmRemovedFromGroup(group.id, currentUser.uid)
            if (confirmedRemoved) {
                isKickedOrLeft = true
            } else if (removalRecheckAttempts < 2) {
                removalRecheckAttempts += 1
                delay(300L)
                dashboardReloadNonce += 1
            }
        }
    }

    if (isKickedOrLeft) {
        BackHandler { onBack() }
        Scaffold(
            containerColor = colors.bg,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = effectiveGroup.name,
                            style = AppTypography.H3.copy(color = colors.textPrimary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primary.copy(alpha = 0.1f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonOff,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(38.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        text = stringResource(R.string.group_left_or_removed_title),
                        textAlign = TextAlign.Center,
                        style = AppTypography.H2.copy(
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.group_left_or_removed_subtitle),
                        textAlign = TextAlign.Center,
                        style = AppTypography.BodyMedium.copy(
                            color = colors.textPrimary.copy(alpha = 0.65f),
                        ),
                    )
                    Spacer(modifier = Modifier.height(32.dp))
                    DenkButton(
                        label = stringResource(R.string.back_to_home),
                        icon = Icons.Rounded.Home,
                        onClick = onBack,
                    )
                }
            }
        }
        return
    }

    val balancesByCurrency = remember(liveData, effectiveGroup.defaultCurrency, currentUser.preferredCurrency) {
        if (liveData == null) emptyMap()
        else GroupBalanceCalculator.calculateByCurrency(
            expenses = liveData.expenses,
            members = liveData.financialMembers,
            defaultCurrency = effectiveGroup.defaultCurrency,
            settlements = liveData.settlements,
            userPreferredCurrency = currentUser.preferredCurrency,
        )
    }
    val availableCurrencies = remember(balancesByCurrency) { balancesByCurrency.keys.sorted() }
    val unavailableCurrencies = remember(balancesByCurrency) {
        balancesByCurrency.filterValues { it.isFailure }.keys
    }
    val activeCurrencyCode = selectedViewCurrency?.takeIf { it in balancesByCurrency }
        ?: effectiveGroup.defaultCurrency.uppercase(Locale.ROOT)
    val activeSummary = balancesByCurrency[activeCurrencyCode]?.getOrNull()
    val latestCalculatedCurrency by rememberUpdatedState(activeSummary?.currencyCode)

    // Drop open financial dialogs as soon as their summary is no longer available.
    var showInsightsSheet by remember(activeSummary?.currencyCode) { mutableStateOf(false) }
    var showShareSummarySheet by remember(activeSummary?.currencyCode) { mutableStateOf(false) }
    var pendingSettlementConfirm by remember(activeSummary?.currencyCode) {
        mutableStateOf<Pair<SettlementTransaction, String>?>(null)
    }
    var pendingSettlementDelete by remember(activeSummary?.currencyCode) { mutableStateOf<SettlementRecord?>(null) }

    LaunchedEffect(effectiveGroup.id, effectiveGroup.name, activeSummary, unavailableCurrencies, currentUser.uid) {
        val appContext = context.applicationContext
        val summary = activeSummary
        if (summary == null) {
            if (unavailableCurrencies.isEmpty()) return@LaunchedEffect
            try {
                val cached = WidgetSummaryStore.read(appContext)
                if (cached.hasFinancialSnapshot && cached.activeGroupId == effectiveGroup.id &&
                    cached.currencyCode in unavailableCurrencies
                ) {
                    WidgetSummaryStore.clear(appContext)
                    val otherGroups = groupsViewModel.uiState.value.groups.filterNot { it.id == effectiveGroup.id }
                    WidgetSummaryStore.syncFromGroups(appContext, listOf(effectiveGroup) + otherGroups)
                }
            } catch (_: IOException) {
                // Keep the dashboard usable when the local widget cache is unavailable.
            }
            return@LaunchedEffect
        }
        val netBalances = summary.memberBalances.mapValues { it.value.netBalanceMinor }
        val memberNames = summary.memberBalances.mapValues { it.value.displayName }
        val transfersCount = SettlementEngine.simplifyDebts(
            netBalances = netBalances,
            memberNames = memberNames,
            currency = summary.currencyCode,
        ).size
        runCatching {
            WidgetSummaryStore.syncGroupBalance(
                context = appContext,
                groupId = effectiveGroup.id,
                groupName = effectiveGroup.name,
                currencyCode = summary.currencyCode,
                userNetMinor = summary.getUserNetMinor(currentUser.uid),
                totalSpendingMinor = summary.totalGroupSpendingMinor,
                pendingTransfersCount = transfersCount,
            )
        }
    }

    Scaffold(
        containerColor = colors.bg,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
                title = {
                    Column(modifier = Modifier.padding(end = 4.dp)) {
                        Text(
                            text = effectiveGroup.name,
                            style = AppTypography.H3.copy(color = colors.textPrimary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (liveData != null && !isRemovedCandidate) {
                            val activeCount = liveData.members.count { !it.hasLeft }
                            Text(
                                text = "$activeCount ${stringResource(R.string.members_label)}",
                                style = AppTypography.LabelSmall.copy(
                                    color = colors.textPrimary.copy(alpha = 0.6f),
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    if (liveData != null && !isRemovedCandidate && activeSummary != null) {
                        IconButton(onClick = { showShareSummarySheet = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.share_summary_title),
                            )
                        }
                        IconButton(onClick = { showInsightsSheet = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Insights,
                                contentDescription = stringResource(R.string.spending_insights),
                            )
                        }
                    }

                    // Invite Code / QR pill
                    Row(
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(colorScheme.surfaceContainerHighest)
                            .border(
                                1.dp,
                                colors.border,
                                RoundedCornerShape(20.dp),
                            )
                            .clickable {
                                AppHaptics.light(view)
                                showQrInviteSheet = true
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCode2,
                            contentDescription = stringResource(R.string.qr_invite_title),
                            tint = colorScheme.primary,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = effectiveGroup.inviteCode,
                            style = AppTypography.monetary(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                            ),
                        )
                    }

                    // Settings icon with pending join requests badge
                    IconButton(onClick = onOpenSettings) {
                        BadgedBox(
                            badge = {
                                if (pendingRequestsCount > 0) {
                                    Badge(
                                        containerColor = Color(0xFFFF3B30),
                                        contentColor = Color.White,
                                    ) {
                                        Text(
                                            text = formatJoinRequestsBadge(pendingRequestsCount),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = stringResource(R.string.group_settings_title),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
            )
        },
        floatingActionButton = {
            if (liveData != null && !isRemovedCandidate) {
                val fgColor = if (colors.isDark) Color(0xFF042F2E) else Color.White
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = { onOpenScanReceipt(liveData.financialMembers, activeCurrencyCode) },
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.border),
                        shadowElevation = 4.dp,
                    ) {
                        Box(
                            modifier = Modifier.size(52.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DocumentScanner,
                                contentDescription = stringResource(R.string.receipt_scan_title),
                                tint = colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    Surface(
                        onClick = { onOpenAddExpense(liveData.financialMembers, activeCurrencyCode) },
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Transparent,
                        border = BorderStroke(
                            1.dp,
                            Color.White.copy(alpha = if (colors.isDark) 0.22f else 0.45f),
                        ),
                        shadowElevation = 6.dp,
                    ) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            colorScheme.primary.copy(alpha = if (colors.isDark) 0.90f else 0.94f),
                                            colorScheme.primary.copy(alpha = if (colors.isDark) 0.75f else 0.82f),
                                        )
                                    )
                                )
                                .padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = fgColor,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.add_expense),
                                style = TextStyle(
                                    color = fgColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    letterSpacing = (-0.2).sp,
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        if (liveData == null || isRemovedCandidate) {
            DenkDashboardSkeleton(modifier = Modifier.padding(innerPadding))
        } else if (activeSummary == null) {
            Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                GroupDashboardCurrencySelector(
                    activeCurrencyCode = activeCurrencyCode,
                    availableCurrencies = availableCurrencies,
                    onCurrencySelected = { selectedViewCurrency = it },
                )
                DenkErrorView(message = "${stringResource(R.string.your_balance)} ($activeCurrencyCode)")
            }
        } else {
            val members = liveData.financialMembers
            val guestLabel = stringResource(R.string.guest_label)
            val archivedGuestLabel = stringResource(R.string.guest_archived)
            val expenses = liveData.expenses
            val settlements = liveData.settlements
            val currency = activeSummary.currency
            val myNetMinor = activeSummary.getUserNetMinor(currentUser.uid)
            val isCreditor = myNetMinor > 0L
            val isDebtor = myNetMinor < 0L

            val simplifiedTransactions = remember(members, activeSummary, deletedUserLabel, leftSuffix) {
                val netBalances = members.associate { m ->
                    m.uid to (activeSummary.memberBalances[m.uid]?.netBalanceMinor ?: 0L)
                }
                val memberNames = members.associate { m ->
                    val base = if (m.displayName == "Deleted User") deletedUserLabel else m.displayName
                    m.uid to if (m.hasLeft) "$base$leftSuffix" else base
                }
                SettlementEngine.simplifyDebts(
                    netBalances = netBalances,
                    memberNames = memberNames,
                    currency = activeSummary.currencyCode,
                )
            }

            val q = searchQuery.trim().lowercase()
            val filteredExpenses = remember(expenses, selectedCategory, selectedMemberUid, q) {
                expenses.filter { e ->
                    if (selectedCategory != null && e.category != selectedCategory) return@filter false
                    if (selectedMemberUid != null) {
                        val isPayer = e.payers.containsKey(selectedMemberUid)
                        val isPart = selectedMemberUid in e.participants
                        if (!isPayer && !isPart) return@filter false
                    }
                    if (q.isNotEmpty()) {
                        val matchTitle = e.title.lowercase().contains(q)
                        val matchNotes = e.notes?.lowercase()?.contains(q) == true
                        if (!matchTitle && !matchNotes) return@filter false
                    }
                    true
                }
            }
            val hasActiveFilter = q.isNotEmpty() || selectedCategory != null || selectedMemberUid != null

            val heroBg by animateColorAsState(
                targetValue = when {
                    isCreditor -> if (colors.isDark) AppColors.PositiveDark.copy(alpha = 0.5f) else AppColors.PositiveLight.copy(alpha = 0.85f)
                    isDebtor -> if (colors.isDark) AppColors.NegativeDark.copy(alpha = 0.5f) else AppColors.NegativeLight.copy(alpha = 0.85f)
                    else -> colors.surface.copy(alpha = 0.85f)
                },
                animationSpec = tween(300),
                label = "heroBgColor",
            )
            val heroBorder by animateColorAsState(
                targetValue = when {
                    isCreditor -> AppColors.Positive.copy(alpha = 0.25f)
                    isDebtor -> AppColors.Negative.copy(alpha = 0.25f)
                    else -> colors.border
                },
                animationSpec = tween(300),
                label = "heroBorderColor",
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                GroupDashboardCurrencySelector(
                    activeCurrencyCode = activeCurrencyCode,
                    availableCurrencies = availableCurrencies,
                    onCurrencySelected = { selectedViewCurrency = it },
                )

                // HERO BALANCE CARD
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(heroBg)
                        .border(1.dp, heroBorder, RoundedCornerShape(16.dp))
                        .padding(20.dp),
                ) {
                    val statusColor = when {
                        isCreditor -> colors.positiveFg
                        isDebtor -> colors.negativeFg
                        else -> colors.textPrimary.copy(alpha = 0.6f)
                    }
                    Column {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(end = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = when {
                                        isCreditor -> Icons.Rounded.ArrowUpward
                                        isDebtor -> Icons.Rounded.ArrowDownward
                                        else -> Icons.Rounded.CheckCircleOutline
                                    },
                                    contentDescription = null,
                                    tint = if (!isCreditor && !isDebtor) colors.settledFg else statusColor,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        when {
                                            isCreditor -> R.string.you_are_owed
                                            isDebtor -> R.string.you_owe
                                            else -> R.string.all_settled
                                        }
                                    ),
                                    style = AppTypography.LabelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = statusColor,
                                    ),
                                )
                            }
                            Text(
                                text = "${stringResource(R.string.total_spending)}: ${currency.formatMinor(activeSummary.totalGroupSpendingMinor)}",
                                style = AppTypography.LabelSmall.copy(
                                    color = colors.textSecondary,
                                ),
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = when {
                                isCreditor -> "+${currency.formatMinor(myNetMinor)}"
                                isDebtor -> "-${currency.formatMinor(abs(myNetMinor))}"
                                else -> currency.formatMinor(0L)
                            },
                            style = AppTypography.monetary(
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    isCreditor -> colors.positiveFg
                                    isDebtor -> colors.negativeFg
                                    else -> colors.textPrimary
                                },
                            ),
                        )
                    }
                }

                // 3-TAB SEGMENTED BAR
                val tabLabels = listOf(
                    if (expenses.isNotEmpty()) "${stringResource(R.string.expenses_tab)} (${expenses.size})"
                    else stringResource(R.string.expenses_tab),
                    stringResource(R.string.balances_tab),
                    if (simplifiedTransactions.isNotEmpty()) "${stringResource(R.string.settle_tab)} (${simplifiedTransactions.size})"
                    else stringResource(R.string.settle_tab),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colorScheme.surfaceContainerHighest)
                        .padding(3.dp),
                ) {
                    tabLabels.forEachIndexed { idx, label ->
                        val selected = selectedTab == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) colors.surface else Color.Transparent)
                                .clickable { selectedTab = idx }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                style = AppTypography.LabelMedium.copy(
                                    color = if (selected) colorScheme.primary
                                    else colors.textPrimary.copy(alpha = 0.6f),
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                            )
                        }
                    }
                }

                // TAB CONTENT
                when (selectedTab) {
                    0 -> {
                        // TAB 1: EXPENSES
                        if (expenses.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                DenkEmptyState(
                                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                                    title = stringResource(R.string.no_expenses_title),
                                    subtitle = stringResource(R.string.no_expenses_subtitle),
                                )
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxSize()) {
                                // Search Bar
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    textStyle = AppTypography.BodyMedium.copy(color = colors.textPrimary),
                                    placeholder = {
                                        Text(
                                            text = stringResource(R.string.search_hint),
                                            style = AppTypography.BodyMedium.copy(
                                                color = colors.textPrimary.copy(alpha = 0.4f),
                                            ),
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    },
                                    trailingIcon = if (searchQuery.isNotEmpty()) {
                                        {
                                            IconButton(onClick = { searchQuery = "" }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Clear,
                                                    contentDescription = stringResource(R.string.clear_search),
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    } else null,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = colorScheme.surfaceContainerHighest,
                                        unfocusedContainerColor = colorScheme.surfaceContainerHighest,
                                        focusedBorderColor = Color.Transparent,
                                        unfocusedBorderColor = Color.Transparent,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                                )

                                // Filter Chips
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (hasActiveFilter) {
                                        AssistChip(
                                            onClick = {
                                                searchQuery = ""
                                                selectedCategory = null
                                                selectedMemberUid = null
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                            },
                                            label = {
                                                Text(stringResource(R.string.clear_filters), style = AppTypography.LabelSmall)
                                            },
                                        )
                                    }
                                    FilterChip(
                                        selected = selectedCategory == null && selectedMemberUid == null,
                                        onClick = {
                                            searchQuery = ""
                                            selectedCategory = null
                                            selectedMemberUid = null
                                        },
                                        label = { Text(stringResource(R.string.filter_all)) },
                                    )
                                    ExpenseCategory.entries.forEach { cat ->
                                        val selected = selectedCategory == cat
                                        FilterChip(
                                            selected = selected,
                                            onClick = { selectedCategory = if (selected) null else cat },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = cat.icon,
                                                    contentDescription = null,
                                                    tint = if (selected) colorScheme.primary else cat.color,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                            },
                                            label = {
                                                Text(stringResource(cat.labelRes), style = AppTypography.LabelSmall)
                                            },
                                        )
                                    }
                                    members.forEach { m ->
                                        val selected = selectedMemberUid == m.uid
                                        val chipLabel = if (m.uid == currentUser.uid) {
                                            youLabel
                                        } else {
                                            val base = if (m.displayName == "Deleted User") deletedUserLabel else m.displayName
                                            if (m.hasLeft) "$base$leftSuffix" else base
                                        }
                                        FilterChip(
                                            selected = selected,
                                            onClick = { selectedMemberUid = if (selected) null else m.uid },
                                            label = { Text(chipLabel, style = AppTypography.LabelSmall) },
                                        )
                                    }
                                }

                                if (filteredExpenses.isEmpty()) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            DenkEmptyState(
                                                icon = Icons.Rounded.SearchOff,
                                                title = stringResource(R.string.no_matching_expenses),
                                                subtitle = stringResource(R.string.try_clearing_search_filter),
                                            )
                                            TextButton(
                                                onClick = {
                                                    searchQuery = ""
                                                    selectedCategory = null
                                                    selectedMemberUid = null
                                                },
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Refresh,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(stringResource(R.string.clear_filters))
                                            }
                                        }
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        items(filteredExpenses, key = { it.id }) { expense ->
                                            ExpenseItemTile(
                                                expense = expense,
                                                members = members,
                                                currentUserId = currentUser.uid,
                                                onClick = { onOpenExpenseDetail(expense, members) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        // TAB 2: BALANCES
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(members, key = { it.uid }) { member ->
                                val bal = activeSummary.memberBalances[member.uid]
                                val net = bal?.netBalanceMinor ?: 0L
                                val paid = bal?.totalPaidMinor ?: 0L
                                val owed = bal?.totalOwedMinor ?: 0L
                                val baseName = if (member.displayName == "Deleted User") deletedUserLabel else member.displayName
                                val fullName = buildString {
                                    append(baseName)
                                    if (member.uid == currentUser.uid) append(youSuffix)
                                    if (member.isGuest) {
                                        append(" · ")
                                        append(if (member.hasLeft) archivedGuestLabel else guestLabel)
                                    } else if (member.hasLeft) append(leftSuffix)
                                }

                                DenkCard(
                                    padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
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
                                                style = AppTypography.H3.copy(
                                                    color = colorScheme.primary,
                                                    fontSize = 15.sp,
                                                ),
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(14.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = fullName,
                                                style = AppTypography.BodyMedium.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = colors.textPrimary,
                                                ),
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(
                                                    R.string.member_paid_and_share,
                                                    currency.formatMinor(paid),
                                                    currency.formatMinor(owed),
                                                ),
                                                style = AppTypography.BodySmall.copy(
                                                    color = colors.textPrimary.copy(alpha = 0.5f),
                                                ),
                                            )
                                        }
                                        DenkBalancePill(balanceMinor = net, currency = currency)
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        // TAB 3: SETTLE UP
                        val currencySettlements = remember(settlements, activeCurrencyCode) {
                            settlements.filter { it.currency.equals(activeCurrencyCode, ignoreCase = true) }
                        }
                        val historyDateFormat = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (simplifiedTransactions.isEmpty() && currencySettlements.isEmpty()) {
                                item {
                                    Spacer(modifier = Modifier.height(40.dp))
                                    DenkEmptyState(
                                        icon = Icons.Rounded.CheckCircleOutline,
                                        title = stringResource(R.string.all_settled),
                                        subtitle = stringResource(R.string.no_settlements_needed),
                                    )
                                }
                            }

                            if (simplifiedTransactions.isNotEmpty()) {
                                item {
                                    Text(
                                        text = stringResource(R.string.settlement_title),
                                        style = AppTypography.H3.copy(color = colors.textPrimary),
                                    )
                                }
                                items(simplifiedTransactions) { tx ->
                                    val isMeDebtor = tx.fromUid == currentUser.uid
                                    val isMeCreditor = tx.toUid == currentUser.uid
                                    val txKey = "${tx.fromUid}_${tx.toUid}_${tx.currency}_${tx.amountMinor}"
                                    val isSettling = txKey in inFlightSettlementKeys
                                    val currExpenses = expenses.filter { it.currency.equals(tx.currency, ignoreCase = true) }
                                    val activityToken = "${currExpenses.size}_${currencySettlements.size}_${currExpenses.firstOrNull()?.id ?: "no_exp"}_${currencySettlements.firstOrNull()?.id ?: "no_stl"}"

                                    DenkCard(
                                        padding = PaddingValues(16.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Row(
                                                    modifier = Modifier.weight(1f),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text(
                                                        text = if (isMeDebtor) youLabel else tx.fromName,
                                                        style = AppTypography.BodyMedium.copy(
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = colors.textPrimary,
                                                        ),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false),
                                                    )
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                                        contentDescription = null,
                                                        tint = AppColors.Settled,
                                                        modifier = Modifier
                                                            .padding(horizontal = 8.dp)
                                                            .size(16.dp),
                                                    )
                                                    Text(
                                                        text = if (isMeCreditor) youLabel else tx.toName,
                                                        style = AppTypography.BodyMedium.copy(
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = colors.textPrimary,
                                                        ),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false),
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = currency.formatMinor(tx.amountMinor),
                                                    style = AppTypography.monetary(
                                                        fontSize = 17.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = colorScheme.primary,
                                                    ),
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(12.dp))
                                            DenkButton(
                                                label = stringResource(R.string.mark_as_settled),
                                                variant = DenkButtonVariant.SECONDARY,
                                                height = 40.dp,
                                                fullWidth = true,
                                                isLoading = isSettling,
                                                onClick = if (isSettling) null else ({
                                                    pendingSettlementConfirm = tx to activityToken
                                                }),
                                            )
                                        }
                                    }
                                }
                            }

                            if (currencySettlements.isNotEmpty()) {
                                item {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = stringResource(R.string.settlement_history),
                                        style = AppTypography.H3.copy(color = colors.textPrimary),
                                    )
                                }
                                items(currencySettlements, key = { it.id }) { record ->
                                    val fromLeft = members.none { it.uid == record.fromUid && !it.hasLeft }
                                    val toLeft = members.none { it.uid == record.toUid && !it.hasLeft }
                                    val fromLabel = "${record.fromName}${if (fromLeft) leftSuffix else ""}"
                                    val toLabel = "${record.toName}${if (toLeft) leftSuffix else ""}"
                                    val inactive = fromLeft || toLeft

                                    DenkCard(
                                        padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = AppColors.Positive,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = stringResource(
                                                        R.string.settlement_paid_record,
                                                        fromLabel,
                                                        toLabel,
                                                    ),
                                                    style = AppTypography.BodyMedium.copy(
                                                        fontWeight = FontWeight.Medium,
                                                        color = colors.textPrimary.copy(alpha = if (inactive) 0.45f else 1f),
                                                    ),
                                                )
                                                Text(
                                                    text = historyDateFormat.format(record.settledAt),
                                                    style = AppTypography.BodySmall.copy(
                                                        color = colors.textPrimary.copy(alpha = 0.5f),
                                                    ),
                                                )
                                            }
                                            Text(
                                                text = currency.formatMinor(record.amountMinor),
                                                style = AppTypography.monetary(
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = colors.textPrimary,
                                                ),
                                            )
                                            IconButton(
                                                onClick = { pendingSettlementDelete = record },
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = stringResource(R.string.common_delete),
                                                    tint = colors.textPrimary.copy(alpha = 0.45f),
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showInsightsSheet) {
                GroupInsightsSheet(
                    group = effectiveGroup,
                    members = members,
                    expenses = expenses,
                    summary = activeSummary,
                    onDismiss = { showInsightsSheet = false },
                )
            }

            if (showShareSummarySheet) {
                ShareGroupSummarySheet(
                    group = effectiveGroup,
                    members = members,
                    expenses = expenses,
                    summary = activeSummary,
                    onDismiss = { showShareSummarySheet = false },
                )
            }

        }
    }

    if (showQrInviteSheet && liveData != null) {
        GroupQrInviteSheet(
            groupName = effectiveGroup.name,
            inviteCode = effectiveGroup.inviteCode,
            onDismiss = { showQrInviteSheet = false },
        )
    }

    pendingSettlementConfirm?.let { (tx, activityToken) ->
        AlertDialog(
            onDismissRequest = { pendingSettlementConfirm = null },
            title = { Text(stringResource(R.string.mark_as_settled), style = AppTypography.H3) },
            text = {
                Text(
                    text = stringResource(R.string.confirm_payment_subtitle, tx.fromName, tx.toName),
                    style = AppTypography.BodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingSettlementConfirm = null
                        if (latestCalculatedCurrency != tx.currency) return@Button
                        val txKey = "${tx.fromUid}_${tx.toUid}_${tx.currency}_${tx.amountMinor}"
                        if (txKey in inFlightSettlementKeys) return@Button
                        inFlightSettlementKeys.add(txKey)
                        val record = SettlementRecord(
                            id = SettlementRecord.generateDeterministicId(
                                groupId = effectiveGroup.id,
                                fromUid = tx.fromUid,
                                toUid = tx.toUid,
                                currency = tx.currency,
                                amountMinor = tx.amountMinor,
                                activityToken = activityToken,
                            ),
                            groupId = effectiveGroup.id,
                            fromUid = tx.fromUid,
                            fromName = tx.fromName,
                            toUid = tx.toUid,
                            toName = tx.toName,
                            amountMinor = tx.amountMinor,
                            currency = tx.currency,
                            settledAt = Date(),
                            createdBy = currentUser.uid,
                        )
                        scope.launch {
                            try {
                                if (latestCalculatedCurrency != tx.currency) return@launch
                                onRecordSettlement(record)
                                AppHaptics.medium(view)
                                ToastManager.showSuccess(settlementCompletedToast)
                            } catch (e: Throwable) {
                                ToastManager.showError(context.localizedErrorMessage(e))
                            } finally {
                                inFlightSettlementKeys.remove(txKey)
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingSettlementConfirm = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    pendingSettlementDelete?.let { record ->
        val recordCurrency = Currency.fromCode(record.currency)
        AlertDialog(
            onDismissRequest = { pendingSettlementDelete = null },
            title = { Text(stringResource(R.string.common_delete), style = AppTypography.H3) },
            text = {
                Text(
                    text = "${stringResource(R.string.settlement_paid_record, record.fromName, record.toName)} (${recordCurrency.formatMinor(record.amountMinor)})",
                    style = AppTypography.BodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingSettlementDelete = null
                        if (!record.currency.equals(latestCalculatedCurrency, ignoreCase = true)) return@Button
                        scope.launch {
                            try {
                                if (!record.currency.equals(latestCalculatedCurrency, ignoreCase = true)) return@launch
                                onDeleteSettlement(effectiveGroup.id, record.id)
                                AppHaptics.medium(view)
                            } catch (e: Throwable) {
                                ToastManager.showError(context.localizedErrorMessage(e))
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.Negative,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(stringResource(R.string.common_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingSettlementDelete = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun GroupDashboardCurrencySelector(
    activeCurrencyCode: String,
    availableCurrencies: List<String>,
    onCurrencySelected: (String) -> Unit,
) {
    if (availableCurrencies.size <= 1) return

    val colors = DenkThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.currency),
            style = AppTypography.LabelSmall.copy(color = colors.textPrimary),
        )
        Spacer(modifier = Modifier.width(8.dp))
        DenkPickerPill(
            selectedValue = activeCurrencyCode,
            items = remember(availableCurrencies) {
                DenkCurrencyPicker.buildStringItems(availableCurrencies)
            },
            title = stringResource(R.string.currency),
            isCompact = true,
            onChanged = onCurrencySelected,
        )
    }
}
