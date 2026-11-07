package com.example.paysnap.ui.split.adjustments

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.paysnap.domain.calculator.AdjustedPersonShare
import com.example.paysnap.domain.calculator.FinancialSplitSummary
import com.example.paysnap.ui.split.TurkishMoney

/** Reusable B presentation components; no product allocation or money arithmetic in Compose. */
@Composable
fun BillAdjustmentEditor(state: BillAdjustmentUiState, onChange: (BillAdjustmentUiState) -> Unit, enabled: Boolean = true) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedCard(Modifier.fillMaxWidth().testTag("adjustment-editor")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("İndirim ve bahşiş", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text("TL tutarı gir; boş alan uygulanmaz. Önce indirim, sonra bahşiş eklenir. Tutarlar ürün paylarına orantılı dağıtılır.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(state.discountInput, { onChange(state.copy(discountInput = it)) }, enabled = enabled,
                label = { Text("İndirim tutarı (TL)") }, singleLine = true, isError = state.discountError() != null,
                supportingText = { Text(state.discountError() ?: "İsteğe bağlı · örnek 25,50") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); keyboard?.hide() }),
                modifier = Modifier.fillMaxWidth().testTag("adjustment-discount-input"))
            if (state.discountInput.isNotEmpty()) TextButton({ onChange(state.copy(discountInput = "")) },
                enabled = enabled, modifier = Modifier.testTag("adjustment-clear-discount")) { Text("İndirimi kaldır") }
            OutlinedTextField(state.tipInput, { onChange(state.copy(tipInput = it)) }, enabled = enabled,
                label = { Text("Bahşiş tutarı (TL)") }, singleLine = true, isError = state.tipError() != null,
                supportingText = { Text(state.tipError() ?: "İsteğe bağlı · örnek 10,00") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); keyboard?.hide() }),
                modifier = Modifier.fillMaxWidth().testTag("adjustment-tip-input"))
            if (state.tipInput.isNotEmpty()) TextButton({ onChange(state.copy(tipInput = "")) },
                enabled = enabled, modifier = Modifier.testTag("adjustment-clear-tip")) { Text("Bahşişi kaldır") }
        }
    }
}

@Composable
fun FinancialSummaryCard(summary: FinancialSplitSummary) {
    val totals = summary.totals
    ElevatedCard(Modifier.fillMaxWidth().testTag("financial-summary")) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Hesap özeti", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Text("Ürünler ara toplamı: ${TurkishMoney.format(totals.grossKurus)}", Modifier.testTag("financial-gross"))
            Text("İndirim: −${TurkishMoney.format(totals.discountKurus)}", Modifier.testTag("financial-discount"))
            Text("Bahşiş: +${TurkishMoney.format(totals.tipKurus)}", Modifier.testTag("financial-tip"))
            HorizontalDivider()
            Text("Nihai hesap", style = MaterialTheme.typography.labelLarge)
            Text(TurkishMoney.format(totals.netKurus), style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.testTag("financial-net").semantics { liveRegion = LiveRegionMode.Polite })
            Text("Kişi ödemeleri bu toplamla eşleşiyor. Bu hesap geçicidir.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun FinancialPersonDetails(share: AdjustedPersonShare, amountModifier: Modifier = Modifier) {
    val id = share.participant.id
    Text("Ürün payı: ${TurkishMoney.format(share.amounts.grossKurus)}", Modifier.testTag("financial-person-gross-$id"))
    Text("İndirim: −${TurkishMoney.format(share.amounts.discountKurus)}", Modifier.testTag("financial-person-discount-$id"))
    Text("Bahşiş: +${TurkishMoney.format(share.amounts.tipKurus)}", Modifier.testTag("financial-person-tip-$id"))
    Text("Ödenecek tutar", style = MaterialTheme.typography.labelLarge)
    Text(TurkishMoney.format(share.amounts.netKurus), style = MaterialTheme.typography.headlineSmall,
        modifier = amountModifier)
}
