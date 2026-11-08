package com.example.paysnap.ui.split.items

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.paysnap.domain.calculator.SplitLineItem
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.ui.people.integration.PeopleGroupsCoordinator
import com.example.paysnap.ui.split.TurkishMoney
import com.example.paysnap.ui.split.history.BillHistorySaveAction
import com.example.paysnap.ui.split.history.BillHistorySaveRequest
import com.example.paysnap.ui.split.history.BillHistorySaver
import com.example.paysnap.ui.split.adjustments.BillAdjustmentEditor
import com.example.paysnap.ui.split.adjustments.FinancialPersonDetails
import com.example.paysnap.ui.split.adjustments.FinancialSummaryCard
import com.example.paysnap.ui.split.receipt.ReceiptImportSummary

/** Only saveDraft tokens enter saved state; calculated products/financial results stay in RAM. */
@Composable
internal fun rememberItemSplitUiState(): MutableState<ItemSplitUiState> {
    val saver = remember { listSaver<ItemSplitUiState, String>(save = { it.saveDraft() }, restore = { ItemSplitUiState.restoreDraft(it) }) }
    return rememberSaveable(stateSaver = saver) { mutableStateOf(ItemSplitUiState.empty()) }
}

/** Owns a transient product draft; the caller supplies the existing directory snapshot. */
@Composable
fun ItemSplitContent(directory: PeopleManagementState?, modifier: Modifier = Modifier,
                     isLoading: Boolean = false, loadFailed: Boolean = false, onRetry: () -> Unit = {}) {
    var draft by rememberItemSplitUiState()
    ItemSplitScreen(directory, draft, { draft = it }, modifier, isLoading, loadFailed, onRetry)
}

/** Reads the existing coordinator. Creates neither a database nor a second source of people. */
@Composable
fun ItemSplitFromPeopleGroups(coordinator: PeopleGroupsCoordinator, modifier: Modifier = Modifier) {
    key(coordinator) {
        var draft by rememberItemSplitUiState()
        ItemSplitFromPeopleGroups(coordinator, draft, { draft = it }, modifier)
    }
}

@Composable
internal fun ItemSplitFromPeopleGroups(
    coordinator: PeopleGroupsCoordinator,
    state: ItemSplitUiState,
    onStateChange: (ItemSplitUiState) -> Unit,
    modifier: Modifier = Modifier,
    history: BillHistorySaver? = null
) {
    val source by coordinator.state.collectAsStateWithLifecycle()
    ItemSplitScreen(source.snapshot, state, onStateChange, modifier, source.isLoading, source.loadFailed,
        onRetry = { coordinator.reload() }, history = history)
}

