package com.example.paysnap.ui.split.receipt

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.paysnap.domain.receiptsplit.ReceiptTotalWarning
import com.example.paysnap.ui.split.TurkishMoney
import com.example.paysnap.ui.theme.paySnapColors
import com.example.paysnap.ui.theme.tabularNumbers

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReceiptImportSummary(info: ImportedReceiptInfo, unassignedCount: Int) {
    val paySnapColors = MaterialTheme.paySnapColors
    val detectedLabel = info.detectedTotalKurus?.takeIf { it >= 0 }?.let(TurkishMoney::format)
        ?: "doğrulanamayan kaynak tutarı"
    OutlinedCard(
        modifier = Modifier.fillMaxWidth().testTag("receipt-import-summary"),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Fişten aktarılan hesap", style = MaterialTheme.typography.titleMedium)
            info.merchantName?.takeIf { it.isNotBlank() }?.let { merchant ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Store, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Text(merchant, Modifier.testTag("receipt-import-merchant"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
            }
            Text(
                "Aktarılan toplam: ${TurkishMoney.format(info.totalKurus)}",
                Modifier.testTag("receipt-import-total"),
                style = MaterialTheme.typography.titleLarge.tabularNumbers(),
                color = MaterialTheme.colorScheme.primary
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("${info.itemCount} ürün aktarıldı", Modifier.testTag("receipt-import-count"), style = MaterialTheme.typography.bodySmall)
                Text("Dağıtımı tamamlanmamış ürün: $unassignedCount", Modifier.testTag("receipt-import-unassigned"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("Ürünleri düzenleyebilir, kişilere veya gruba dağıtabilirsin.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (info.restoredDraft) Text("Fiş taslağı geri yüklendi. Güncel kişilerle yeniden hesapla.",
                Modifier.testTag("receipt-import-restored"), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (info.totalWarnings.isNotEmpty() || info.confidenceWarningItemIds.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = paySnapColors.warningContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        info.totalWarnings.forEach { warning ->
                            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = paySnapColors.warning, modifier = Modifier.size(18.dp))
                                Text(when (warning) {
                                    ReceiptTotalWarning.MISSING_DETECTED_TOTAL -> "Kaynak fişte resmi toplam belirlenememişti. Ürünleri kontrol et."
                                    ReceiptTotalWarning.DETECTED_TOTAL_MISMATCH -> "Kaynak fiş toplamı ($detectedLabel) aktarılan ürün toplamıyla eşleşmiyordu. Fark otomatik uygulanmadı."
                                    ReceiptTotalWarning.INCONSISTENT_MATCH_FLAG -> "Kaynak toplam doğrulama bilgileri tutarsızdı. Fişi ve ürünleri kontrol et."
                                }, Modifier.testTag("receipt-warning-${warning.name}"), color = paySnapColors.onWarningContainer,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (info.confidenceWarningItemIds.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = paySnapColors.warning, modifier = Modifier.size(18.dp))
                                Text(
                                    "Kaynak fişte ${info.confidenceWarningItemIds.size} şüpheli ürün vardı. Düzenleme veya silme kaynak uyarısını kendiliğinden kaldırmaz.",
                                    Modifier.testTag("receipt-confidence-summary"), color = paySnapColors.onWarningContainer,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReceiptImportDialogs(session: ReceiptImportSession, onConfirm: () -> Unit, onCancel: () -> Unit, onDismissError: () -> Unit) {
    if (session.error != null) {
        AlertDialog(onDismissRequest = onDismissError,
            title = { Text("Fiş aktarılamadı") },
            text = { Text(session.error, Modifier.verticalScroll(rememberScrollState()).testTag("receipt-import-error")) },
            confirmButton = { TextButton(onDismissError, Modifier.heightIn(min = 48.dp).testTag("receipt-import-error-dismiss")) { Text("Tamam") } })
    } else if (session.pendingId != null) {
        val available = session.pending != null
        val incoming = session.pending?.snapshot?.let { "${it.lineItems.size} ürün · ${TurkishMoney.format(it.totalKurus)}" }.orEmpty()
        AlertDialog(onDismissRequest = onCancel,
            title = { Text(if (available) "Taslak yeni fişle değiştirilsin mi?" else "Fiş yeniden teslim edilmeli") },
            text = { Text(if (available) "$incoming aktarılacak. Mevcut ürün taslağı, atamalar ve ürün hesabının sonucu yeni fişle değişecek. Eşit bölüştürme sekmesi korunur."
                else "Bekleyen fiş verisi geri yüklenemedi. Kaynağından aynı teslim kimliğiyle yeniden gönderilmeli. Mevcut taslak korundu.",
                Modifier.verticalScroll(rememberScrollState()).testTag("receipt-import-confirmation")) },
            confirmButton = { TextButton(onConfirm, Modifier.heightIn(min = 48.dp).testTag("receipt-import-confirm"), enabled = available) { Text("Fişi aktar") } },
            dismissButton = { TextButton(onCancel, Modifier.heightIn(min = 48.dp).testTag("receipt-import-cancel")) { Text("Vazgeç") } })
    }
}
