package com.example.paysnap.ui.split.history

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.paysnap.domain.calculator.*
import com.example.paysnap.domain.history.*
import com.example.paysnap.ui.split.TurkishMoney

/** Describes saved policy metadata. Never invokes a calculator or derives a saved monetary amount. */
internal fun historyPolicyDescription(adjustment: BillAdjustment?, distribution: AdjustmentDistribution, base: AdjustmentBase): String {
    if (adjustment == null) return "Uygulanmadı"
    val amount = when (adjustment) {
        is BillAdjustment.Fixed -> "Sabit: ${TurkishMoney.format(adjustment.amountKurus)}"
        is BillAdjustment.Percentage -> {
            val fraction = (adjustment.basisPoints % 100).toString().padStart(2, '0').trimEnd('0')
            "%${adjustment.basisPoints / 100}" + if (fraction.isEmpty()) "" else ",$fraction"
        }
    }
    val sharing = if (distribution == AdjustmentDistribution.PROPORTIONAL) "Orantılı dağıtım" else "Eşit dağıtım"
    val eligible = if (base == AdjustmentBase.ALL_PRODUCT_LINES) "Tüm ürünler" else "Atanan ürünler"
    return "$amount · $sharing · $eligible"
}

@Composable
internal fun BillHistoryDetailScreen(
    state: BillHistoryDetailState, onBack: () -> Unit, onRetry: () -> Unit, onDeleteConfirmed: (String) -> Unit
) {
    var confirming by rememberSaveable(state.id) { mutableStateOf(false) }
    val record = state.record
    Column(Modifier.fillMaxSize().testTag("history-detail-screen")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.size(48.dp).testTag("history-detail-back"), enabled = !state.isDeleting) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Hesap geçmişine dön")
            }
            Text("Hesap Ayrıntısı", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).padding(vertical = 12.dp).semantics { heading() })
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().testTag("history-detail-list"),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                state.isLoading -> item("loading") {
                    CircularProgressIndicator(Modifier.testTag("history-detail-loading")); Text("Hesap açılıyor…")
                }
                state.loadFailed -> item("error") {
                    Text("Hesap okunamadı. Yeniden deneyebilirsin.", Modifier.testTag("history-detail-error"), color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onRetry, Modifier.heightIn(min = 48.dp).testTag("history-detail-retry")) { Text("Yeniden dene") }
                }
                state.missing -> item("missing") {
                    Text("Kayıt bulunamadı.", Modifier.testTag("history-detail-missing"), style = MaterialTheme.typography.titleMedium)
                    Text("Bu hesap daha önce silinmiş olabilir. Geçmiş listesine dönebilirsin.")
                }
                record != null -> {
                    item("header") {
                        Text(record.title, Modifier.testTag("history-detail-title"), style = MaterialTheme.typography.headlineSmall)
                        Text(if (record.type == BillHistoryType.EQUAL) "Eşit" else "Ürün Bazlı", Modifier.testTag("history-detail-type"))
                        Text(formatHistoryDate(record.createdAtEpochMillis), Modifier.testTag("history-detail-date"))
                        Text("Para birimi: ${record.currency}", Modifier.testTag("history-detail-currency"))
                    }
                    item("totals") {
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SavedAmount("Brüt hesap toplamı", record.totals.grossKurus, "history-detail-gross")
                                SavedAmount("İndirim", record.totals.discountKurus, "history-detail-discount")
                                SavedAmount("Bahşiş", record.totals.tipKurus, "history-detail-tip")
                                HorizontalDivider()
                                SavedAmount("Nihai toplam", record.totals.netKurus, "history-detail-net")
                            }
                        }
                    }
                    item("policies") {
                        Text("İndirim politikası", style = MaterialTheme.typography.titleSmall)
                        Text(historyPolicyDescription(record.discountPolicy.adjustment, record.discountPolicy.distribution, record.discountPolicy.base),
                            Modifier.testTag("history-detail-discount-policy"))
                        Text("Bahşiş politikası", style = MaterialTheme.typography.titleSmall)
                        Text(historyPolicyDescription(record.tipPolicy.adjustment, record.tipPolicy.distribution, record.tipPolicy.base),
                            Modifier.testTag("history-detail-tip-policy"))
                        if (record.tipPolicy.adjustment != null) Text(
                            if (record.tipPolicy.calculationBase == TipCalculationBase.AFTER_DISCOUNT) "Bahşiş matrahı: İndirim sonrası" else "Bahşiş matrahı: İndirim öncesi")
                    }
                    item("people-heading") { Text("Katılımcılar", style = MaterialTheme.typography.titleLarge) }
                    items(record.participants, key = { "person:${it.person.id}" }) { row ->
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text(row.person.displayName, Modifier.testTag("history-detail-person-name-${row.person.id}"), style = MaterialTheme.typography.titleMedium)
                                SavedAmount("Net ödeme", row.amounts.netKurus, "history-detail-person-net-${row.person.id}")
                            }
                        }
                    }
                    if (record.type == BillHistoryType.ITEM_BASED) {
                        item("products-heading") { Text("Ürünler ve paylar", Modifier.testTag("history-detail-products"), style = MaterialTheme.typography.titleLarge) }
                        val names = record.participants.associate { it.person.id to it.person.displayName }
                        items(record.items, key = { "product:${it.id}" }) { product ->
                            OutlinedCard(Modifier.fillMaxWidth().testTag("history-detail-product-${product.id}")) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(product.name, style = MaterialTheme.typography.titleMedium)
                                    Text("${product.quantity} adet", Modifier.testTag("history-detail-item-quantity-${product.id}"))
                                    SavedAmount("Satır toplamı", product.lineTotalKurus, "history-detail-item-total-${product.id}")
                                    Text(when (product.mode) {
                                        HistoryAllocationMode.WHOLE -> "Tek kişiye atandı"
                                        HistoryAllocationMode.SHARED -> "Ortak eşit paylaşım · Kişi başına adet belirtilmedi"
                                        HistoryAllocationMode.QUANTITIES -> "Adet bazlı paylaşım"
                                    })
                                    product.shares.forEach { share ->
                                        Text(requireNotNull(names[share.participantId]))
                                        Text(TurkishMoney.format(share.grossKurus), Modifier.testTag("history-detail-item-share-${product.id}-${share.participantId}"))
                                        share.quantity?.let { Text("$it adet", Modifier.testTag("history-detail-share-quantity-${product.id}-${share.participantId}")) }
                                    }
                                }
                            }
                        }
                    }
                    item("delete") {
                        if (state.deleteFailed) Text("Hesap silinemedi. Yeniden deneyebilirsin.",
                            Modifier.testTag("history-delete-error").semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
                        OutlinedButton({ confirming = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("history-delete"),
                            enabled = !state.isDeleting, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                            Text("Hesabı Sil")
                        }
                    }
                }
            }
        }
    }
    if (confirming && record != null) AlertDialog(
        onDismissRequest = { if (!state.isDeleting) confirming = false },
        title = { Text("Hesap silinsin mi?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("“${record.title}” kalıcı olarak silinecek. Bu işlem geri alınamaz.", Modifier.testTag("history-delete-explanation"))
                if (state.isDeleting) { CircularProgressIndicator(Modifier.testTag("history-deleting")); Text("Siliniyor…") }
                if (state.deleteFailed) Text("Hesap silinemedi. Yeniden deneyebilirsin.", Modifier.testTag("history-delete-dialog-error"), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton({ onDeleteConfirmed(record.id) }, Modifier.heightIn(min = 48.dp).testTag("history-delete-confirm"),
            enabled = !state.isDeleting, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
            Text(if (state.deleteFailed) "Yeniden dene" else "Sil")
        } },
        dismissButton = { TextButton({ confirming = false }, Modifier.heightIn(min = 48.dp).testTag("history-delete-cancel"), enabled = !state.isDeleting) { Text("Vazgeç") } }
    )
}

@Composable
private fun SavedAmount(label: String, amount: Long, tag: String) {
    Text(label, style = MaterialTheme.typography.bodySmall)
    Text(TurkishMoney.format(amount), Modifier.testTag(tag), style = MaterialTheme.typography.titleMedium)
}
