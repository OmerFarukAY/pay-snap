package com.example.paysnap.ui.split.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paysnap.domain.history.BillHistoryType
import com.example.paysnap.ui.split.TurkishMoney
import com.example.paysnap.ui.theme.paySnapColors
import com.example.paysnap.ui.theme.tabularNumbers

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BillHistoryScreen(
    state: BillHistoryListState, onBack: () -> Unit, onLoadMore: () -> Unit, onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onQueryChange: (String) -> Unit = {}, onOpen: (String) -> Unit = {}, notice: String? = null,
    listState: LazyListState = rememberLazyListState()
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val paySnapColors = MaterialTheme.paySnapColors
    Column(modifier.fillMaxSize().testTag("history-screen")) {
        TopAppBar(
            title = {
                Text(
                    "Hesap Geçmişi",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() }
                )
            },
            navigationIcon = {
                IconButton(onBack, Modifier.size(48.dp).testTag("history-back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Hesap bölüştürmeye dön")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        OutlinedTextField(
            state.query, onQueryChange, label = { Text("Geçmişte ara") },
            supportingText = { Text("Başlık veya kayıtlı kişi adı") }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); focus.clearFocus() }),
            trailingIcon = {
                if (state.query.isNotEmpty()) IconButton(
                    { onQueryChange("") },
                    Modifier.size(48.dp).testTag("history-search-clear")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Aramayı temizle")
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).testTag("history-search")
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().testTag("history-list"), state = listState,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (notice != null) item("notice") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = paySnapColors.successContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        notice,
                        color = paySnapColors.onSuccessContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp).testTag("history-notice").semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
            if (state.rows.isEmpty() && !state.isLoading && !state.failed) item("empty") {
                Text(if (state.query.isBlank()) "Henüz kaydedilmiş hesap yok." else "Aramana uygun hesap bulunamadı.", style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.testTag("history-empty"))
                Text(if (state.query.isBlank()) "Eşit veya Ürün Bazlı hesabını tamamlayıp Hesabı Kaydet'e bastığında burada görebilirsin."
                    else "Başka bir başlık veya kayıtlı kişi adı dene; aramayı da temizleyebilirsin.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp))
            }
            items(state.rows, key = { "record:${it.id}" }) { row ->
                OutlinedCard(
                    onClick = { onOpen(row.id) },
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().testTag("history-card-${row.id}")
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                row.title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).testTag("history-title-${row.id}")
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    if (row.type == BillHistoryType.EQUAL) "Eşit" else "Ürün Bazlı",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).testTag("history-type-${row.id}")
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    formatHistoryDate(row.createdAtEpochMillis),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("history-date-${row.id}")
                                )
                                Text(
                                    "${row.participantCount} katılımcı",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("history-count-${row.id}")
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                TurkishMoney.format(row.netKurus),
                                style = MaterialTheme.typography.titleLarge.tabularNumbers(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("history-total-${row.id}")
                            )
                        }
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
                Text("Tüm hesaplar gösterildi.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("history-end"))
            }
        }
    }
}
