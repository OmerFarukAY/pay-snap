package com.omerfarukay.paysnap.features.receipts.presentation

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.core.theme.AppColors
import com.omerfarukay.paysnap.core.theme.AppHaptics
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.DenkButton
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.core.ui.DenkCurrencyPicker
import com.omerfarukay.paysnap.core.ui.DenkPickerItem
import com.omerfarukay.paysnap.core.ui.DenkPickerPill
import com.omerfarukay.paysnap.core.utils.DecimalInputFilter
import com.omerfarukay.paysnap.core.utils.ToastManager
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import com.omerfarukay.paysnap.features.receipts.data.local.ArchivedReceiptItem
import com.omerfarukay.paysnap.features.receipts.data.local.ArchivedReceiptRecord
import com.omerfarukay.paysnap.features.receipts.domain.calculator.BillAdjustment
import com.omerfarukay.paysnap.features.receipts.domain.calculator.BillAdjustmentCalculator
import com.omerfarukay.paysnap.features.receipts.domain.calculator.DiscountPolicy
import com.omerfarukay.paysnap.features.receipts.domain.calculator.ItemAllocation
import com.omerfarukay.paysnap.features.receipts.domain.calculator.ItemAssignmentState
import com.omerfarukay.paysnap.features.receipts.domain.calculator.SplitParticipant
import com.omerfarukay.paysnap.features.receipts.domain.calculator.TipPolicy
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ConfirmedReceiptSplitAdapter
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSavePayload
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSavePhase
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.parseReceiptTipMinor
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.scaleSnapshotForCurrency
import java.util.Date

private const val MAX_RECEIPT_PARTICIPANTS = 20

