package com.omerfarukay.paysnap.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens

@Composable
fun DenkTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    hintText: String? = null,
    errorText: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: (() -> Unit)? = null,
    obscureText: Boolean = false,
    maxLines: Int = 1,
    singleLine: Boolean = maxLines == 1,
    enabled: Boolean = true,
) {
    val denkColors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme

    Column(modifier = modifier.fillMaxWidth()) {
        if (label != null) {
            Text(
                text = label,
                style = AppTypography.LabelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = denkColors.textPrimary,
                ),
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            singleLine = singleLine,
            maxLines = maxLines,
            textStyle = AppTypography.BodyLarge.copy(color = denkColors.textPrimary),
            placeholder = hintText?.let {
                {
                    Text(
                        text = it,
                        style = AppTypography.BodyMedium.copy(color = denkColors.textTertiary),
                    )
                }
            },
            isError = errorText != null,
            supportingText = errorText?.let {
                {
                    Text(
                        text = it,
                        style = AppTypography.BodySmall.copy(color = colorScheme.error),
                    )
                }
            },
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            visualTransformation = if (obscureText) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboardType,
                imeAction = imeAction,
            ),
            keyboardActions = KeyboardActions(
                onDone = { onImeAction?.invoke() },
                onNext = { onImeAction?.invoke() },
                onSearch = { onImeAction?.invoke() },
                onGo = { onImeAction?.invoke() },
            ),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = denkColors.surface,
                unfocusedContainerColor = denkColors.surface,
                disabledContainerColor = denkColors.surfaceSubtle,
                errorContainerColor = denkColors.surface,
                focusedBorderColor = colorScheme.primary,
                unfocusedBorderColor = denkColors.border,
                errorBorderColor = colorScheme.error,
                cursorColor = colorScheme.primary,
            ),
        )
    }
}
