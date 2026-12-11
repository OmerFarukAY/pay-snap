package com.omerfarukay.paysnap.features.expenses.presentation

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.core.ui.DenkLoadingView
import com.omerfarukay.paysnap.core.utils.ToastManager
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.omerfarukay.paysnap.features.receipts.data.local.ArchivedReceiptRecord
import java.io.File
import kotlinx.coroutines.launch
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseDetailScreen(
    expense: ExpenseModel,
    group: GroupModel,
    members: List<GroupMember>,
    archivedReceipt: ArchivedReceiptRecord? = null,
    onEdit: () -> Unit,
    onDelete: suspend () -> Unit,
    onBack: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val currency = remember(expense.currency) { Currency.fromCode(expense.currency) }
    val category = expense.category
    val currentLocale = Locale.getDefault()
    val dateFormatted = remember(expense.date, currentLocale) {
        DateFormat.getDateInstance(DateFormat.FULL, currentLocale).format(expense.date)
    }

    var isDeleting by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showReceiptPhotoDialog by remember { mutableStateOf(false) }
    val receiptPhotoExists by produceState(initialValue = false, archivedReceipt?.imagePath) {
        val path = archivedReceipt?.imagePath
        value = if (path.isNullOrBlank()) {
            false
        } else {
            withContext(Dispatchers.IO) { File(path).exists() }
        }
    }

    val deletedUserLabel = stringResource(R.string.deleted_user_label)
    val guestLabel = stringResource(R.string.guest_label)
    val archivedGuestLabel = stringResource(R.string.guest_archived)
    val leftSuffix = " ${stringResource(R.string.member_left_suffix).trim()}"

    fun resolveMemberName(uid: String): Pair<String, Boolean> {
        val m = members.firstOrNull { it.uid == uid }
        val isLeft = m == null || m.hasLeft
        val raw = m?.displayName ?: "Member"
        val base = if (raw == "Deleted User") deletedUserLabel else raw
        val label = when {
            m?.isGuest == true -> "${m.displayName} · ${if (m.hasLeft) archivedGuestLabel else guestLabel}"
            isLeft -> "$base$leftSuffix"
            else -> base
        }
        return label to isLeft
    }

    Scaffold(
        containerColor = colors.bg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.expense_detail_title),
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
                actions = {
                    IconButton(
                        enabled = !isDeleting,
                        onClick = onEdit,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = stringResource(R.string.common_edit),
                        )
                    }
                    IconButton(
                        enabled = !isDeleting,
                        onClick = { showDeleteDialog = true },
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = stringResource(R.string.common_delete),
                            tint = AppColors.Negative,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
            )
        },
    ) { innerPadding ->
        if (isDeleting) {
            DenkLoadingView(modifier = Modifier.padding(innerPadding))
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                // Hero Card
                DenkCard(
                    padding = PaddingValues(24.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(category.color.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = category.icon,
                                contentDescription = null,
                                tint = category.color,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(category.labelRes),
                            style = AppTypography.Caption.copy(
                                color = category.color,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.5.sp,
                            ),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = expense.title,
                            style = AppTypography.H2.copy(color = colors.textPrimary),
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = currency.formatMinor(expense.totalMinor),
                            style = AppTypography.monetary(
                                fontSize = 34.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary,
                            ),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = dateFormatted,
                            style = AppTypography.BodySmall.copy(
                                color = colors.textPrimary.copy(alpha = 0.5f),
                            ),
                        )
                    }
                }

                // Optional Notes
                if (!expense.notes.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    DenkCard(
                        padding = PaddingValues(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.StickyNote2,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.expense_notes),
                                    style = AppTypography.Caption.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary,
                                    ),
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = expense.notes,
                                    style = AppTypography.BodyMedium.copy(color = colors.textPrimary),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Paid By Breakdown
                Text(
                    text = stringResource(R.string.paid_by),
                    style = AppTypography.H3.copy(color = colors.textPrimary),
                )
                Spacer(modifier = Modifier.height(12.dp))
                DenkCard(
                    padding = PaddingValues(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        expense.payers.forEach { (uid, amt) ->
                            val (name, isLeft) = resolveMemberName(uid)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = name,
                                    style = AppTypography.BodyMedium.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = colors.textPrimary.copy(alpha = if (isLeft) 0.45f else 1f),
                                    ),
                                )
                                Text(
                                    text = currency.formatMinor(amt),
                                    style = AppTypography.monetary(
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary.copy(alpha = if (isLeft) 0.45f else 1f),
                                    ),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Split Breakdown
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.split_between),
                        style = AppTypography.H3.copy(color = colors.textPrimary),
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colorScheme.surfaceContainerHighest)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        val methodRes = when (expense.splitMethod) {
                            SplitMethod.EQUAL -> R.string.split_equal
                            SplitMethod.CUSTOM -> R.string.split_custom
                            SplitMethod.PERCENTAGE -> R.string.split_percentage
                        }
                        Text(
                            text = stringResource(methodRes),
                            style = AppTypography.Caption.copy(
                                fontWeight = FontWeight.Medium,
                                color = colors.textPrimary,
                            ),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                DenkCard(
                    padding = PaddingValues(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        expense.splits.forEach { (uid, amt) ->
                            val (name, isLeft) = resolveMemberName(uid)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = name,
                                    style = AppTypography.BodyMedium.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = colors.textPrimary.copy(alpha = if (isLeft) 0.45f else 1f),
                                    ),
                                )
                                Text(
                                    text = currency.formatMinor(amt),
                                    style = AppTypography.monetary(
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary.copy(alpha = if (isLeft) 0.45f else 1f),
                                    ),
                                )
                            }
                        }
                    }
                }

                // Room-Archived Receipt Items Breakdown (when expense came from OCR Receipt Scanner)
                if (archivedReceipt != null) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.receipt_detail_section),
                                style = AppTypography.H3.copy(color = colors.textPrimary),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    DenkCard(
                        padding = PaddingValues(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val imageFile = remember(archivedReceipt.imagePath) {
                                archivedReceipt.imagePath?.let { File(it) }?.takeIf { it.exists() }
                            }
                            if (imageFile != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { showReceiptPhotoDialog = true }
                                        .background(colors.surfaceSubtle)
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    AsyncImage(
                                        model = imageFile,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(8.dp)),
                                        contentScale = ContentScale.Crop,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = archivedReceipt.merchantName ?: expense.title,
                                            style = AppTypography.BodyMedium.copy(
                                                color = colors.textPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Rounded.Storage,
                                                contentDescription = null,
                                                tint = colors.textTertiary,
                                                modifier = Modifier.size(12.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = stringResource(R.string.receipt_detail_saved_locally),
                                                style = AppTypography.LabelSmall.copy(color = colors.textSecondary),
                                            )
                                        }
                                    }
                                }
                            }

                            archivedReceipt.items.forEach { item ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        val qtyPrefix = if (item.quantity > 1) "${item.quantity}x " else ""
                                        Text(
                                            text = "$qtyPrefix${item.name}",
                                            style = AppTypography.BodyMedium.copy(
                                                color = colors.textPrimary,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                        )
                                        if (item.assignedMemberNames.isNotEmpty()) {
                                            Text(
                                                text = stringResource(
                                                    R.string.receipt_detail_shared_by,
                                                    item.assignedMemberNames.joinToString(", "),
                                                ),
                                                style = AppTypography.BodySmall.copy(color = colors.textSecondary),
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = currency.formatMinor(item.totalMinor),
                                        style = AppTypography.monetary(
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary,
                                        ),
                                    )
                                }
                            }

                            if (archivedReceipt.discountMinor > 0L) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = archivedReceipt.discountLabel
                                            ?: stringResource(R.string.receipt_item_discount),
                                        style = AppTypography.BodySmall.copy(color = colors.positiveFg),
                                    )
                                    Text(
                                        text = "-${currency.formatMinor(archivedReceipt.discountMinor)}",
                                        style = AppTypography.monetary(14.sp, FontWeight.SemiBold, colors.positiveFg),
                                    )
                                }
                            }

                            if (archivedReceipt.adjustmentMinor > 0L) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = archivedReceipt.adjustmentLabel
                                            ?: stringResource(R.string.receipt_split_adjustments),
                                        style = AppTypography.BodySmall.copy(color = colors.textSecondary),
                                    )
                                    Text(
                                        text = "+${currency.formatMinor(archivedReceipt.adjustmentMinor)}",
                                        style = AppTypography.monetary(14.sp, FontWeight.SemiBold, colors.textPrimary),
                                    )
                                }
                            }

                            if (!archivedReceipt.aiInsightNote.isNullOrBlank()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.aiBg)
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = colors.aiFg,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = archivedReceipt.aiInsightNote,
                                        style = AppTypography.BodySmall.copy(color = colors.textPrimary),
                                    )
                                }
                            }
                        }
                    }

                    if (showReceiptPhotoDialog && archivedReceipt.imagePath != null && receiptPhotoExists) {
                        val photoFile = File(archivedReceipt.imagePath)
                        if (true) {
                            Dialog(
                                onDismissRequest = { showReceiptPhotoDialog = false },
                                properties = DialogProperties(usePlatformDefaultWidth = false),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.92f))
                                        .clickable { showReceiptPhotoDialog = false },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AsyncImage(
                                        model = photoFile,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(16.dp),
                                        contentScale = ContentScale.Fit,
                                    )
                                    IconButton(
                                        onClick = { showReceiptPhotoDialog = false },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(20.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.close_button_tooltip),
                                            tint = Color.White,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.delete_expense_confirm_title), style = AppTypography.H3) },
            text = { Text(stringResource(R.string.delete_expense_confirm_message), style = AppTypography.BodyMedium) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        AppHaptics.heavy(view)
                        scope.launch {
                            isDeleting = true
                            try {
                                onDelete()
                                onBack()
                            } catch (e: Throwable) {
                                isDeleting = false
                                ToastManager.showError(context.localizedErrorMessage(e))
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AppColors.Negative),
                ) {
                    Text(stringResource(R.string.common_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}
