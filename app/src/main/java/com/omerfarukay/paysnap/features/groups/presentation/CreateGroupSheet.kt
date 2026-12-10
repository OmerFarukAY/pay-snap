package com.omerfarukay.paysnap.features.groups.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.errors.localizedErrorMessage
import com.omerfarukay.paysnap.core.theme.AppHaptics
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.DenkButton
import com.omerfarukay.paysnap.core.ui.DenkCurrencyPicker
import com.omerfarukay.paysnap.core.ui.DenkPickerField
import com.omerfarukay.paysnap.core.ui.DenkTextField
import com.omerfarukay.paysnap.features.auth.domain.UserProfile
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateGroupSheet(
    currentUser: UserProfile,
    onCreateGroup: suspend (name: String, defaultCurrency: String, creator: UserProfile) -> GroupModel,
    onCreated: (GroupModel) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var nameText by remember { mutableStateOf("") }
    var selectedCurrency by remember(currentUser.preferredCurrency) {
        mutableStateOf(currentUser.preferredCurrency.ifBlank { "TRY" })
    }
    var errorText by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    val nameLengthError = stringResource(R.string.error_group_name_length)
    val currencyItems = remember { DenkCurrencyPicker.buildStringItems() }

    fun submit() {
        if (isLoading) return
        val trimmed = nameText.trim()
        if (trimmed.isEmpty() || trimmed.length > 60) {
            errorText = nameLengthError
            return
        }
        isLoading = true
        errorText = null
        scope.launch {
            try {
                val created = onCreateGroup(trimmed, selectedCurrency, currentUser)
                AppHaptics.medium(view)
                onCreated(created)
                onDismiss()
            } catch (e: Throwable) {
                errorText = context.localizedErrorMessage(e)
            } finally {
                isLoading = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.create_group),
                    style = AppTypography.H2.copy(color = colors.textPrimary),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close_button_tooltip),
                        tint = colors.textPrimary.copy(alpha = 0.6f),
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            DenkTextField(
                value = nameText,
                onValueChange = {
                    nameText = it
                    if (errorText != null) errorText = null
                },
                label = stringResource(R.string.group_name_label),
                hintText = stringResource(R.string.group_name_hint),
                errorText = errorText,
                imeAction = ImeAction.Done,
                onImeAction = { submit() },
            )
            Spacer(modifier = Modifier.height(16.dp))

            DenkPickerField(
                label = stringResource(R.string.group_currency_label),
                title = stringResource(R.string.change_currency),
                selectedValue = selectedCurrency,
                items = currencyItems,
                leading = {
                    Icon(
                        imageVector = Icons.Rounded.Payments,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onChanged = { selectedCurrency = it },
            )
            Spacer(modifier = Modifier.height(20.dp))

            DenkButton(
                label = stringResource(R.string.common_save),
                isLoading = isLoading,
                onClick = { submit() },
                fullWidth = true,
            )
        }
    }
}