internal fun updateReceiptAssignment(
    assignedIds: Set<String>,
    oldSelection: Set<String>,
    newSelection: Set<String>,
): Set<String> = if (assignedIds == oldSelection) newSelection else assignedIds.intersect(newSelection)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReceiptItemSplitScreen(
    session: ReceiptSplitSaveSession,
    onBack: () -> Unit,
    onSave: (ReceiptSavePayload?) -> Unit,
    onSaved: () -> Boolean,
) {
    val group = session.group
    val members = session.members
    val currentUserId = session.scope.ownerUid
    val confirmedReceipt = session.receipt
    val saveState by session.operation.state.collectAsStateWithLifecycle()
    val isSaving = saveState.phase == ReceiptSavePhase.SAVING
    val draftLocked = saveState.phase != ReceiptSavePhase.DRAFT
    val frozen = saveState.payload
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val view = LocalView.current
    BackHandler {
        if (session.operation.state.value.phase != ReceiptSavePhase.SAVING) onBack()
    }

    val eligibleMembers = remember(members, currentUserId) {
        val frozenIds = frozen?.expense?.let { it.participants + it.payers.keys }.orEmpty()
        val available = members.filter { !it.hasLeft || it.uid in frozenIds }
        if (available.size > MAX_RECEIPT_PARTICIPANTS) available.sortedBy { it.uid != currentUserId } else available
    }
    val defaultIds = remember(eligibleMembers) {
        frozen?.expense?.participants?.toSet()
            ?: eligibleMembers.take(MAX_RECEIPT_PARTICIPANTS).map { it.uid }.toSet()
    }
    var selectedIds by remember(defaultIds) { mutableStateOf(defaultIds) }
    var draftIds by remember { mutableStateOf<Set<String>?>(null) }
    val activeMembers = remember(eligibleMembers, selectedIds) { eligibleMembers.filter { it.uid in selectedIds } }
    val participants = remember(activeMembers) {
        activeMembers.map { m -> SplitParticipant(id = m.uid) }
    }
    val guestLabel = stringResource(R.string.guest_label)
    val memberNameById = remember(members) { members.associate { it.uid to it.displayName } }
    val memberLabelById = remember(eligibleMembers, guestLabel) {
        eligibleMembers.associate { member ->
            member.uid to if (member.isGuest) "${member.displayName} · $guestLabel" else member.displayName
        }
    }

    val rawSnapshotResult = remember(confirmedReceipt) {
        runCatching { ConfirmedReceiptSplitAdapter.adapt(confirmedReceipt) }
    }
    val rawSnapshot = rawSnapshotResult.getOrNull()

    var currency by remember {
        mutableStateOf(Currency.fromCode(frozen?.expense?.currency ?: session.initialCurrencyCode ?: group.defaultCurrency))
    }

    val selectedCurrency = currency
    val snapshotResult = remember(rawSnapshot, selectedCurrency) {
        rawSnapshot?.let { runCatching { scaleSnapshotForCurrency(it, selectedCurrency) } }
    }
    val snapshot = snapshotResult?.getOrNull()

    var titleText by remember {
        mutableStateOf(frozen?.expense?.title ?: confirmedReceipt.merchantName?.trim().orEmpty().ifBlank { "Receipt" }.take(100))
    }
    var category by remember { mutableStateOf(frozen?.expense?.category ?: ExpenseCategory.FOOD) }
    var payerUid by remember(eligibleMembers) {
        mutableStateOf(
            frozen?.expense?.payers?.keys?.firstOrNull()
                ?: currentUserId.takeIf { uid -> eligibleMembers.any { it.uid == uid } }
                ?: eligibleMembers.firstOrNull()?.uid
                ?: currentUserId
        )
    }
    var tipText by remember {
        val savedTip = frozen?.archive?.adjustmentMinor?.takeIf { it > 0L }
        mutableStateOf(savedTip?.let { currency.formatMinor(it, includeSymbol = false) }.orEmpty())
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Per-item assigned member UIDs; default every item to split equally across all active members
    val itemAssignments = remember(rawSnapshot, defaultIds) {
        mutableStateMapOf<String, Set<String>>().apply {
            val allUids = defaultIds
            rawSnapshot?.lineItems?.forEach { line ->
                val savedAssignments = frozen?.archive?.items?.firstOrNull { it.id == line.id }?.assignedMemberIds
                put(line.id, savedAssignments?.toSet() ?: allUids)
            }
        }
    }

    val enteredTip = tipText
    val tipMinor = remember(enteredTip, selectedCurrency) {
        parseReceiptTipMinor(enteredTip, selectedCurrency)
    }

    val currentAssignments = itemAssignments.toMap()
    val unassignedCount = remember(snapshot, currentAssignments) {
        snapshot?.lineItems?.count { currentAssignments[it.id].orEmpty().isEmpty() } ?: 0
    }

    // Compute exact per-member breakdown using Gökmen's ItemAssignmentState + BillAdjustmentCalculator
    val financialSummaryResult = remember(snapshot, participants, currentAssignments, tipMinor) {
        if (snapshot == null || tipMinor == null || participants.isEmpty()) return@remember null
        runCatching {
            val allocations = LinkedHashMap<String, ItemAllocation>()
            for (line in snapshot.lineItems) {
                val selected = currentAssignments[line.id].orEmpty()
                val ordered = participants.map { it.id }.filter { it in selected }
                when {
                    ordered.size == 1 -> allocations[line.id] = ItemAllocation.Whole(ordered.first())
                    ordered.size > 1 -> allocations[line.id] = ItemAllocation.Shared(ordered)
                }
            }
            val assignmentState = ItemAssignmentState(
                participants = participants,
                lineItems = snapshot.lineItems,
                allocations = allocations,
            )
            val discountPolicy = if (snapshot.discountMinor > 0L) {
                DiscountPolicy(adjustment = BillAdjustment.Fixed("receipt_discount", snapshot.discountMinor))
            } else {
                DiscountPolicy()
            }
            val tipPolicy = if (tipMinor > 0L) {
                TipPolicy(adjustment = BillAdjustment.Fixed("receipt_tip", tipMinor))
            } else {
                TipPolicy()
            }
            BillAdjustmentCalculator.calculate(
                state = assignmentState,
                discount = discountPolicy,
                tip = tipPolicy,
            )
        }
    }
    val financialSummary = financialSummaryResult?.getOrNull()
    val invalidAmountMessage = stringResource(R.string.error_enter_valid_amount)
    val currencyError = when {
        snapshotResult?.isFailure == true -> "${selectedCurrency.code}: $invalidAmountMessage"
        tipMinor == null -> "${stringResource(R.string.receipt_split_tip_amount)} (${selectedCurrency.code}): $invalidAmountMessage"
        else -> null
    }
    val saveError = when (saveState.phase) {
        ReceiptSavePhase.CLOUD_UNCONFIRMED -> stringResource(R.string.receipt_save_cloud_unconfirmed)
        ReceiptSavePhase.ARCHIVE_PENDING -> stringResource(R.string.receipt_save_archive_pending)
        ReceiptSavePhase.CONFLICT -> stringResource(R.string.receipt_save_conflict)
        else -> null
    }
    val effectiveErrorMessage = saveError
        ?: rawSnapshotResult.exceptionOrNull()?.message
        ?: currencyError
        ?: errorMessage
        ?: financialSummaryResult?.exceptionOrNull()?.message

    val currencyItems = remember { DenkCurrencyPicker.buildCurrencyItems() }
    val savedToastText = stringResource(R.string.receipt_saved_toast)

    LaunchedEffect(saveState.phase) {
        if (saveState.phase == ReceiptSavePhase.COMPLETE && onSaved()) {
            AppHaptics.medium(view)
            ToastManager.showSuccess(savedToastText)
        }
    }

    fun saveExpense() {
        if (session.operation.state.value.phase != ReceiptSavePhase.DRAFT ||
            currency != selectedCurrency || tipText != enteredTip ||
            itemAssignments.toMap() != currentAssignments
        ) return
        val snap = snapshot ?: return
        val summary = financialSummary ?: return
        val savedCurrency = snap.currency
        val savedTipMinor = summary.totals.tipKurus
        val cleanTitle = titleText.trim().take(100)
        if (cleanTitle.isEmpty()) {
            errorMessage = context.getString(R.string.error_enter_expense_title)
            return
        }
        if (unassignedCount > 0) {
            errorMessage = context.getString(R.string.receipt_split_unassigned, unassignedCount)
            return
        }
        val splits = LinkedHashMap<String, Long>()
        for (share in summary.personShares) {
            if (share.amounts.netKurus > 0L) {
                splits[share.participant.id] = share.amounts.netKurus
            }
        }
        val finalTotal = summary.totals.netKurus
        if (finalTotal <= 0L || splits.isEmpty()) {
            errorMessage = context.getString(R.string.error_enter_valid_amount)
            return
        }

        errorMessage = null

        val now = Date()
        val expenseId = session.scope.sessionId
        val notesSummary = buildString {
            append("${snap.lineItems.size} items")
            if (snap.discountMinor > 0L) {
                append(" · -${savedCurrency.formatMinor(snap.discountMinor)}")
            }
            if (savedTipMinor > 0L) {
                append(" · +${savedCurrency.formatMinor(savedTipMinor)}")
            }
        }

        val expense = ExpenseModel(
            id = expenseId,
            groupId = group.id,
            title = cleanTitle,
            notes = notesSummary,
            category = category,
            currency = savedCurrency.code,
            totalMinor = finalTotal,
            date = now,
            splitMethod = SplitMethod.CUSTOM,
            payers = mapOf(payerUid to finalTotal),
            participants = splits.keys.toList(),
            splits = splits,
            createdBy = currentUserId,
            createdAt = now,
            updatedAt = now,
        )

        val archivedItems = snap.lineItems.map { line ->
            val assignedIds = participants.map { it.id }.filter { it in currentAssignments[line.id].orEmpty() }
            ArchivedReceiptItem(
                id = line.id,
                name = line.name,
                quantity = line.quantity,
                totalMinor = line.totalPriceKurus,
                assignedMemberIds = assignedIds,
                assignedMemberNames = assignedIds.map { uid -> memberNameById[uid] ?: uid },
            )
        }
        val archiveRecord = ArchivedReceiptRecord(
            expenseId = expenseId,
            groupId = group.id,
            merchantName = cleanTitle,
            currencyCode = savedCurrency.code,
            grossTotalMinor = snap.grossMinor,
            discountMinor = snap.discountMinor,
            discountLabel = snap.discountLabel,
            adjustmentMinor = savedTipMinor,
            adjustmentLabel = if (savedTipMinor > 0L) context.getString(R.string.receipt_split_adjustments) else null,
            finalTotalMinor = finalTotal,
            detectedTotalMinor = snap.detectedTotalMinor,
            imagePath = null,
            aiInsightNote = confirmedReceipt.aiInsightNote,
            createdAtEpochMs = now.time,
            items = archivedItems,
        )

        onSave(ReceiptSavePayload(expense, archiveRecord, session.imageUri))
    }

    Scaffold(
        containerColor = colors.bg,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = { if (session.operation.state.value.phase != ReceiptSavePhase.SAVING) onBack() },
                        enabled = !isSaving,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.receipt_split_title),
                        style = AppTypography.H2.copy(color = colors.textPrimary),
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.surface,
                    navigationIconContentColor = colors.textPrimary,
                ),
            )
        },
        bottomBar = {
            Surface(
                color = colors.surface,
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                ) {
                    val canRetry = saveState.phase == ReceiptSavePhase.CLOUD_UNCONFIRMED ||
                        saveState.phase == ReceiptSavePhase.ARCHIVE_PENDING
                    val canSave = !draftLocked && snapshot != null && unassignedCount == 0 && financialSummary != null
                    DenkButton(
                        label = stringResource(if (canRetry) R.string.common_retry else R.string.receipt_split_save_expense),
                        isLoading = isSaving,
                        labelMaxLines = 2,
                        fullWidth = true,
                        onClick = when {
                            canRetry -> { { onSave(null) } }
                            canSave -> { { saveExpense() } }
                            else -> null
                        },
                        icon = Icons.Rounded.Check,
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (effectiveErrorMessage != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.negativeBg)
                        .border(1.dp, colors.negativeFg.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = colors.negativeFg,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = effectiveErrorMessage,
                        style = AppTypography.BodySmall.copy(color = colors.negativeFg),
                    )
                }
            }

            if (!draftLocked && eligibleMembers.size > MAX_RECEIPT_PARTICIPANTS) {
                TextButton(enabled = !draftLocked, onClick = { draftIds = selectedIds }) {
                    Text(stringResource(R.string.receipt_choose_participants, selectedIds.size, MAX_RECEIPT_PARTICIPANTS))
                }
                draftIds?.let { draft ->
                    AlertDialog(
                        onDismissRequest = { draftIds = null },
                        title = {
                            Text(stringResource(R.string.receipt_choose_participants, draft.size, MAX_RECEIPT_PARTICIPANTS))
                        },
                        text = {
                            LazyColumn(Modifier.heightIn(max = 300.dp)) {
                                items(eligibleMembers, key = { it.uid }) { member ->
                                    val included = member.uid in draft
                                    FilterChip(
                                        selected = included,
                                        enabled = included || draft.size < MAX_RECEIPT_PARTICIPANTS,
                                        onClick = { draftIds = if (included) draft - member.uid else draft + member.uid },
                                        label = { Text(memberLabelById[member.uid].orEmpty()) },
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(enabled = draft.isNotEmpty(), onClick = {
                                itemAssignments.toMap().forEach { (id, selected) ->
                                    itemAssignments[id] = updateReceiptAssignment(selected, selectedIds, draft)
                                }
                                selectedIds = draft
                                draftIds = null
                            }) { Text(stringResource(R.string.common_confirm)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { draftIds = null }) { Text(stringResource(R.string.common_cancel)) }
                        },
                    )
                }
            }

            // 1. Expense Title, Currency & Category Card
            DenkCard(padding = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = titleText,
                            onValueChange = { if (!draftLocked) titleText = it.take(100) },
                            enabled = !draftLocked,
                            label = { Text(stringResource(R.string.expense_title)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        )
                        DenkPickerPill(
                            selectedValue = currency,
                            items = currencyItems,
                            title = stringResource(R.string.change_currency),
                            selectedLabelBuilder = { it.value.code },
                            onChanged = { newCurrency ->
                                if (!draftLocked && newCurrency != currency) {
                                    currency = newCurrency
                                    errorMessage = null
                                }
                            },
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ExpenseCategory.entries.forEach { cat ->
                            val selected = cat == category
                            FilterChip(
                                selected = selected,
                                onClick = { if (!draftLocked) category = cat },
                                enabled = !draftLocked,
                                label = {
                                    Text(
                                        text = stringResource(cat.labelRes),
                                        style = AppTypography.LabelSmall,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = cat.icon,
                                        contentDescription = null,
                                        tint = cat.color,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                            )
                        }
                    }
                }
            }

            // 2. Who Paid?
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.expense_paid_by),
                    style = AppTypography.H3.copy(color = colors.textPrimary),
                )
                if (eligibleMembers.size > MAX_RECEIPT_PARTICIPANTS && !draftLocked) {
                    DenkPickerPill(
                        selectedValue = payerUid,
                        items = eligibleMembers.map { DenkPickerItem(it.uid, memberLabelById[it.uid].orEmpty()) },
                        title = stringResource(R.string.expense_paid_by),
                        onChanged = { payerUid = it },
                    )
                } else FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val payerChoices = if (draftLocked) eligibleMembers.filter { it.uid == payerUid } else eligibleMembers
                    payerChoices.forEach { member ->
                        FilterChip(
                            selected = payerUid == member.uid,
                            onClick = { if (!draftLocked) payerUid = member.uid },
                            enabled = !draftLocked,
                            label = { Text(memberLabelById[member.uid].orEmpty()) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colorScheme.secondaryContainer,
                                selectedLabelColor = colorScheme.onSecondaryContainer,
                            ),
                        )
                    }
                }
            }

            // 3. Item-Level Assignment Cards (Gökmen's Engine)
            if (snapshot != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.receipt_extracted_items, snapshot.lineItems.size),
                            style = AppTypography.H3.copy(color = colors.textPrimary),
                        )
                        Text(
                            text = stringResource(R.string.receipt_split_assign_hint),
                            style = AppTypography.BodySmall.copy(color = colors.textSecondary),
                        )
                    }
                    TextButton(
                        enabled = !draftLocked,
                        onClick = {
                            if (draftLocked) return@TextButton
                            val allUids = activeMembers.map { it.uid }.toSet()
                            snapshot.lineItems.forEach { line -> itemAssignments[line.id] = allUids }
                        },
                    ) {
                        Icon(Icons.Rounded.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.receipt_split_assign_all))
                    }
                }

                snapshot.lineItems.forEach { line ->
                    val assignedSet = itemAssignments[line.id].orEmpty()
                    val isUnassigned = assignedSet.isEmpty()

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surface,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isUnassigned) colors.warningFg else colors.borderSubtle,
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    if (line.quantity > 1) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .background(colorScheme.secondaryContainer, CircleShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = "${line.quantity}x",
                                                style = AppTypography.LabelSmall.copy(
                                                    color = colorScheme.onSecondaryContainer,
                                                    fontWeight = FontWeight.Bold,
                                                ),
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text(
                                        text = line.name,
                                        style = AppTypography.BodyMedium.copy(
                                            color = colors.textPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                    )
                                }
                                Text(
                                    text = currency.formatMinor(line.totalPriceKurus),
                                    style = AppTypography.monetary(15.sp, FontWeight.Bold, colors.textPrimary),
                                )
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                activeMembers.forEach { member ->
                                    val selected = member.uid in assignedSet
                                    FilterChip(
                                        selected = selected,
                                        enabled = !draftLocked,
                                        onClick = {
                                            if (draftLocked) return@FilterChip
                                            AppHaptics.selection(view)
                                            itemAssignments[line.id] = if (selected) {
                                                assignedSet - member.uid
                                            } else {
                                                assignedSet + member.uid
                                            }
                                        },
                                        label = {
                                            Text(
                                                text = memberLabelById[member.uid].orEmpty(),
                                                style = AppTypography.LabelSmall,
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = colorScheme.secondaryContainer,
                                            selectedLabelColor = colorScheme.onSecondaryContainer,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Optional Tip / Service Fee
            DenkCard(padding = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.receipt_split_adjustments),
                        style = AppTypography.H3.copy(color = colors.textPrimary),
                    )
                    if (snapshot != null && snapshot.discountMinor > 0L) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = snapshot.discountLabel ?: stringResource(R.string.receipt_item_discount),
                                style = AppTypography.BodyMedium.copy(color = colors.positiveFg),
                            )
                            Text(
                                text = "-${currency.formatMinor(snapshot.discountMinor)}",
                                style = AppTypography.monetary(14.sp, FontWeight.Bold, colors.positiveFg),
                            )
                        }
                    }
                    OutlinedTextField(
                        value = tipText,
                        enabled = !draftLocked,
                        onValueChange = { raw ->
                            if (!draftLocked) tipText = DecimalInputFilter.filter(tipText, raw, maxOf(2, currency.minorUnitDigits))
                        },
                        label = { Text(stringResource(R.string.receipt_split_tip_amount)) },
                        prefix = { Text("${currency.symbol} ") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    )
                }
            }

            // 5. Live Per-Member Financial Summary
            if (financialSummary != null) {
                DenkCard(padding = PaddingValues(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.receipt_split_per_member),
                                style = AppTypography.H3.copy(color = colors.textPrimary),
                            )
                            Text(
                                text = currency.formatMinor(financialSummary.totals.netKurus),
                                style = AppTypography.monetary(18.sp, FontWeight.Bold, colorScheme.primary),
                            )
                        }
                        HorizontalDivider(color = colors.borderSubtle)
                        financialSummary.personShares.forEach { share ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = memberLabelById[share.participant.id] ?: share.participant.id,
                                    style = AppTypography.BodyMedium.copy(color = colors.textPrimary),
                                )
                                Text(
                                    text = currency.formatMinor(share.amounts.netKurus),
                                    style = AppTypography.monetary(15.sp, FontWeight.SemiBold, colors.textPrimary),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
