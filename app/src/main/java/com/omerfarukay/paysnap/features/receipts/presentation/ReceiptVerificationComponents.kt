package com.omerfarukay.paysnap.features.receipts.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.features.receipts.domain.ai.model.AiCorrectionResult
import com.omerfarukay.paysnap.features.receipts.domain.editor.PriceInputValidator
import com.omerfarukay.paysnap.features.receipts.domain.editor.PriceValidationError
import com.omerfarukay.paysnap.features.receipts.domain.editor.ReceiptEditorState
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import com.omerfarukay.paysnap.features.receipts.domain.model.productCount

@Composable
internal fun ReceiptAiRepairButton(
    available: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DenkThemeTokens.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FilledTonalButton(
            onClick = onClick,
            enabled = available,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = colors.aiBg,
                contentColor = colors.aiFg,
            ),
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.receipt_repair_with_ai), style = AppTypography.Button)
        }
        if (!available) {
            Text(
                text = stringResource(R.string.receipt_ai_unavailable),
                style = AppTypography.BodySmall.copy(color = colors.textSecondary),
            )
        }
    }
}

@Composable
fun AiConsentDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        icon = {
            Icon(
                imageVector = Icons.Rounded.CloudUpload,
                contentDescription = null,
                tint = colors.aiFg,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.receipt_ai_consent_title),
                style = AppTypography.H3.copy(color = colors.textPrimary),
            )
        },
        text = {
            Text(
                text = stringResource(R.string.receipt_ai_consent_body),
                style = AppTypography.BodyMedium.copy(color = colors.textSecondary),
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.receipt_ai_consent_accept))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiRepairPreviewSheet(
    currentState: ReceiptEditorState,
    previewResult: AiCorrectionResult,
    onAccept: () -> Unit,
    onReject: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onReject,
        sheetState = sheetState,
        containerColor = colors.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = colors.aiFg,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.receipt_ai_preview_title),
                        style = AppTypography.H3.copy(color = colors.textPrimary),
                    )
                    Text(
                        text = previewResult.merchantName
                            ?: currentState.merchantName
                            ?: stringResource(R.string.receipt_merchant_unnamed),
                        style = AppTypography.BodySmall.copy(color = colors.textSecondary),
                    )
                }
                IconButton(onClick = onReject) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close_button_tooltip),
                        tint = colors.textSecondary,
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = colors.bg,
                border = BorderStroke(1.dp, colors.borderSubtle),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.receipt_ai_current),
                            style = AppTypography.LabelSmall.copy(color = colors.textSecondary),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = currentState.formattedCalculatedTotal,
                            style = AppTypography.monetary(14.sp, FontWeight.Bold, colors.textPrimary),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(44.dp)
                            .background(colors.borderSubtle),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.receipt_ai_proposed),
                            style = AppTypography.LabelSmall.copy(
                                color = colors.aiFg,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = previewResult.formattedCalculatedTotal,
                            style = AppTypography.monetary(14.sp, FontWeight.Bold, colors.aiFg),
                        )
                    }
                }
            }

            if (previewResult.aiDetectedTotalKurus != null && !previewResult.isAiTotalMatched) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = colors.warningBg,
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = colors.warningFg,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                R.string.receipt_mismatch_detail,
                                previewResult.formattedAiDetectedTotal.orEmpty(),
                                previewResult.formattedCalculatedTotal,
                            ),
                            style = AppTypography.BodySmall.copy(color = colors.warningFg),
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.receipt_ai_replaces_items),
                style = AppTypography.BodySmall.copy(color = colors.textSecondary),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.receipt_extracted_items, previewResult.items.productCount),
                style = AppTypography.LabelMedium.copy(color = colors.textSecondary),
            )
            Spacer(Modifier.height(6.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(previewResult.items, key = { it.id }) { item ->
                    val isDiscount = item.totalPriceKurus < 0L
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = colors.bg,
                        border = BorderStroke(1.dp, colors.borderSubtle),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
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
                                            .size(24.dp)
                                            .background(colorScheme.secondaryContainer, CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "${item.quantity}x",
                                            style = AppTypography.LabelSmall.copy(
                                                color = colorScheme.onSecondaryContainer,
                                            ),
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(
                                    text = item.name,
                                    style = AppTypography.BodyMedium.copy(color = colors.textPrimary),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = item.formattedTotalPrice,
                                style = AppTypography.monetary(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDiscount) colors.positiveFg else colors.textPrimary,
                                ),
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = colors.borderSubtle,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onReject,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.common_cancel))
                }
                Button(
                    onClick = onAccept,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.receipt_ai_apply))
                }
            }
        }
    }
}

