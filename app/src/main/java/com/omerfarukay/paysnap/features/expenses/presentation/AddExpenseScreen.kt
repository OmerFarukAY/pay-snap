package com.omerfarukay.paysnap.features.expenses.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PieChartOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.core.errors.localizedErrorMessage
import com.omerfarukay.paysnap.core.theme.AppColors
import com.omerfarukay.paysnap.core.theme.AppHaptics
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.AppLoader
import com.omerfarukay.paysnap.core.ui.DenkButton
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.core.ui.DenkCurrencyPicker
import com.omerfarukay.paysnap.core.ui.DenkPickerPill
import com.omerfarukay.paysnap.core.ui.DenkTextField
import com.omerfarukay.paysnap.core.utils.DecimalInputFilter
import com.omerfarukay.paysnap.core.utils.ToastManager
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseSplitEngine
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import kotlinx.coroutines.launch
import java.util.Date
import java.util.UUID
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddExpenseScreen(
    group: GroupModel,
    members: List<GroupMember>,
    currentUserId: String,
    initialExpense: ExpenseModel? = null,
    initialCurrency: String? = null,
    onScanReceipt: (() -> Unit)? = null,
    onSaveExpense: suspend (ExpenseModel, Boolean) -> Unit,
    onDismiss: (saved: Boolean) -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    fun dismissKeyboard() {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    val activeMembers = remember(members, initialExpense) {
        if (initialExpense != null) {
            members.filter { m ->
                !m.hasLeft ||
                    m.uid in initialExpense.participants ||
                    initialExpense.payers.containsKey(m.uid)
            }
        } else {
            members.filter { !it.hasLeft }
        }
    }

    var currency by remember {
        mutableStateOf(
            Currency.fromCode(initialExpense?.currency ?: initialCurrency ?: group.defaultCurrency)
        )
    }
    var amountText by remember {
        mutableStateOf(
            initialExpense?.let { currency.formatMinor(it.totalMinor, includeSymbol = false) } ?: ""
        )
    }
    var titleText by remember { mutableStateOf(initialExpense?.title ?: "") }
    var notesText by remember { mutableStateOf(initialExpense?.notes ?: "") }
    var category by remember { mutableStateOf(initialExpense?.category ?: ExpenseCategory.FOOD) }
    val date = remember { initialExpense?.date ?: Date() }
    var splitMethod by remember { mutableStateOf(initialExpense?.splitMethod ?: SplitMethod.EQUAL) }

    var isMultiplePayers by remember { mutableStateOf((initialExpense?.payers?.size ?: 0) > 1) }
    var isSplitExpanded by remember { mutableStateOf(initialExpense != null && initialExpense.splitMethod != SplitMethod.EQUAL) }
    var singlePayerUid by remember {
        mutableStateOf(
            if (initialExpense != null && initialExpense.payers.size == 1) {
                initialExpense.payers.keys.first()
            } else {
                currentUserId.takeIf { uid -> activeMembers.any { it.uid == uid } }
                    ?: activeMembers.firstOrNull()?.uid
            }
        )
    }

    val payerInputs = remember(activeMembers) {
        mutableStateMapOf<String, String>().apply {
            activeMembers.forEach { m ->
                val amt = initialExpense?.payers?.get(m.uid) ?: 0L
                put(m.uid, if (amt > 0L) currency.formatMinor(amt, includeSymbol = false) else "")
            }
        }
    }

    var selectedParticipants by remember(activeMembers) {
        mutableStateOf(
            if (initialExpense != null) initialExpense.participants.toSet()
            else activeMembers.map { it.uid }.toSet()
        )
    }

    val customSplitInputs = remember(activeMembers) {
        mutableStateMapOf<String, String>().apply {
            activeMembers.forEach { m ->
                val amt = initialExpense?.splits?.get(m.uid) ?: 0L
                put(m.uid, if (amt > 0L) currency.formatMinor(amt, includeSymbol = false) else "")
            }
        }
    }

    val pctInputs = remember(activeMembers) {
        mutableStateMapOf<String, String>().apply {
            activeMembers.forEach { m ->
                if (initialExpense != null && initialExpense.splitMethod == SplitMethod.PERCENTAGE && initialExpense.totalMinor > 0) {
                    val splitAmt = initialExpense.splits[m.uid] ?: 0L
                    if (splitAmt > 0) {
                        val pct = (splitAmt.toDouble() * 100.0) / initialExpense.totalMinor.toDouble()
                        put(m.uid, "%.2f".format(java.util.Locale.US, pct).trimEnd('0').trimEnd('.'))
                    } else put(m.uid, "")
                } else {
                    put(m.uid, "")
                }
            }
        }
    }

    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }

    val parsedTotalMinor = currency.parseToMinor(amountText) ?: 0L
    val leftSuffix = stringResource(R.string.member_left_suffix)
    val guestLabel = stringResource(R.string.guest_label)
    val archivedGuestLabel = stringResource(R.string.guest_archived)
    fun displayName(m: GroupMember): String = when {
        m.isGuest -> "${m.displayName} · ${if (m.hasLeft) archivedGuestLabel else guestLabel}"
        m.hasLeft -> "${m.displayName}$leftSuffix"
        else -> m.displayName
    }

    // Live error calculation
    val errNeg = stringResource(R.string.error_negative_amount)
    val errTooManyPayers = stringResource(R.string.error_too_many_payers)
    val errTooManyParticipants = stringResource(R.string.error_too_many_participants)

    val liveErrorText: String? = run {
        if (parsedTotalMinor <= 0L) return@run null
        if (isMultiplePayers) {
            var sum = 0L
            var count = 0
            for (m in activeMembers) {
                val amt = currency.parseToMinor(payerInputs[m.uid].orEmpty()) ?: 0L
                if (amt > 0L) {
                    sum += amt
                    count++
                } else if (amt < 0L) return@run errNeg
            }
            if (count > 5) return@run errTooManyPayers
            if (sum != parsedTotalMinor) {
                val diff = parsedTotalMinor - sum
                val fmt = currency.formatMinor(abs(diff))
                return@run if (diff > 0) {
                    stringResource(R.string.expense_live_summary_remaining, fmt)
                } else {
                    stringResource(R.string.expense_live_summary_over, fmt)
                }
            }
        }
        when (splitMethod) {
            SplitMethod.CUSTOM -> {
                var sum = 0L
                var count = 0
                for (uid in selectedParticipants) {
                    val amt = currency.parseToMinor(customSplitInputs[uid].orEmpty()) ?: 0L
                    if (amt > 0L) {
                        sum += amt
                        count++
                    } else if (amt < 0L) return@run errNeg
                }
                if (count > 20) return@run errTooManyParticipants
                if (sum != parsedTotalMinor) {
                    val diff = parsedTotalMinor - sum
                    val fmt = currency.formatMinor(abs(diff))
                    return@run if (diff > 0) {
                        stringResource(R.string.expense_live_summary_remaining, fmt)
                    } else {
                        stringResource(R.string.expense_live_summary_over, fmt)
                    }
                }
            }
            SplitMethod.PERCENTAGE -> {
                var sumPct = 0.0
                var count = 0
                for (uid in selectedParticipants) {
                    val pct = pctInputs[uid].orEmpty().trim().replace(',', '.').toDoubleOrNull() ?: 0.0
                    if (pct > 0.0) {
                        sumPct += pct
                        count++
                    } else if (pct < 0.0) return@run errNeg
                }
                if (count > 20) return@run errTooManyParticipants
                if (abs(sumPct - 100.0) > 0.1) {
                    return@run stringResource(R.string.error_invalid_percentage_sum)
                }
            }
            SplitMethod.EQUAL -> {
                if (selectedParticipants.size > 20) return@run errTooManyParticipants
            }
        }
        null
    }

    val liveSummaryText = run {
        val count = selectedParticipants.size
        val formattedTotal = currency.formatMinor(parsedTotalMinor)
        if (!isMultiplePayers && singlePayerUid != null) {
            val payer = activeMembers.firstOrNull { it.uid == singlePayerUid } ?: activeMembers.firstOrNull()
            val payerName = payer?.let(::displayName).orEmpty()
            stringResource(R.string.expense_live_summary, payerName, formattedTotal, count)
        } else {
            stringResource(R.string.expense_live_summary_multiple, formattedTotal, count)
        }
    }

    val splitSummaryText = when (splitMethod) {
        SplitMethod.EQUAL -> stringResource(R.string.expense_split_summary_equally, selectedParticipants.size)
        SplitMethod.CUSTOM -> stringResource(R.string.expense_split_summary_custom, selectedParticipants.size)
        SplitMethod.PERCENTAGE -> stringResource(R.string.expense_split_summary_percentage, selectedParticipants.size)
    }

    val isSaveDisabled = liveErrorText != null || parsedTotalMinor <= 0L || selectedParticipants.isEmpty() || isSubmitting

    val errValidAmount = stringResource(R.string.error_enter_valid_amount)
    val errEnterTitle = stringResource(R.string.error_enter_expense_title)
    val errSelectParticipant = stringResource(R.string.error_select_participant)
    val errSelectPayer = stringResource(R.string.error_select_payer)
    val errAtLeastOneShare = stringResource(R.string.error_at_least_one_participant_share)

    val draftExpenseId = remember(initialExpense?.id) {
        initialExpense?.id ?: UUID.randomUUID().toString()
    }

    fun submit() {
        if (isSubmitting) return
        val totalMinor = currency.parseToMinor(amountText) ?: 0L
        if (totalMinor <= 0L) {
            errorMessage = errValidAmount
            return
        }
        val title = titleText.trim().take(100)
        if (title.isEmpty()) {
            errorMessage = errEnterTitle
            return
        }
        if (selectedParticipants.isEmpty()) {
            errorMessage = errSelectParticipant
            return
        }

        val payers = LinkedHashMap<String, Long>()
        if (!isMultiplePayers) {
            val pUid = singlePayerUid
            if (pUid == null) {
                errorMessage = errSelectPayer
                return
            }
            payers[pUid] = totalMinor
        } else {
            var sumPayers = 0L
            for (m in activeMembers) {
                val amt = currency.parseToMinor(payerInputs[m.uid].orEmpty()) ?: 0L
                if (amt > 0L) {
                    payers[m.uid] = amt
                    sumPayers += amt
                } else if (amt < 0L) {
                    errorMessage = errNeg
                    return
                }
            }
            if (payers.size > 5) {
                errorMessage = errTooManyPayers
                return
            }
            if (sumPayers != totalMinor) {
                errorMessage = context.getString(
                    R.string.error_payer_sum_mismatch,
                    currency.formatMinor(sumPayers),
                    currency.formatMinor(totalMinor),
                )
                return
            }
        }

        val rawSplits: MutableMap<String, Long> = try {
            when (splitMethod) {
                SplitMethod.EQUAL -> ExpenseSplitEngine.calculateEqualSplits(
                    totalMinor = totalMinor,
                    participantUids = selectedParticipants.toList(),
                ).toMutableMap()
                SplitMethod.CUSTOM -> {
                    val map = LinkedHashMap<String, Long>()
                    var sumCustom = 0L
                    for (uid in selectedParticipants) {
                        val amt = currency.parseToMinor(customSplitInputs[uid].orEmpty()) ?: 0L
                        if (amt > 0L) {
                            map[uid] = amt
                            sumCustom += amt
                        } else if (amt < 0L) {
                            errorMessage = errNeg
                            return
                        }
                    }
                    if (sumCustom != totalMinor) {
                        errorMessage = context.getString(
                            R.string.error_split_sum_mismatch,
                            currency.formatMinor(sumCustom),
                            currency.formatMinor(totalMinor),
                        )
                        return
                    }
                    map
                }
                SplitMethod.PERCENTAGE -> {
                    val pcts = LinkedHashMap<String, Double>()
                    for (uid in selectedParticipants) {
                        val pct = pctInputs[uid].orEmpty().trim().replace(',', '.').toDoubleOrNull() ?: 0.0
                        if (pct > 0.0) pcts[uid] = pct
                        else if (pct < 0.0) {
                            errorMessage = errNeg
                            return
                        }
                    }
                    ExpenseSplitEngine.calculatePercentageSplits(
                        totalMinor = totalMinor,
                        percentages = pcts,
                    ).toMutableMap()
                }
            }
        } catch (e: Throwable) {
            errorMessage = context.localizedErrorMessage(e)
            return
        }

        val originalCount = selectedParticipants.size
        rawSplits.entries.removeAll { it.value <= 0L }
        val finalParticipants = rawSplits.keys.toList()
        if (finalParticipants.isEmpty()) {
            errorMessage = errAtLeastOneShare
            return
        }
        if (finalParticipants.size > 20) {
            errorMessage = errTooManyParticipants
            return
        }
        val removedCount = originalCount - finalParticipants.size
        val now = Date()
        val expense = ExpenseModel(
            id = draftExpenseId,
            groupId = group.id,
            title = title,
            notes = notesText.trim().take(300).takeIf { it.isNotEmpty() },
            category = category,
            currency = currency.code,
            totalMinor = totalMinor,
            date = date,
            splitMethod = splitMethod,
            payers = payers,
            participants = finalParticipants,
            splits = rawSplits,
            createdBy = initialExpense?.createdBy ?: currentUserId,
            createdAt = initialExpense?.createdAt ?: now,
            updatedAt = now,
        )

        errorMessage = null
        isSubmitting = true
        scope.launch {
            try {
                onSaveExpense(expense, initialExpense != null)
                AppHaptics.medium(view)
                if (removedCount > 0) {
                    ToastManager.showInfo(
                        context.getString(R.string.expense_zero_share_removed, removedCount)
                    )
                }
                onDismiss(true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                errorMessage = context.localizedErrorMessage(e)
            } finally {
                isSubmitting = false
            }
        }
    }

    val currencyItems = remember { DenkCurrencyPicker.buildCurrencyItems() }

    Scaffold(
        containerColor = colors.bg,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { onDismiss(false) }, enabled = !isSubmitting) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close_button_tooltip),
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(
                            if (initialExpense != null) R.string.common_edit else R.string.add_expense
                        ),
                        style = AppTypography.H2.copy(color = colors.textPrimary),
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { dismissKeyboard() })
                }
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 32.dp),
        ) {
            if (errorMessage != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppColors.NegativeLight)
                        .border(1.dp, AppColors.Negative.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = AppColors.Negative,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = errorMessage!!,
                        style = AppTypography.BodySmall.copy(
                            color = AppColors.Negative,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            if (initialExpense == null && onScanReceipt != null) {
                Surface(
                    onClick = onScanReceipt,
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.secondaryContainer.copy(alpha = 0.75f),
                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DocumentScanner,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.receipt_scan_from_expense),
                            style = AppTypography.Button.copy(color = colorScheme.primary),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // 1. AMOUNT HERO INPUT
            DenkCard(
                padding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DenkPickerPill(
                        selectedValue = currency,
                        items = currencyItems,
                        title = stringResource(R.string.change_currency),
                        selectedLabelBuilder = { it.value.code },
                        textStyle = AppTypography.monetary(
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary,
                        ),
                        onChanged = { newCurr ->
                            currency = newCurr
                            if (newCurr.minorUnitDigits == 0) {
                                amountText = amountText.substringBefore('.')
                                payerInputs.keys.forEach { k ->
                                    payerInputs[k] = payerInputs[k].orEmpty().substringBefore('.')
                                }
                                customSplitInputs.keys.forEach { k ->
                                    customSplitInputs[k] = customSplitInputs[k].orEmpty().substringBefore('.')
                                }
                            }
                        },
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (amountText.isEmpty()) {
                            Text(
                                text = if (currency.minorUnitDigits == 0) "0" else "0.00",
                                style = AppTypography.monetary(
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textPrimary.copy(alpha = 0.2f),
                                ),
                            )
                        }
                        BasicTextField(
                            value = amountText,
                            onValueChange = {
                                amountText = DecimalInputFilter.filter(amountText, it, currency.minorUnitDigits)
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { dismissKeyboard() },
                            ),
                            textStyle = AppTypography.monetary(
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                            ),
                            cursorBrush = SolidColor(colorScheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 2. TITLE INPUT
            DenkTextField(
                value = titleText,
                onValueChange = { titleText = it },
                label = stringResource(R.string.expense_title),
                hintText = stringResource(R.string.expense_title_hint),
                imeAction = ImeAction.Done,
                onImeAction = { dismissKeyboard() },
            )

            Spacer(modifier = Modifier.height(16.dp))

            // CATEGORIES ROW
            Text(
                text = stringResource(R.string.expense_category),
                style = AppTypography.LabelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                ),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExpenseCategory.entries.forEach { cat ->
                    val isSelected = cat == category
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                if (isSelected) cat.color.copy(alpha = 0.15f)
                                else colors.surfaceSubtle
                            )
                            .border(
                                width = 1.5.dp,
                                color = if (isSelected) cat.color else Color.Transparent,
                                shape = RoundedCornerShape(20.dp),
                            )
                            .clickable {
                                AppHaptics.selection(view)
                                category = cat
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = cat.icon,
                            contentDescription = null,
                            tint = cat.color,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(cat.labelRes),
                            style = AppTypography.LabelSmall.copy(
                                color = if (isSelected) cat.color else colors.textPrimary,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            ),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // 3. WHO PAID?
            if (!isMultiplePayers) {
                Text(
                    text = stringResource(R.string.expense_paid_by),
                    style = AppTypography.H3.copy(color = colors.textPrimary),
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    activeMembers.forEach { m ->
                        val isSelected = m.uid == singlePayerUid
                        FilterChip(
                            selected = isSelected,
                            onClick = { singlePayerUid = m.uid },
                            label = {
                                Text(
                                    text = displayName(m),
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colorScheme.primary.copy(alpha = if (colors.isDark) 0.24f else 0.14f),
                                selectedLabelColor = colorScheme.primary,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = colors.border,
                                selectedBorderColor = colorScheme.primary,
                                selectedBorderWidth = 1.5.dp,
                            ),
                        )
                    }
                }
                TextButton(
                    onClick = { isMultiplePayers = true },
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(
                        text = stringResource(R.string.expense_paid_by_multiple_advanced),
                        style = AppTypography.LabelMedium.copy(color = colorScheme.primary),
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.expense_paid_by_multiple),
                        style = AppTypography.H3.copy(color = colors.textPrimary),
                    )
                    TextButton(onClick = { isMultiplePayers = false }) {
                        Text(
                            text = stringResource(R.string.expense_switch_to_single_payer),
                            style = AppTypography.LabelMedium.copy(color = colorScheme.primary),
                        )
                    }
                }
                DenkCard(padding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        activeMembers.forEach { m ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = displayName(m),
                                    modifier = Modifier.weight(1f),
                                    style = AppTypography.BodyMedium.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = colors.textPrimary,
                                    ),
                                )
                                OutlinedTextField(
                                    value = payerInputs[m.uid].orEmpty(),
                                    onValueChange = {
                                        payerInputs[m.uid] = DecimalInputFilter.filter(
                                            payerInputs[m.uid].orEmpty(),
                                            it,
                                            currency.minorUnitDigits,
                                        )
                                    },
                                    singleLine = true,
                                    prefix = { Text(currency.symbol) },
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Decimal,
                                        imeAction = ImeAction.Done,
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = { dismissKeyboard() },
                                    ),
                                    textStyle = AppTypography.monetary(fontSize = 15.sp, color = colors.textPrimary).copy(
                                        textAlign = TextAlign.End,
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.width(125.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // 4. SPLIT
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.expense_split),
                    style = AppTypography.H3.copy(color = colors.textPrimary),
                )
                TextButton(onClick = { isSplitExpanded = !isSplitExpanded }) {
                    Text(
                        text = stringResource(
                            if (isSplitExpanded) R.string.common_done else R.string.expense_split_customize
                        ),
                        style = AppTypography.LabelMedium.copy(color = colorScheme.primary),
                    )
                }
            }

            if (!isSplitExpanded) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceSubtle)
                        .border(1.dp, colorScheme.outline.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                        .clickable { isSplitExpanded = true }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PieChartOutline,
                        contentDescription = null,
                        tint = colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = splitSummaryText,
                        modifier = Modifier.weight(1f),
                        style = AppTypography.BodyLarge.copy(
                            fontWeight = FontWeight.Medium,
                            color = colors.textPrimary,
                        ),
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = Color.Gray,
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.expense_split_with),
                        style = AppTypography.H3.copy(color = colors.textPrimary),
                    )
                    val allSelected = selectedParticipants.size == activeMembers.size
                    TextButton(
                        onClick = {
                            selectedParticipants = if (allSelected) {
                                emptySet()
                            } else {
                                activeMembers.map { it.uid }.toSet()
                            }
                        },
                    ) {
                        Text(
                            text = stringResource(if (allSelected) R.string.deselect_all else R.string.select_all),
                            style = AppTypography.LabelMedium.copy(color = colorScheme.primary),
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    activeMembers.forEach { m ->
                        val included = m.uid in selectedParticipants
                        FilterChip(
                            selected = included,
                            onClick = {
                                selectedParticipants = if (included) {
                                    selectedParticipants - m.uid
                                } else {
                                    selectedParticipants + m.uid
                                }
                            },
                            label = { Text(displayName(m)) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = stringResource(R.string.expense_split_method),
                    style = AppTypography.H3.copy(color = colors.textPrimary),
                )
                Spacer(modifier = Modifier.height(10.dp))
                val methods = listOf(
                    SplitMethod.EQUAL to R.string.split_equal,
                    SplitMethod.CUSTOM to R.string.split_custom,
                    SplitMethod.PERCENTAGE to R.string.split_percentage,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    methods.forEachIndexed { idx, (method, labelRes) ->
                        SegmentedButton(
                            selected = splitMethod == method,
                            onClick = { splitMethod = method },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = methods.size),
                        ) {
                            Text(text = stringResource(labelRes), maxLines = 1)
                        }
                    }
                }

                if (splitMethod == SplitMethod.CUSTOM || splitMethod == SplitMethod.PERCENTAGE) {
                    Spacer(modifier = Modifier.height(16.dp))
                    DenkCard(padding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            activeMembers.filter { it.uid in selectedParticipants }.forEach { m ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = displayName(m),
                                        modifier = Modifier.weight(1f),
                                        style = AppTypography.BodyMedium.copy(color = colors.textPrimary),
                                    )
                                    if (splitMethod == SplitMethod.CUSTOM) {
                                        OutlinedTextField(
                                            value = customSplitInputs[m.uid].orEmpty(),
                                            onValueChange = {
                                                customSplitInputs[m.uid] = DecimalInputFilter.filter(
                                                    customSplitInputs[m.uid].orEmpty(),
                                                    it,
                                                    currency.minorUnitDigits,
                                                )
                                            },
                                            singleLine = true,
                                            prefix = { Text(currency.symbol) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            textStyle = AppTypography.monetary(fontSize = 15.sp, color = colors.textPrimary).copy(
                                                textAlign = TextAlign.End,
                                            ),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.width(125.dp),
                                        )
                                    } else {
                                        OutlinedTextField(
                                            value = pctInputs[m.uid].orEmpty(),
                                            onValueChange = {
                                                pctInputs[m.uid] = DecimalInputFilter.filter(
                                                    pctInputs[m.uid].orEmpty(),
                                                    it,
                                                    decimalRange = 2,
                                                )
                                            },
                                            singleLine = true,
                                            suffix = { Text("%") },
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Decimal,
                                                imeAction = ImeAction.Done,
                                            ),
                                            keyboardActions = KeyboardActions(
                                                onDone = { dismissKeyboard() },
                                            ),
                                            textStyle = AppTypography.monetary(fontSize = 15.sp, color = colors.textPrimary).copy(
                                                textAlign = TextAlign.End,
                                            ),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.width(105.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // LIVE SUMMARY
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (liveErrorText != null) AppColors.NegativeLight else colors.surfaceSubtle)
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = liveSummaryText,
                    textAlign = TextAlign.Center,
                    style = AppTypography.BodyMedium.copy(
                        color = if (liveErrorText != null) AppColors.Negative else colors.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
                if (liveErrorText != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = liveErrorText,
                        textAlign = TextAlign.Center,
                        style = AppTypography.LabelMedium.copy(
                            color = AppColors.Negative,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            DenkButton(
                label = stringResource(if (initialExpense != null) R.string.common_save else R.string.add_expense),
                isLoading = isSubmitting,
                onClick = if (isSaveDisabled) null else ({ submit() }),
                fullWidth = true,
            )
        }
    }
}
