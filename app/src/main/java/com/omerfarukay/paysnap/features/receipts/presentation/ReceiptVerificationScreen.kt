package com.omerfarukay.paysnap.features.receipts.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.theme.AppHaptics
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.AppLoader
import com.omerfarukay.paysnap.core.ui.DenkButton
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.core.utils.ToastManager
import com.omerfarukay.paysnap.features.receipts.domain.model.ConfirmedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptVerificationScreen(
    sessionId: String,
    initialReceipt: ParsedReceipt,
    imageUriString: String?,
    autoTriggerAi: Boolean = false,
    onBack: () -> Unit,
    onConfirmReceipt: (ConfirmedReceipt, String?) -> Unit,
    viewModel: ReceiptVerificationViewModel = hiltViewModel(),
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val view = LocalView.current

    val rawOcrText = remember(initialReceipt) {
        initialReceipt.rawOcrText?.takeIf { it.isNotBlank() } ?: buildString {
            appendLine(initialReceipt.merchantName.orEmpty())
            initialReceipt.items.forEach { item ->
                appendLine("${item.quantity}x ${item.name} ${item.formattedTotalPrice}")
            }
            if (initialReceipt.detectedTotalKurus != null) {
                appendLine("Total: ${initialReceipt.formattedDetectedTotal}")
            }
        }
    }

    var hasAutoTriggeredAi by rememberSaveable(sessionId) { mutableStateOf(false) }

    LaunchedEffect(sessionId) {
        viewModel.initialize(sessionId, initialReceipt, imageUriString)
        if (autoTriggerAi && !hasAutoTriggeredAi && viewModel.isApiKeyAvailable) {
            hasAutoTriggeredAi = true
            viewModel.requestAiRepair(imageUriString, rawOcrText)
        }
    }

    val aiUnavailableMsg = stringResource(R.string.receipt_ai_unavailable)
    val aiNoChangeMsg = stringResource(R.string.receipt_ai_no_change)
    val aiUnsafeMsg = stringResource(R.string.receipt_ai_unsafe_proposal)
    val aiStaleMsg = stringResource(R.string.receipt_ai_stale_proposal)
    LaunchedEffect(aiUnavailableMsg, aiNoChangeMsg, aiUnsafeMsg, aiStaleMsg) {
        viewModel.aiErrorEvent.collect { err ->
            val displayMessage = when (err) {
                ReceiptVerificationViewModel.AI_UNAVAILABLE_CODE -> aiUnavailableMsg
                ReceiptVerificationViewModel.AI_NO_CHANGE_CODE -> aiNoChangeMsg
                ReceiptVerificationViewModel.AI_UNSAFE_PROPOSAL_CODE -> aiUnsafeMsg
                ReceiptVerificationViewModel.AI_STALE_PROPOSAL_CODE -> aiStaleMsg
                else -> err
            }
            ToastManager.showError(displayMessage)
        }
    }

    val editorState by viewModel.editorState.collectAsStateWithLifecycle()
    val currentImageUri by viewModel.imageUriString.collectAsStateWithLifecycle()
    val isAiLoading by viewModel.isAiLoading.collectAsStateWithLifecycle()
    val aiPreviewResult by viewModel.aiPreviewResult.collectAsStateWithLifecycle()
    val isConsentGranted by viewModel.isConsentGranted.collectAsStateWithLifecycle()
    val showConsentDialog by viewModel.showConsentDialog.collectAsStateWithLifecycle()
    val showAiUndoConfirmation by viewModel.showAiUndoConfirmation.collectAsStateWithLifecycle()

    var editingItem by remember { mutableStateOf<ReceiptItem?>(null) }
    var isAddingNewItem by remember { mutableStateOf(false) }
    var isEditingTotal by remember { mutableStateOf(false) }
    var isEditingMerchant by remember { mutableStateOf(false) }
    var showMismatchDialog by remember { mutableStateOf(false) }
    var showFullScreenImage by remember { mutableStateOf(false) }

    val deletedToastText = stringResource(R.string.common_delete)
    val undoLabel = stringResource(R.string.undo_action)

    Scaffold(
        containerColor = colors.bg,
        topBar = {
            Column {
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
                        Column(
                            modifier = Modifier.clickable { isEditingMerchant = true },
                        ) {
                            Text(
                                text = stringResource(R.string.receipt_verify_title),
                                style = AppTypography.H3.copy(color = colors.textPrimary),
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = editorState.merchantName
                                        ?: stringResource(R.string.receipt_merchant_unnamed),
                                    style = AppTypography.BodySmall.copy(color = colors.textSecondary),
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    tint = colors.textTertiary,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    },
                    actions = {
                        if (isConsentGranted) {
                            IconButton(onClick = { viewModel.revokeConsent() }) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudOff,
                                    contentDescription = null,
                                    tint = colors.textSecondary,
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = colors.surface,
                        navigationIconContentColor = colors.textPrimary,
                    ),
                )
                HorizontalDivider(color = colors.borderSubtle)
            }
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
                    val splitContractError = remember(editorState) {
                        runCatching {
                            com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ConfirmedReceiptSplitAdapter.adapt(
                                viewModel.getConfirmedReceipt()
                            )
                        }.exceptionOrNull()?.message
                    }
                    val canConfirm = editorState.items.any { it.totalPriceKurus > 0L } && splitContractError == null
                    if (splitContractError != null && editorState.items.isNotEmpty()) {
                        Text(
                            text = splitContractError,
                            style = AppTypography.Caption.copy(color = colors.negativeFg),
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    DenkButton(
                        label = stringResource(R.string.receipt_confirm_and_split),
                        fullWidth = true,
                        onClick = if (canConfirm) {
                            {
                                AppHaptics.medium(view)
                                if (!editorState.isTotalMatched && editorState.detectedTotalKurus != null) {
                                    showMismatchDialog = true
                                } else {
                                    onConfirmReceipt(viewModel.getConfirmedReceipt(), currentImageUri)
                                }
                            }
                        } else null,
                        icon = Icons.AutoMirrored.Rounded.ArrowForward,
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Pinned Total Validation Banner
            Surface(
                color = colors.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    TotalValidationBanner(
                        isMatched = editorState.isTotalMatched,
                        detectedTotal = editorState.formattedDetectedTotal,
                        calculatedTotal = editorState.formattedCalculatedTotal,
                        difference = editorState.formattedDifference,
                        onEditTotalClick = { isEditingTotal = true },
                    )
                }
            }
            HorizontalDivider(color = colors.borderSubtle)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Gemini AI Controls
                item(key = "ai_controls") {
                    if (isAiLoading) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = colors.aiBg,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    AppLoader(size = 24.dp, color = colors.aiFg)
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = stringResource(R.string.receipt_ai_repairing),
                                        style = AppTypography.BodyMedium.copy(
                                            color = colors.aiFg,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                    )
                                }
                                TextButton(onClick = { viewModel.cancelAiRepair() }) {
                                    Text(stringResource(R.string.common_cancel))
                                }
                            }
                        }
                    } else if (viewModel.isApiKeyAvailable) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = { viewModel.requestAiRepair(currentImageUri, rawOcrText) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = colors.aiBg,
                                    contentColor = colors.aiFg,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.receipt_repair_with_ai),
                                    style = AppTypography.Button.copy(color = colors.aiFg),
                                )
                            }

                            if (editorState.canUndoAi) {
                                OutlinedButton(
                                    onClick = { viewModel.onUndoAiRequested() },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, colors.border),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.receipt_ai_undo))
                                }
                            }
                        }
                    }
                }

                // AI Spending Insight Note
                val note = editorState.aiInsightNote
                if (!note.isNullOrBlank()) {
                    item(key = "ai_insight") {
                        AiInsightCard(
                            insightNote = note,
                            onDismiss = { viewModel.clearInsightNote() },
                        )
                    }
                }

                // Thumbnail Preview of Receipt Image
                if (!currentImageUri.isNullOrBlank()) {
                    item(key = "image_thumb") {
                        DenkCard(
                            onClick = { showFullScreenImage = true },
                            padding = PaddingValues(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                AsyncImage(
                                    model = currentImageUri,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(10.dp)),
                                    contentScale = ContentScale.Crop,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = editorState.merchantName
                                            ?: stringResource(R.string.receipt_merchant_unnamed),
                                        style = AppTypography.H3.copy(color = colors.textPrimary),
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.receipt_extracted_items,
                                            editorState.items.size,
                                        ),
                                        style = AppTypography.BodySmall.copy(color = colors.textSecondary),
                                    )
                                }
                            }
                        }
                    }
                }

                // Items Header + Add Item button
                item(key = "items_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.receipt_extracted_items, editorState.items.size),
                            style = AppTypography.H3.copy(color = colors.textPrimary),
                        )
                        TextButton(onClick = { isAddingNewItem = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.receipt_add_item))
                        }
                    }
                }

                items(editorState.items, key = { it.id }) { item ->
                    VerificationItemCard(
                        item = item,
                        onEdit = { editingItem = item },
                        onDelete = {
                            viewModel.deleteItem(item.id)
                            ToastManager.showAction(
                                message = "${item.name} ($deletedToastText)",
                                actionLabel = undoLabel,
                                onAction = { viewModel.undoDelete() },
                            )
                        },
                    )
                }
            }
        }
    }

    // Dialogs & Sheets
    if (showConsentDialog) {
        AiConsentDialog(
            onConfirm = { viewModel.grantConsentAndStartRepair(currentImageUri, rawOcrText) },
            onDismiss = { viewModel.declineConsent() },
        )
    }

    val preview = aiPreviewResult
    if (preview != null) {
        AiRepairPreviewSheet(
            currentState = editorState,
            previewResult = preview,
            onAccept = { viewModel.acceptAiPreview() },
            onReject = { viewModel.rejectAiPreview() },
        )
    }

    if (showAiUndoConfirmation) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissUndoAiConfirmation() },
            containerColor = colors.surface,
            title = { Text(stringResource(R.string.receipt_ai_undo)) },
            text = { Text(stringResource(R.string.receipt_ai_undo_confirm_message)) },
            confirmButton = {
                Button(onClick = { viewModel.confirmUndoAi() }) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissUndoAiConfirmation() }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (editingItem != null) {
        val target = editingItem!!
        EditReceiptItemDialog(
            initialItem = target,
            onDismissRequest = { editingItem = null },
            onSave = { name, qty, kurus ->
                viewModel.updateItem(
                    target.copy(
                        name = name,
                        quantity = qty,
                        totalPriceKurus = kurus,
                        confidenceWarning = false,
                    )
                )
            },
        )
    }

    if (isAddingNewItem) {
        EditReceiptItemDialog(
            initialItem = null,
            onDismissRequest = { isAddingNewItem = false },
            onSave = { name, qty, kurus ->
                viewModel.addItem(name, qty, kurus)
            },
        )
    }

    if (isEditingTotal) {
        SetDetectedTotalDialog(
            initialTotalKurus = editorState.detectedTotalKurus,
            onDismissRequest = { isEditingTotal = false },
            onSave = { kurus -> viewModel.setDetectedTotal(kurus) },
        )
    }

    if (isEditingMerchant) {
        var merchantInput by remember(editorState.merchantName) {
            mutableStateOf(editorState.merchantName.orEmpty())
        }
        AlertDialog(
            onDismissRequest = { isEditingMerchant = false },
            containerColor = colors.surface,
            title = { Text(stringResource(R.string.expense_title)) },
            text = {
                OutlinedTextField(
                    value = merchantInput,
                    onValueChange = { merchantInput = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.setMerchantName(merchantInput.trim().takeIf { it.isNotEmpty() })
                        isEditingMerchant = false
                    },
                ) {
                    Text(stringResource(R.string.common_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { isEditingMerchant = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (showMismatchDialog) {
        AlertDialog(
            onDismissRequest = { showMismatchDialog = false },
            containerColor = colors.surface,
            title = { Text(stringResource(R.string.receipt_mismatch_confirm_title)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.receipt_mismatch_confirm_body,
                        editorState.formattedCalculatedTotal,
                        editorState.formattedDetectedTotal ?: stringResource(R.string.receipt_unknown_value),
                    ),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showMismatchDialog = false
                        onConfirmReceipt(viewModel.getConfirmedReceipt(), currentImageUri)
                    },
                ) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showMismatchDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (showFullScreenImage && !currentImageUri.isNullOrBlank()) {
        Dialog(
            onDismissRequest = { showFullScreenImage = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f))
                    .clickable { showFullScreenImage = false },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = currentImageUri,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentScale = ContentScale.Fit,
                )
                IconButton(
                    onClick = { showFullScreenImage = false },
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

@Composable
private fun TotalValidationBanner(
    isMatched: Boolean,
    detectedTotal: String?,
    calculatedTotal: String,
    difference: String?,
    onEditTotalClick: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val bg = when {
        isMatched -> colors.positiveBg
        detectedTotal == null -> colors.surfaceSubtle
        else -> colors.warningBg
    }
    val fg = when {
        isMatched -> colors.positiveFg
        detectedTotal == null -> colors.textSecondary
        else -> colors.warningFg
    }
    val icon = if (isMatched) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEditTotalClick),
        shape = RoundedCornerShape(14.dp),
        color = bg,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = when {
                            isMatched -> stringResource(R.string.receipt_total_matched)
                            detectedTotal == null -> stringResource(R.string.receipt_total_missing)
                            else -> stringResource(R.string.receipt_total_mismatch)
                        },
                        style = AppTypography.LabelMedium.copy(color = fg, fontWeight = FontWeight.Bold),
                    )
                    Text(
                        text = if (isMatched) {
                            stringResource(R.string.receipt_official_total, calculatedTotal)
                        } else {
                            val diffSuffix = if (!difference.isNullOrBlank()) " ($difference)" else ""
                            stringResource(
                                R.string.receipt_mismatch_detail,
                                detectedTotal ?: stringResource(R.string.receipt_unknown_value),
                                calculatedTotal,
                            ) + diffSuffix
                        },
                        style = AppTypography.BodySmall.copy(color = fg),
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = stringResource(R.string.receipt_set_official_total),
                tint = fg,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun VerificationItemCard(
    item: ReceiptItem,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val isDiscount = item.totalPriceKurus < 0L

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit),
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.confidenceWarning) colors.warningFg.copy(alpha = 0.7f) else colors.borderSubtle,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                if (item.quantity > 1) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(colorScheme.secondaryContainer, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${item.quantity}x",
                            style = AppTypography.LabelSmall.copy(
                                color = colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.name,
                        style = AppTypography.BodyMedium.copy(
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                    if (isDiscount) {
                        Text(
                            text = stringResource(R.string.receipt_item_discount),
                            style = AppTypography.LabelSmall.copy(color = colors.positiveFg),
                        )
                    }
                    if (item.confidenceWarning) {
                        Text(
                            text = stringResource(R.string.receipt_item_check),
                            style = AppTypography.LabelSmall.copy(color = colors.warningFg),
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.formattedTotalPrice,
                    style = AppTypography.monetary(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDiscount) colors.positiveFg else colors.textPrimary,
                    ),
                )
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.common_delete),
                        tint = colors.textTertiary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