@Composable
fun ItemSplitScreen(directory: PeopleManagementState?, draft: ItemSplitUiState,
                    onChange: (ItemSplitUiState) -> Unit, modifier: Modifier = Modifier,
                    isLoading: Boolean = false, loadFailed: Boolean = false, onRetry: () -> Unit = {},
                    history: BillHistorySaver? = null) {
    val available = directory != null && !isLoading && !loadFailed
    var choosing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SplitLineItem?>(null) }
    var adding by remember { mutableStateOf(false) }
    var assigning by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<SplitLineItem?>(null) }
    val preview = if (available) draft.preview(requireNotNull(directory)) else null
    val result = if (available) draft.resultFor(requireNotNull(directory)) else null
    val financial = if (available) draft.financialResultFor(requireNotNull(directory)) else null
    val validation = if (available) draft.validation(requireNotNull(directory)) else null

    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val actions: @Composable () -> Unit = {
        Surface(tonalElevation = 3.dp) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                Button(onClick = { onChange(draft.calculate(requireNotNull(directory))) },
                    enabled = available && validation == null && result == null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("item-calculate")) {
                    Text(if (result != null) "Hesap güncel" else "Kişi paylarını hesapla")
                }
                Spacer(Modifier.height(12.dp))
                BillHistorySaveAction(if (financial != null) BillHistorySaveRequest.items(draft, requireNotNull(directory)) else null,
                    history, "item-save-history")
            }
        }
    }
    Scaffold(modifier = modifier.testTag("item-split-screen"), bottomBar = {
        if (!imeVisible) actions()
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().testTag("item-list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = if (imeVisible) 0.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item("header") {
                Text("Ürün bazlı bölüştürme", style = MaterialTheme.typography.headlineMedium)
                Text("Ortak ürünleri paylaş, her kuruşu takip et.", style = MaterialTheme.typography.bodyMedium)
                Text("Tamamlanan hesabı Hesabı Kaydet ile saklayabilirsin.", style = MaterialTheme.typography.bodySmall)
            }
            draft.receiptInfo?.let { info -> item("receipt-origin") {
                ReceiptImportSummary(info, preview?.unassignedItems?.size ?: draft.items.size)
            } }
            if (!available) item("source") {
                if (isLoading) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Kişiler yükleniyor…") }
                else { Text("Kişi ve grup verileri yüklenemedi."); OutlinedButton(onRetry) { Text("Yeniden dene") } }
            }
            item("participants") {
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Katılımcılar", style = MaterialTheme.typography.titleMedium)
                        val selected = directory?.let { draft.selection.selectedPeople(it) }.orEmpty()
                        if (selected.isEmpty()) Text("Henüz kişi seçilmedi.")
                        selected.forEach { (id, name) ->
                            Text(name + if (selected.count { it.second == name } > 1) " · $id" else "")
                        }
                        Button({ choosing = true }, enabled = available, modifier = Modifier.testTag("item-people")) {
                            Text("Kişi veya grup seç")
                        }
                        if (available) draft.selection.selectionError(requireNotNull(directory))?.let {
                            Text(it, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            item("add") {
                Button({ adding = true }, enabled = available,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("item-add")) { Text("Ürün ekle") }
                if (draft.items.isEmpty()) Text("İlk ürününü ekle. Fiyat, tüm adetlerin satır toplamıdır.")
            }
            items(draft.items, key = { "product:${it.id}" }) { item ->
                OutlinedCard(Modifier.fillMaxWidth().testTag("item-card-${item.id}")) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium)
                        if (draft.receiptInfo?.confidenceWarningItemIds?.contains(item.id) == true) {
                            Text("Kaynak fişte şüpheli ürün: bilgileri gözden geçir.",
                                Modifier.testTag("receipt-confidence-${item.id}"), color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Text("${item.quantity} adet · Satır toplamı ${TurkishMoney.format(item.totalPriceKurus)}")
                        Text(assignmentLabel(draft, item.id, directory), modifier = Modifier.testTag("item-owners-${item.id}"))
                        if (available && draft.lineProblem(requireNotNull(directory), item.id)) {
                            Text("Atama geçersiz. Katılımcı veya adet değişmiş; yeniden ata ya da temizle.",
                                color = MaterialTheme.colorScheme.error)
                        } else preview?.lineDistributions?.find { it.lineItemId == item.id }?.let { line ->
                            if (line.unassignedQuantity > 0) Text("${line.unassignedQuantity} adet atanmadı · ${TurkishMoney.format(line.unassignedTotalKurus)}",
                                color = MaterialTheme.colorScheme.error)
                        }
                        // Wrap controls vertically on narrow displays and large font sizes.
                        OutlinedButton({ assigning = item.id }, enabled = available && draft.selection.selectionError(requireNotNull(directory)) == null,
                            modifier = Modifier.fillMaxWidth().testTag("item-assign-${item.id}")
                                .semantics { contentDescription = "${item.name} ürününün atamasını düzenle" }) { Text("Atamayı düzenle") }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton({ editing = item }, Modifier.weight(1f).testTag("item-edit-${item.id}")
                                .semantics { contentDescription = "${item.name} ürününü düzenle" }) { Text("Düzenle") }
                            TextButton({ deleting = item }, Modifier.weight(1f).testTag("item-delete-${item.id}")
                                .semantics { contentDescription = "${item.name} ürününü sil" }) { Text("Sil") }
                        }
                        if (draft.allocations.containsKey(item.id)) TextButton({ onChange(draft.clearAssignment(item.id)) },
                            Modifier.testTag("item-reset-${item.id}")) { Text("Atamayı temizle") }
                    }
                }
            }
            item("adjustments") {
                BillAdjustmentEditor(draft.adjustments, { onChange(draft.withAdjustments(it)) }, enabled = available)
            }
            item("summary") {
                if (preview != null) Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Ürün toplamı: ${TurkishMoney.format(preview.totalKurus)}", Modifier.testTag("item-total"))
                        Text("Dağıtılan: ${TurkishMoney.format(preview.assignedTotalKurus)}", Modifier.testTag("item-distributed"))
                        Text("Atanmayan: ${TurkishMoney.format(preview.unassignedTotalKurus)}")
                        Text(if (preview.unassignedItems.isEmpty() && draft.items.isNotEmpty()) "Tüm ürünler dağıtıldı."
                            else "Tamamlanmadı; eksik adet veya ürün var.")
                    }
                }
                validation?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("item-validation")
                    .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }) }
                draft.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("item-problem")) }
            }
            if (result != null && financial != null && directory != null) {
                item("financial-summary") { FinancialSummaryCard(financial) }
                item("result-title") { Text("Kişi payları", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("item-result")) }
                items(result.personShares, key = { "result-${it.participant.id}" }) { share ->
                    val id = share.participant.id
                    val name = directory.findPerson(id)?.person?.displayName.orEmpty()
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(name, style = MaterialTheme.typography.titleMedium)
                            Text("Kimlik: $id", style = MaterialTheme.typography.bodySmall)
                            FinancialPersonDetails(financial.personShares.single { it.participant.id == id },
                                Modifier.testTag("item-share-$id"))
                            result.lineDistributions.forEach { line ->
                                line.personShares.find { it.participant.id == id }?.let { part ->
                                    Text("${result.lineItems.single { it.id == line.lineItemId }.name}: ${TurkishMoney.format(part.amountKurus)}")
                                }
                            }
                        }
                    }
                }
            }
            if (imeVisible) item("actions") { actions() }
        }
    }
    if (available && choosing) ItemParticipantDialog(requireNotNull(directory), draft.selection,
        { onChange(draft.withSelection(it)); choosing = false }, { choosing = false })
    if (adding || editing != null) ItemProductDialog(editing,
        onSave = { id, name, price, count ->
            val next = draft.saveProduct(id, name, price, count)
            if (next.problem == null) { onChange(next); adding = false; editing = null }
            next.problem
        }, onDismiss = { adding = false; editing = null })
    assigning?.let { id ->
        if (available && draft.items.any { it.id == id }) ItemAllocationDialog(requireNotNull(directory), draft, id,
            onSave = { allocation ->
                val next = draft.assign(directory, id, allocation)
                if (next.problem == null) { onChange(next); assigning = null }
                if (next.problem != null) "Atama geçersiz. Kişileri ve toplam adedi kontrol et." else null
            }, onDismiss = { assigning = null })
    }
    deleting?.let { item -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Ürün silinsin mi?") },
        text = { Text("${item.name} ve bu ürüne ait atamalar kaldırılacak.") },
        confirmButton = { TextButton({ onChange(draft.removeProduct(item.id)); deleting = null }, Modifier.testTag("item-delete-confirm")) { Text("Sil") } },
        dismissButton = { TextButton({ deleting = null }) { Text("Vazgeç") } }) }
}

private fun assignmentLabel(draft: ItemSplitUiState, id: String, directory: PeopleManagementState?): String {
    fun name(personId: String) = (directory?.findPerson(personId)?.person?.displayName ?: "Bulunamayan kişi") + " ($personId)"
    return when (val allocation = draft.allocations[id]) {
        null -> "Henüz atanmadı"
        is com.example.paysnap.domain.calculator.ItemAllocation.Whole -> "Tek kişi: ${name(allocation.participantId)}"
        is com.example.paysnap.domain.calculator.ItemAllocation.Shared -> "Ortak eşit: ${allocation.participantIds.joinToString { name(it) }}"
        is com.example.paysnap.domain.calculator.ItemAllocation.Quantities -> "Adet: ${allocation.quantitiesByParticipant.entries.joinToString { "${name(it.key)} · ${it.value}" }}"
    }
}
