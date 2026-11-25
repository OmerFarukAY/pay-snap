package com.example.paysnap.ui.split.adjustments

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.paysnap.domain.calculator.AdjustedPersonShare
import com.example.paysnap.domain.calculator.FinancialSplitSummary
import com.example.paysnap.ui.split.TurkishMoney
import com.example.paysnap.ui.theme.paySnapColors
import com.example.paysnap.ui.theme.tabularNumbers

/** Reusable B presentation components; no product allocation or money arithmetic in Compose. */
@Composable
fun BillAdjustmentEditor(state: BillAdjustmentUiState, onChange: (BillAdjustmentUiState) -> Unit, enabled: Boolean = true) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedCard(
        modifier = Modifier.fillMaxWidth().testTag("adjustment-editor"),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("İndirim ve bahşiş", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text("TL tutarı gir; boş alan uygulanmaz. Önce indirim, sonra bahşiş eklenir. Tutarlar ürün paylarına orantılı dağıtılır.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(state.discountInput, { onChange(state.copy(discountInput = it)) }, enabled = enabled,
                label = { Text("İndirim tutarı (TL)") }, singleLine = true, isError = state.discountError() != null,
                supportingText = { Text(state.discountError() ?: "İsteğe bağlı · örnek 25,50") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); keyboard?.hide() }),
                modifier = Modifier.fillMaxWidth().testTag("adjustment-discount-input"))
            if (state.discountInput.isNotEmpty()) TextButton(
                { onChange(state.copy(discountInput = "")) },
                enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp).testTag("adjustment-clear-discount")
            ) { Text("İndirimi kaldır") }
            OutlinedTextField(state.tipInput, { onChange(state.copy(tipInput = it)) }, enabled = enabled,
                label = { Text("Bahşiş tutarı (TL)") }, singleLine = true, isError = state.tipError() != null,
                supportingText = { Text(state.tipError() ?: "İsteğe bağlı · örnek 10,00") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); keyboard?.hide() }),
                modifier = Modifier.fillMaxWidth().testTag("adjustment-tip-input"))
            if (state.tipInput.isNotEmpty()) TextButton(
                { onChange(state.copy(tipInput = "")) },
                enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp).testTag("adjustment-clear-tip")
            ) { Text("Bahşişi kaldır") }
        }
    }
}

@Composable
fun FinancialSummaryCard(summary: FinancialSplitSummary) {
    val totals = summary.totals
    val paySnapColors = MaterialTheme.paySnapColors
    ElevatedCard(
        modifier = Modifier.fillMaxWidth().testTag("financial-summary"),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Hesap özeti", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Text(
                "Ürünler ara toplamı: ${TurkishMoney.format(totals.grossKurus)}",
                style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                modifier = Modifier.testTag("financial-gross")
            )
            Text(
                "İndirim: −${TurkishMoney.format(totals.discountKurus)}",
                style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                color = if (totals.discountKurus > 0L) paySnapColors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("financial-discount")
            )
            Text(
                "Bahşiş: +${TurkishMoney.format(totals.tipKurus)}",
                style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("financial-tip")
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text("Nihai hesap", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                TurkishMoney.format(totals.netKurus),
                style = MaterialTheme.typography.headlineMedium.tabularNumbers(),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("financial-net").semantics { liveRegion = LiveRegionMode.Polite }
            )
            Text(
                "Kişi ödemeleri bu toplamla eşleşiyor. Bu hesap geçicidir.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun FinancialPersonDetails(share: AdjustedPersonShare, amountModifier: Modifier = Modifier) {
    val id = share.participant.id
    val paySnapColors = MaterialTheme.paySnapColors
    Text(
        "Ürün payı: ${TurkishMoney.format(share.amounts.grossKurus)}",
        style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
        modifier = Modifier.testTag("financial-person-gross-$id")
    )
    Text(
        "İndirim: −${TurkishMoney.format(share.amounts.discountKurus)}",
        style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
        color = if (share.amounts.discountKurus > 0L) paySnapColors.success else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("financial-person-discount-$id")
    )
    Text(
        "Bahşiş: +${TurkishMoney.format(share.amounts.tipKurus)}",
        style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("financial-person-tip-$id")
    )
    Text("Ödenecek tutar", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        TurkishMoney.format(share.amounts.netKurus),
        style = MaterialTheme.typography.headlineSmall.tabularNumbers(),
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = amountModifier
    )
}