@Composable
fun AiInsightCard(
    insightNote: String,
    onDismiss: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.aiBg,
        border = BorderStroke(1.dp, colors.aiFg.copy(alpha = 0.25f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = colors.aiFg,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.receipt_ai_insight_title),
                    style = AppTypography.LabelMedium.copy(
                        color = colors.aiFg,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = insightNote,
                    style = AppTypography.BodySmall.copy(color = colors.textPrimary),
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.close_button_tooltip),
                    tint = colors.aiFg,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun EditReceiptItemDialog(
    initialItem: ReceiptItem?,
    onDismissRequest: () -> Unit,
    onSave: (name: String, quantity: Int, priceKurus: Long) -> Unit,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    var name by remember { mutableStateOf(initialItem?.name ?: "") }
    var quantity by remember { mutableIntStateOf(initialItem?.quantity ?: 1) }
    var priceText by remember {
        val initialLira = initialItem?.let { java.math.BigDecimal.valueOf(it.totalPriceKurus, 2).toPlainString() }
        mutableStateOf(initialLira.orEmpty())
    }

    val priceValidation = remember(priceText) { PriceInputValidator.validate(priceText) }
    val isSaveEnabled = name.trim().isNotBlank() && priceValidation.isValid

    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = Modifier.imePadding(),
        containerColor = colors.surface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = stringResource(
                    if (initialItem != null) R.string.receipt_edit_item else R.string.receipt_add_item
                ),
                style = AppTypography.H3.copy(color = colors.textPrimary),
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.receipt_item_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.receipt_item_qty),
                        style = AppTypography.BodyMedium.copy(color = colors.textPrimary),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledIconButton(
                            onClick = { if (quantity > 1) quantity-- },
                            enabled = quantity > 1,
                            modifier = Modifier.size(48.dp),
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = colors.surfaceSubtle,
                            ),
                        ) {
                            Icon(
                                Icons.Rounded.Remove,
                                contentDescription = stringResource(R.string.receipt_item_qty),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .widthIn(min = 44.dp)
                                .heightIn(min = 36.dp)
                                .background(colorScheme.secondaryContainer, RoundedCornerShape(10.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "$quantity",
                                style = AppTypography.monetary(15.sp, FontWeight.Bold, colorScheme.onSecondaryContainer),
                            )
                        }
                        FilledIconButton(
                            onClick = { if (quantity < 99) quantity++ },
                            enabled = quantity < 99,
                            modifier = Modifier.size(48.dp),
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = colors.surfaceSubtle,
                            ),
                        ) {
                            Icon(
                                Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.receipt_item_qty),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it },
                    label = { Text(stringResource(R.string.receipt_item_price)) },
                    placeholder = { Text("140.00") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = !priceValidation.isValid && priceText.isNotBlank(),
                    supportingText = {
                        val err = priceValidation.error
                        if (err != null && priceText.isNotBlank()) {
                            val errRes = when (err) {
                                PriceValidationError.EMPTY -> R.string.price_error_empty
                                PriceValidationError.INVALID_FORMAT -> R.string.price_error_invalid_format
                                PriceValidationError.NEGATIVE_NOT_ALLOWED -> R.string.price_error_negative_not_allowed
                                PriceValidationError.EXCEEDS_MAX -> R.string.price_error_exceeds_max
                            }
                            Text(
                                text = stringResource(errRes),
                                color = colorScheme.error,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val kurus = priceValidation.kurus ?: return@Button
                    onSave(name.trim(), quantity, kurus)
                    onDismissRequest()
                },
                enabled = isSaveEnabled,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.common_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Composable
fun SetDetectedTotalDialog(
    initialTotalKurus: Long?,
    onDismissRequest: () -> Unit,
    onSave: (Long?) -> Unit,
) {
    val colors = DenkThemeTokens.colors
    var totalText by remember {
        val initialLira = initialTotalKurus?.let { java.math.BigDecimal.valueOf(it, 2).toPlainString() }
        mutableStateOf(initialLira.orEmpty())
    }
    val priceValidation = remember(totalText) {
        PriceInputValidator.validate(totalText, allowNegative = false)
    }
    val isSaveEnabled = priceValidation.isValid || totalText.isBlank()

    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = Modifier.imePadding(),
        containerColor = colors.surface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = stringResource(R.string.receipt_set_official_total),
                style = AppTypography.H3.copy(color = colors.textPrimary),
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.receipt_set_total_hint),
                    style = AppTypography.BodyMedium.copy(color = colors.textSecondary),
                )
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.receipt_pilot_total_absence), style = AppTypography.BodySmall)
                OutlinedTextField(
                    value = totalText,
                    onValueChange = { totalText = it },
                    label = { Text(stringResource(R.string.receipt_item_price)) },
                    placeholder = { Text("540.00") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = !priceValidation.isValid && totalText.isNotBlank(),
                    supportingText = {
                        val err = priceValidation.error
                        if (err != null && totalText.isNotBlank()) {
                            val errRes = when (err) {
                                PriceValidationError.EMPTY -> R.string.price_error_empty
                                PriceValidationError.INVALID_FORMAT -> R.string.price_error_invalid_format
                                PriceValidationError.NEGATIVE_NOT_ALLOWED -> R.string.price_error_negative_not_allowed
                                PriceValidationError.EXCEEDS_MAX -> R.string.price_error_exceeds_max
                            }
                            Text(
                                text = stringResource(errRes),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val kurus = if (totalText.isBlank()) null else priceValidation.kurus
                    onSave(kurus)
                    onDismissRequest()
                },
                enabled = isSaveEnabled,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.common_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}
