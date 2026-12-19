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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.DisposableEffect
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
import com.omerfarukay.paysnap.BuildConfig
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
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptPreviewField
import com.omerfarukay.paysnap.features.receipts.domain.model.productCount
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptHandoffPolicy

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

    DisposableEffect(viewModel, sessionId) {
        onDispose {
            viewModel.cancelAiRepair()
            viewModel.rejectAiPreview()
            viewModel.declineConsent()
        }
    }

    var hasAutoTriggeredAi by rememberSaveable(sessionId) { mutableStateOf(false) }

    LaunchedEffect(sessionId) {
        viewModel.initialize(sessionId, initialReceipt, imageUriString)
        if (autoTriggerAi && !hasAutoTriggeredAi && viewModel.isApiKeyAvailable) {
            hasAutoTriggeredAi = true
            viewModel.requestAiRepair()
        }
    }

    val aiFeedback by viewModel.aiFeedback.collectAsStateWithLifecycle()
    val aiFeedbackText = aiFeedback?.let { stringResource(it) }
    LaunchedEffect(aiFeedbackText) {
        if (aiFeedbackText != null) {
            ToastManager.showInfo(aiFeedbackText)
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
    var showReviewDialog by remember(sessionId) { mutableStateOf(false) }
    val requiresManualReview = initialReceipt.requiresOcrReview ||
        editorState.items.any { it.confidenceWarning }
    val hasMismatchedTotal = editorState.detectedTotalKurus != null && !editorState.isTotalMatched
    var showFullScreenImage by remember { mutableStateOf(false) }
    var showPreviewSummary by remember(sessionId) { mutableStateOf(false) }
    val reviewedRows by viewModel.previewReviewedRows.collectAsStateWithLifecycle()
    val summaryReviewed by viewModel.previewSummaryReviewed.collectAsStateWithLifecycle()
    val previewReview = initialReceipt.previewReview
    val previewPending = previewReview?.pendingRows(editorState.items, reviewedRows).orEmpty()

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
                        if (isConsentGranted && viewModel.isApiKeyAvailable) {
                            IconButton(onClick = { viewModel.revokeConsent() }) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudOff,
                                    contentDescription = stringResource(R.string.receipt_ai_revoke_consent),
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
                    val validNet = remember(editorState) {
                        ReceiptHandoffPolicy.hasValidNet(viewModel.getConfirmedReceipt())
                    }
                    val previewCleared = previewReview?.canConfirm(
                        editorState.items, editorState.detectedTotalKurus, reviewedRows, summaryReviewed,
                    ) ?: true
                    val canConfirm = validNet && previewCleared
                    if (!validNet && editorState.items.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                if (hasMismatchedTotal) R.string.receipt_pilot_total_block
                                else R.string.receipt_pilot_invalid_receipt,
                            ),
                            style = AppTypography.Caption.copy(color = colors.negativeFg),
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    DenkButton(
                        label = stringResource(R.string.receipt_confirm_and_split),
                        labelMaxLines = 2,
                        fullWidth = true,
                        onClick = if (canConfirm) {
                            {
                                AppHaptics.medium(view)
                                if (requiresManualReview || editorState.detectedTotalKurus == null) {
                                    showReviewDialog = true
                                } else {
                                    viewModel.confirmedForHandoff()?.let { onConfirmReceipt(it, currentImageUri) }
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TotalValidationBanner(
                        isMatched = editorState.isTotalMatched,
                        requiresReview = requiresManualReview,
                        detectedTotal = editorState.formattedDetectedTotal,
                        calculatedTotal = editorState.formattedCalculatedTotal,
                        difference = editorState.formattedDifference,
                        onEditTotalClick = { isEditingTotal = true },
                    )
                    if (requiresManualReview) {
                        Text(
                            text = stringResource(R.string.receipt_ocr_review_needed),
                            style = AppTypography.BodySmall.copy(color = colors.warningFg),
                        )
                    }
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
                if (previewReview != null) {
                    item(key = "receipt_preview_review") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                stringResource(R.string.receipt_preview_instruction),
                                style = AppTypography.BodySmall.copy(color = colors.warningFg),
                            )
                            TextButton(onClick = { showPreviewSummary = true }) {
                                Text(stringResource(R.string.receipt_preview_summary))
                            }
                            TextButton(onClick = onBack) {
                                Text(stringResource(R.string.receipt_take_photo))
                            }
                        }
                    }
                }

                // Gemini AI Controls
                if (!BuildConfig.DENK_PERSONAL_PILOT) item(key = "ai_controls") {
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
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ReceiptAiRepairButton(
                                available = viewModel.isApiKeyAvailable,
                                onClick = viewModel::requestAiRepair,
                                modifier = Modifier.weight(1f),
                            )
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

                if (viewModel.isApiKeyAvailable) {
                    aiFeedbackText?.let { feedbackText ->
                        item(key = "ai_feedback") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = colors.warningBg,
                                border = BorderStroke(1.dp, colors.warningFg.copy(alpha = 0.35f)),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = colors.warningFg,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = feedbackText,
                                        style = AppTypography.BodySmall.copy(color = colors.warningFg),
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        onClick = { viewModel.clearAiFeedback() },
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.close_button_tooltip),
                                            tint = colors.warningFg,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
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
                                            editorState.items.productCount,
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
                            text = editorState.items.productCount.let { count ->
                                if (count == 0) stringResource(R.string.receipt_no_products)
                                else stringResource(R.string.receipt_extracted_items, count)
                            },
                            modifier = Modifier.weight(1f),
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
                        alternatePrice = previewReview?.alternativePrices?.get(item.id)?.minorUnits
                            ?.takeIf { item.id in previewPending },
                        reviewFields = if (item.id in previewPending) {
                            previewReview?.rowFields?.get(item.id) ?: setOf(ReceiptPreviewField.PRICE)
                        } else {
                            emptySet()
                        },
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

    if (showPreviewSummary && previewReview != null) {
        AlertDialog(
            onDismissRequest = { showPreviewSummary = false },
            title = { Text(stringResource(R.string.receipt_preview_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (field in previewReview.summaryFields + ReceiptPreviewField.TOTAL) {
                        Text(stringResource(field.message))
                    }
                    Text(stringResource(
                        R.string.receipt_mismatch_detail,
                        editorState.formattedDetectedTotal ?: stringResource(R.string.receipt_unknown_value),
                        editorState.formattedCalculatedTotal,
                    ))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.markPreviewSummaryReviewed()
                    showPreviewSummary = false
                }) { Text(stringResource(R.string.receipt_preview_summary_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showPreviewSummary = false }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }

    // Dialogs & Sheets
    if (showConsentDialog) {
        AiConsentDialog(
            onConfirm = viewModel::grantConsentAndStartRepair,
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

    if (showReviewDialog) {
        AlertDialog(
            onDismissRequest = { showReviewDialog = false },
            containerColor = colors.surface,
            title = { Text(stringResource(R.string.receipt_ocr_confirm_title)) },
            text = {
                Text(stringResource(
                    if (editorState.detectedTotalKurus == null) R.string.receipt_pilot_missing_total_confirmation
                    else R.string.receipt_ocr_confirm_body,
                ))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showReviewDialog = false
                        viewModel.confirmedForHandoff()?.let { onConfirmReceipt(it, currentImageUri) }
                    },
                ) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showReviewDialog = false }) {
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
    requiresReview: Boolean,
    detectedTotal: String?,
    calculatedTotal: String,
    difference: String?,
    onEditTotalClick: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val bg = when {
        requiresReview -> colors.warningBg
        isMatched -> colors.positiveBg
        detectedTotal == null -> colors.surfaceSubtle
        else -> colors.warningBg
    }
    val fg = when {
        requiresReview -> colors.warningFg
        isMatched -> colors.positiveFg
        detectedTotal == null -> colors.textSecondary
        else -> colors.warningFg
    }
    val icon = if (isMatched && !requiresReview) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber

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
                            detectedTotal == null -> stringResource(R.string.receipt_total_missing)
                            requiresReview -> stringResource(R.string.receipt_ocr_confirm_title)
                            isMatched -> stringResource(R.string.receipt_total_matched)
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
    reviewFields: Set<ReceiptPreviewField>,
    alternatePrice: Long?,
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
                    for (field in reviewFields) {
                        Text(
                            text = stringResource(field.message),
                            style = AppTypography.LabelSmall.copy(color = colors.warningFg),
                        )
                    }
                    if (alternatePrice != null) {
                        Text(
                            text = stringResource(R.string.receipt_preview_alternate_price, ReceiptItem.formatKurus(alternatePrice)),
                            style = AppTypography.LabelSmall.copy(color = colors.warningFg),
                        )
                    }
                    if (item.confidenceWarning && reviewFields.isEmpty()) {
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
