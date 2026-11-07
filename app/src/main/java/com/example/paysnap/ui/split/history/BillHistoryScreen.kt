package com.example.paysnap.ui.split.history

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paysnap.domain.history.BillHistoryType
import com.example.paysnap.ui.split.TurkishMoney

@Composable
internal fun BillHistoryScreen(
    state: BillHistoryListState, onBack: () -> Unit, onLoadMore: () -> Unit, onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onQueryChange: (String) -> Unit = {}, onOpen: (String) -> Unit = {}, notice: String? = null,
    listState: LazyListState = rememberLazyListState()
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    Column(modifier.fillMaxSize().testTag("history-screen")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.size(48.dp).testTag("history-back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Hesap bölüştürmeye dön")
            }
            Text("Hesap Geçmişi", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).padding(vertical = 12.dp).semantics { heading() })
        }
        OutlinedTextField(state.query, onQueryChange, label = { Text("Geçmişte ara") },
            supportingText = { Text("Başlık veya kayıtlı kişi adı") }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); focus.clearFocus() }),
            trailingIcon = { if (state.query.isNotEmpty()) IconButton({ onQueryChange("") }, Modifier.testTag("history-search-clear")) {
                Icon(Icons.Default.Close, contentDescription = "Aramayı temizle")
            } }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("history-search"))
        LazyColumn(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().testTag("history-list"), state = listState,
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (notice != null) item("notice") { Text(notice, Modifier.testTag("history-notice").semantics { liveRegion = LiveRegionMode.Polite }) }
            if (state.rows.isEmpty() && !state.isLoading && !state.failed) item("empty") {
                Text(if (state.query.isBlank()) "Henüz kaydedilmiş hesap yok." else "Aramana uygun hesap bulunamadı.", style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.testTag("history-empty"))
                Text(if (state.query.isBlank()) "Eşit veya Ürün Bazlı hesabını tamamlayıp Hesabı Kaydet'e bastığında burada görebilirsin."
                    else "Başka bir başlık veya kayıtlı kişi adı dene; aramayı da temizleyebilirsin.",
                    Modifier.padding(top = 8.dp))
            }
            items(state.rows, key = { "record:${it.id}" }) { row ->
                OutlinedCard(onClick = { onOpen(row.id) }, modifier = Modifier.fillMaxWidth().testTag("history-card-${row.id}")) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(row.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("history-title-${row.id}"))
                        Text(if (row.type == BillHistoryType.EQUAL) "Eşit" else "Ürün Bazlı",
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("history-type-${row.id}"))
                        Text(formatHistoryDate(row.createdAtEpochMillis), style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.testTag("history-date-${row.id}"))
                        Text("Nihai toplam", style = MaterialTheme.typography.bodySmall)
                        Text(TurkishMoney.format(row.netKurus), style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.testTag("history-total-${row.id}"))
                        Text("${row.participantCount} katılımcı", style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.testTag("history-count-${row.id}"))
                    }
                }
            }
            if (state.isLoading) item("loading") {
                Column(Modifier.fillMaxWidth().testTag("history-loading"), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Text("Hesaplar yükleniyor…", Modifier.padding(top = 8.dp))
                }
            } else if (state.failed) item("error") {
                Text("Hesap geçmişi okunamadı. Yeniden deneyebilirsin.", color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("history-error").semantics { liveRegion = LiveRegionMode.Polite })
                OutlinedButton(onRetry, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("history-retry")) { Text("Yeniden dene") }
            } else if (state.hasMore) item("more") {
                OutlinedButton(onLoadMore, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("history-more")) { Text("Daha fazla yükle") }
            } else if (state.rows.isNotEmpty()) item("end") {
                Text("Tüm hesaplar gösterildi.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("history-end"))
            }
        }
    }
}
