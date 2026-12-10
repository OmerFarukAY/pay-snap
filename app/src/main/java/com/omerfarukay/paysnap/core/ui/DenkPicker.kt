package com.omerfarukay.paysnap.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.core.theme.AppHaptics
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens

data class DenkPickerItem<T>(
    val value: T,
    val label: String,
    val subtitle: String? = null,
    val badgeText: String? = null,
    val leading: (@Composable () -> Unit)? = null,
    val trailing: (@Composable () -> Unit)? = null,
)

object DenkCurrencyPicker {
    fun buildStringItems(currencyCodes: List<String>? = null): List<DenkPickerItem<String>> {
        val codes = currencyCodes ?: Currency.supportedCurrencies.map { it.code }
        return codes.map { code ->
            val currency = Currency.fromCode(code)
            DenkPickerItem(
                value = currency.code,
                label = "${currency.code} (${currency.symbol})",
                subtitle = currency.name,
                badgeText = currency.symbol,
            )
        }
    }

    fun buildCurrencyItems(): List<DenkPickerItem<Currency>> =
        Currency.supportedCurrencies.map { currency ->
            DenkPickerItem(
                value = currency,
                label = "${currency.code} (${currency.symbol})",
                subtitle = currency.name,
                badgeText = currency.symbol,
            )
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> DenkSelectSheet(
    title: String,
    items: List<DenkPickerItem<T>>,
    selectedValue: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    showSearch: Boolean? = null,
    searchHint: String? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val view = LocalView.current
    val effectiveShowSearch = showSearch ?: (items.size > 7)
    var query by remember { mutableStateOf("") }
    val filteredItems = remember(items, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) items else items.filter { item ->
            item.label.lowercase().contains(q) ||
                item.subtitle?.lowercase()?.contains(q) == true ||
                item.badgeText?.lowercase()?.contains(q) == true
        }
    }
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.75f).dp

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = AppTypography.H2.copy(color = colors.textPrimary),
                    )
                    if (subtitle != null) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = AppTypography.BodySmall.copy(color = colors.textSecondary),
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close_button_tooltip),
                        tint = colors.textTertiary,
                    )
                }
            }

            if (effectiveShowSearch) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                    singleLine = true,
                    textStyle = AppTypography.BodyMedium.copy(color = colors.textPrimary),
                    placeholder = {
                        Text(
                            text = searchHint ?: stringResource(R.string.picker_search_hint),
                            style = AppTypography.BodyMedium.copy(color = colors.textTertiary),
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = colors.textTertiary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Clear,
                                    contentDescription = stringResource(R.string.close_button_tooltip),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    } else null,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceSubtle,
                        unfocusedContainerColor = colors.surfaceSubtle,
                        focusedBorderColor = colorScheme.primary,
                        unfocusedBorderColor = Color.Transparent,
                    ),
                )
            }

            if (filteredItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.picker_no_results),
                        style = AppTypography.BodyMedium.copy(color = colors.textTertiary),
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(filteredItems) { item ->
                        val isSelected = item.value == selectedValue
                        val itemBg = if (isSelected) {
                            colorScheme.primary.copy(alpha = if (colors.isDark) 0.16f else 0.08f)
                        } else {
                            colors.surfaceSubtle.copy(alpha = if (colors.isDark) 0.3f else 0.5f)
                        }
                        val itemBorder = if (isSelected) {
                            colorScheme.primary.copy(alpha = 0.45f)
                        } else {
                            colors.border
                        }

                        Surface(
                            onClick = {
                                AppHaptics.selection(view)
                                onSelect(item.value)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = itemBg,
                            border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, itemBorder),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (item.leading != null) {
                                    item.leading.invoke()
                                    Spacer(modifier = Modifier.width(12.dp))
                                } else if (item.badgeText != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (isSelected) colorScheme.primary
                                                else if (colors.isDark) colors.surfaceSubtle else colors.surface
                                            )
                                            .then(
                                                if (!isSelected) Modifier.border(
                                                    1.dp,
                                                    colors.border,
                                                    RoundedCornerShape(10.dp),
                                                ) else Modifier
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = item.badgeText,
                                            style = TextStyle(
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) colorScheme.onPrimary else colors.textPrimary,
                                            ),
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(14.dp))
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.label,
                                        style = AppTypography.BodyMedium.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) colorScheme.primary else colors.textPrimary,
                                        ),
                                    )
                                    if (item.subtitle != null) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = item.subtitle,
                                            style = AppTypography.BodySmall.copy(
                                                color = colors.textSecondary,
                                            ),
                                        )
                                    }
                                }

                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                } else {
                                    item.trailing?.invoke()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun <T> DenkPickerField(
    title: String,
    selectedValue: T,
    items: List<DenkPickerItem<T>>,
    onChanged: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    searchable: Boolean? = null,
    hintText: String? = null,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val view = LocalView.current
    var showSheet by remember { mutableStateOf(false) }
    val selectedItem = remember(items, selectedValue) {
        items.firstOrNull { it.value == selectedValue }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (label != null) {
            Text(
                text = label,
                style = AppTypography.LabelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                ),
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        Surface(
            onClick = {
                AppHaptics.light(view)
                showSheet = true
            },
            shape = RoundedCornerShape(16.dp),
            color = colorScheme.surfaceContainerHighest,
            border = BorderStroke(1.dp, colors.border),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leading != null) {
                    leading()
                    Spacer(modifier = Modifier.width(12.dp))
                } else if (selectedItem?.badgeText != null) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = selectedItem.badgeText,
                            style = TextStyle(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                }

                Text(
                    text = selectedItem?.label ?: hintText.orEmpty(),
                    modifier = Modifier.weight(1f),
                    style = AppTypography.BodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = if (selectedItem != null) colors.textPrimary else colors.textTertiary,
                    ),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }

    if (showSheet) {
        DenkSelectSheet(
            title = title,
            subtitle = subtitle,
            items = items,
            selectedValue = selectedValue,
            onSelect = { if (it != selectedValue) onChanged(it) },
            onDismiss = { showSheet = false },
            showSearch = searchable,
        )
    }
}

@Composable
fun <T> DenkPickerPill(
    selectedValue: T,
    items: List<DenkPickerItem<T>>,
    onChanged: (T) -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    textStyle: TextStyle? = null,
    isCompact: Boolean = false,
    selectedLabelBuilder: ((DenkPickerItem<T>) -> String)? = null,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val view = LocalView.current
    var showSheet by remember { mutableStateOf(false) }
    val selectedItem = remember(items, selectedValue) {
        items.firstOrNull { it.value == selectedValue }
    }
    val displayText = selectedItem?.let {
        selectedLabelBuilder?.invoke(it) ?: it.label
    } ?: selectedValue.toString()

    val pillShape = RoundedCornerShape(16.dp)
    val pillModifier = modifier
        .clip(pillShape)
        .then(
            if (isCompact) {
                Modifier
                    .background(colorScheme.surfaceContainerHighest)
                    .border(1.dp, colors.border, pillShape)
            } else Modifier
        )
        .clickable {
            AppHaptics.light(view)
            showSheet = true
        }
        .padding(
            horizontal = if (isCompact) 10.dp else 12.dp,
            vertical = if (isCompact) 4.dp else 6.dp,
        )

    Row(
        modifier = pillModifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = displayText,
            style = textStyle ?: AppTypography.LabelMedium.copy(
                fontWeight = FontWeight.Bold,
                color = colorScheme.primary,
            ),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = colorScheme.primary,
            modifier = Modifier.size(if (isCompact) 16.dp else 22.dp),
        )
    }

    if (showSheet) {
        DenkSelectSheet(
            title = title,
            subtitle = subtitle,
            items = items,
            selectedValue = selectedValue,
            onSelect = { if (it != selectedValue) onChanged(it) },
            onDismiss = { showSheet = false },
        )
    }
}
