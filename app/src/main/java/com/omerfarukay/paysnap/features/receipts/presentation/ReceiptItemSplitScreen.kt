package com.omerfarukay.paysnap.features.receipts.presentation

import android.net.Uri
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.core.errors.localizedErrorMessage
import com.omerfarukay.paysnap.core.theme.AppColors
import com.omerfarukay.paysnap.core.theme.AppHaptics
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.DenkButton
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.core.ui.DenkCurrencyPicker
import com.omerfarukay.paysnap.core.ui.DenkPickerPill
import com.omerfarukay.paysnap.core.utils.DecimalInputFilter
import com.omerfarukay.paysnap.core.utils.ToastManager
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.receipts.data.local.ArchivedReceiptItem
import com.omerfarukay.paysnap.features.receipts.data.local.ArchivedReceiptRecord
import com.omerfarukay.paysnap.features.receipts.domain.calculator.BillAdjustment
import com.omerfarukay.paysnap.features.receipts.domain.calculator.BillAdjustmentCalculator
import com.omerfarukay.paysnap.features.receipts.domain.calculator.DiscountPolicy
import com.omerfarukay.paysnap.features.receipts.domain.calculator.ItemAllocation
import com.omerfarukay.paysnap.features.receipts.domain.calculator.ItemAssignmentState
import com.omerfarukay.paysnap.features.receipts.domain.calculator.SplitParticipant
import com.omerfarukay.paysnap.features.receipts.domain.calculator.TipPolicy
import com.omerfarukay.paysnap.features.receipts.domain.model.ConfirmedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ConfirmedReceiptSplitAdapter
import kotlinx.coroutines.launch
import java.util.Date
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReceiptItemSplitScreen(
    group: GroupModel,
    members: List<GroupMember>,
    currentUserId: String,
    initialCurrencyCode: String?,
    confirmedReceipt: ConfirmedReceipt,
    imageUriString: String?,
    onBack: () -> Unit,
    onSaveReceiptExpense: suspend (ExpenseModel, ArchivedReceiptRecord, Uri?) -> Unit,
    onSaved: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val allActiveMembers = remember(members) { members.filter { !it.hasLeft } }
    val activeMembers = remember(allActiveMembers, currentUserId) {
        if (allActiveMembers.size <= 20) {
            allActiveMembers
        } else {
            val currentMember = allActiveMembers.firstOrNull { it.uid == currentUserId }
            val others = allActiveMembers.filter { it.uid != currentUserId }
            if (currentMember != null) {
                listOf(currentMember) + others.take(19)
            } else {
                allActiveMembers.take(20)
            }
        }
    }
    val truncatedMemberCount = (allActiveMembers.size - activeMembers.size).coerceAtLeast(0)
    val participants = remember(activeMembers) {
        activeMembers.map { m -> SplitParticipant(id = m.uid) }
    }
    val memberNameById = remember(activeMembers) {
        activeMembers.associate { it.uid to it.displayName }
    }

    val rawSnapshotResult = remember(confirmedReceipt) {
        runCatching { ConfirmedReceiptSplitAdapter.adapt(confirmedReceipt) }
    }
    val rawSnapshot = rawSnapshotResult.getOrNull()

    var currency by remember {
        mutableStateOf(Currency.fromCode(initialCurrencyCode ?: group.defaultCurrency))
    }

    // Rescale 2-decimal receipt kurus into the active currency's minor unit (e.g. JPY minorUnitDigits == 0)
    val snapshot = remember(rawSnapshot, currency) {
        rawSnapshot?.let { snap -> scaleSnapshotForCurrency(snap, currency) }
    }

    var titleText by remember {
        mutableStateOf(confirmedReceipt.merchantName?.trim().orEmpty().ifBlank { "Receipt" }.take(100))
    }
    var category by remember { mutableStateOf(ExpenseCategory.FOOD) }
    var payerUid by remember(activeMembers) {
        mutableStateOf(
            currentUserId.takeIf { uid -> activeMembers.any { it.uid == uid } }
                ?: activeMembers.firstOrNull()?.uid
                ?: currentUserId
        )
    }
    var tipText by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val pendingExpenseId = remember(rawSnapshot) { UUID.randomUUID().toString() }

    LaunchedEffect(currency.minorUnitDigits) {
        if (currency.minorUnitDigits == 0 && (tipText.contains('.') || tipText.contains(','))) {
            tipText = tipText.replace(',', '.').substringBefore('.')
        }
    }

    // Per-item assigned member UIDs; default every item to split equally across all active members
    val itemAssignments = remember(snapshot, activeMembers) {
        mutableStateMapOf<String, Set<String>>().apply {
            val allUids = activeMembers.map { it.uid }.toSet()
            snapshot?.lineItems?.forEach { line ->
                put(line.id, allUids)
            }
        }
    }

    val tipMinor = remember(tipText, currency) {
        currency.parseToMinor(tipText)?.coerceAtLeast(0L) ?: 0L
    }

    val unassignedCount = remember(snapshot, itemAssignments.toMap()) {
        snapshot?.lineItems?.count { itemAssignments[it.id].orEmpty().isEmpty() } ?: 0
    }

    // Compute exact per-member breakdown using Gökmen's ItemAssignmentState + BillAdjustmentCalculator
    val financialSummaryResult = remember(snapshot, participants, itemAssignments.toMap(), tipMinor) {
        if (snapshot == null || participants.isEmpty()) return@remember null
        runCatching {
            val allocations = LinkedHashMap<String, ItemAllocation>()
            for (line in snapshot.lineItems) {
                val selected = itemAssignments[line.id].orEmpty()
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
            val discountPolicy = if (snapshot.discountKurus > 0L) {
                DiscountPolicy(adjustment = BillAdjustment.Fixed("receipt_discount", snapshot.discountKurus))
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
    val effectiveErrorMessage = errorMessage
        ?: rawSnapshotResult.exceptionOrNull()?.message
        ?: financialSummaryResult?.exceptionOrNull()?.message

    val currencyItems = remember { DenkCurrencyPicker.buildCurrencyItems() }
    val savedToastText = stringResource(R.string.receipt_saved_toast)

    fun saveExpense() {
        if (isSaving) return
        val snap = snapshot ?: return
        val summary = financialSummary ?: return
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

        isSaving = true
        errorMessage = null

        val now = Date()
        val expenseId = pendingExpenseId
        val notesSummary = buildString {
            append("${snap.lineItems.size} items")
            if (snap.discountKurus > 0L) {
                append(" · -${currency.formatMinor(snap.discountKurus)}")
            }
            if (tipMinor > 0L) {
                append(" · +${currency.formatMinor(tipMinor)}")
            }
        }

        val expense = ExpenseModel(
            id = expenseId,
            groupId = group.id,
            title = cleanTitle,
            notes = notesSummary,
            category = category,
            currency = currency.code,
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
            val assignedIds = participants.map { it.id }.filter { it in itemAssignments[line.id].orEmpty() }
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
            currencyCode = currency.code,
            grossTotalMinor = snap.grossTotalKurus,
            discountMinor = snap.discountKurus,
            discountLabel = snap.discountLabel,
            adjustmentMinor = tipMinor,
            adjustmentLabel = if (tipMinor > 0L) context.getString(R.string.receipt_split_adjustments) else null,
            finalTotalMinor = finalTotal,
            detectedTotalMinor = confirmedReceipt.detectedTotalKurus?.let {
                scaleKurusToCurrencyMinor(it, currency)
            },
            imagePath = null,
            aiInsightNote = confirmedReceipt.aiInsightNote,
            createdAtEpochMs = now.time,
            items = archivedItems,
        )

        scope.launch {
            try {
                onSaveReceiptExpense(
                    expense,
                    archiveRecord,
                    imageUriString?.let { runCatching { Uri.parse(it) }.getOrNull() },
                )
                AppHaptics.medium(view)
                ToastManager.showSuccess(savedToastText)
                onSaved()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                errorMessage = context.localizedErrorMessage(e)
            } finally {
                isSaving = false
            }
        }
    }

    Scaffold(
        containerColor = colors.bg,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !isSaving) {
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
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                ) {
                    val canSave = !isSaving && snapshot != null && unassignedCount == 0 && financialSummary != null
                    DenkButton(
                        label = stringResource(R.string.receipt_split_save_expense),
                        isLoading = isSaving,
                        fullWidth = true,
                        onClick = if (canSave) { { saveExpense() } } else null,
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

            if (truncatedMemberCount > 0) {
                Text(
                    text = stringResource(R.string.receipt_split_members_capped, 20, truncatedMemberCount),
                    style = AppTypography.Caption.copy(color = colors.textSecondary),
                )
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
                            onValueChange = { titleText = it.take(100) },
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
                            onChanged = { newCurr -> currency = newCurr },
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
                                onClick = { category = cat },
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
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    activeMembers.forEach { member ->
                        FilterChip(
                            selected = payerUid == member.uid,
                            onClick = { payerUid = member.uid },
                            label = { Text(member.displayName) },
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
                        onClick = {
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
                                        onClick = {
                                            AppHaptics.selection(view)
                                            itemAssignments[line.id] = if (selected) {
                                                assignedSet - member.uid
                                            } else {
                                                assignedSet + member.uid
                                            }
                                        },
                                        label = {
                                            Text(
                                                text = member.displayName,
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
                    if (snapshot != null && snapshot.discountKurus > 0L) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = snapshot.discountLabel ?: stringResource(R.string.receipt_item_discount),
                                style = AppTypography.BodyMedium.copy(color = colors.positiveFg),
                            )
                            Text(
                                text = "-${currency.formatMinor(snapshot.discountKurus)}",
                                style = AppTypography.monetary(14.sp, FontWeight.Bold, colors.positiveFg),
                            )
                        }
                    }
                    OutlinedTextField(
                        value = tipText,
                        onValueChange = { raw ->
                            tipText = DecimalInputFilter.filter(tipText, raw, currency.minorUnitDigits)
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
                                    text = memberNameById[share.participant.id] ?: share.participant.id,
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

/**
 * Converts a 2-decimal receipt kurus value (divisor = 100) into [targetCurrency]'s minor units
 * using half-up rounding when downscaling (e.g. JPY minorUnitDigits == 0: 500_00L -> 500L).
 */
internal fun scaleKurusToCurrencyMinor(kurus: Long, targetCurrency: Currency): Long {
    val digits = targetCurrency.minorUnitDigits
    if (digits == 2) return kurus
    return if (digits < 2) {
        var factor = 1L
        repeat(2 - digits) { factor *= 10L }
        val half = factor / 2L
        if (kurus >= 0L) (kurus + half) / factor else (kurus - half) / factor
    } else {
        var factor = 1L
        repeat(digits - 2) { factor *= 10L }
        Math.multiplyExact(kurus, factor)
    }
}

internal fun scaleSnapshotForCurrency(
    snapshot: com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSplitSnapshot,
    targetCurrency: Currency,
): com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSplitSnapshot {
    if (targetCurrency.minorUnitDigits == 2) return snapshot
    val scaledItems = snapshot.lineItems.map { item ->
        val scaledPrice = scaleKurusToCurrencyMinor(item.totalPriceKurus, targetCurrency).coerceAtLeast(1L)
        com.omerfarukay.paysnap.features.receipts.domain.calculator.SplitLineItem(
            id = item.id,
            name = item.name,
            quantity = item.quantity,
            totalPriceKurus = scaledPrice,
        )
    }
    val scaledGross = scaledItems.sumOf { it.totalPriceKurus }
    val scaledDiscount = scaleKurusToCurrencyMinor(snapshot.discountKurus, targetCurrency)
        .coerceIn(0L, scaledGross)
    val scaledNet = (scaledGross - scaledDiscount).coerceAtLeast(0L)
    val scaledDetected = snapshot.detectedTotalKurus?.let { scaleKurusToCurrencyMinor(it, targetCurrency) }
    return com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSplitSnapshot(
        lineItems = scaledItems,
        totalKurus = scaledNet,
        detectedTotalKurus = scaledDetected,
        sourceIsTotalMatched = snapshot.sourceIsTotalMatched,
        confidenceWarningItemIds = snapshot.confidenceWarningItemIds,
        totalWarnings = snapshot.totalWarnings,
        merchantName = snapshot.merchantName,
        aiInsightNote = snapshot.aiInsightNote,
        discountKurus = scaledDiscount,
        discountLabel = snapshot.discountLabel,
        grossTotalKurus = scaledGross,
    )
}
