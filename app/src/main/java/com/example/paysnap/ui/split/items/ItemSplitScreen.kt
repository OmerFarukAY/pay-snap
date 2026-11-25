package com.example.paysnap.ui.split.items

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.font.FontWeight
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
import com.example.paysnap.ui.theme.paySnapColors
import com.example.paysnap.ui.theme.tabularNumbers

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
    val paySnapColors = MaterialTheme.paySnapColors
    val actions: @Composable () -> Unit = {
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp)) {
                    Button(
                        onClick = { onChange(draft.calculate(requireNotNull(directory))) },
                        enabled = available && validation == null && result == null,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("item-calculate")
                    ) {
                        Text(if (result != null) "Hesap güncel" else "Kişi paylarını hesapla")
                    }
                    Spacer(Modifier.height(12.dp))
                    BillHistorySaveAction(
                        if (financial != null) BillHistorySaveRequest.items(draft, requireNotNull(directory)) else null,
                        history,
                        "item-save-history",
                        isSecondary = true
                    )
                }
            }
        }
    }
    Scaffold(
        modifier = modifier.testTag("item-split-screen"),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = { if (!imeVisible) actions() }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().testTag("item-list"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = if (imeVisible) 8.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item("header") {
                Text("Ortak ürünleri paylaş, her kuruşu takip et.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            draft.receiptInfo?.let { info -> item("receipt-origin") {
                ReceiptImportSummary(info, preview?.unassignedItems?.size ?: draft.items.size)
            } }
            if (!available) item("source") {
                if (isLoading) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Kişiler yükleniyor…") }
                else {
                    Text("Kişi ve grup verileri yüklenemedi.")
                    OutlinedButton(onRetry, modifier = Modifier.heightIn(min = 48.dp)) { Text("Yeniden dene") }
                }
            }
            item("participants") {
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Katılımcılar", style = MaterialTheme.typography.titleMedium)
                        val selected = directory?.let { draft.selection.selectedPeople(it) }.orEmpty()
                        if (selected.isEmpty()) Text("Henüz kişi seçilmedi.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        selected.forEach { (id, name) ->
                            Text(name + if (selected.count { it.second == name } > 1) " · $id" else "")
                        }
                        FilledTonalButton(
                            { choosing = true },
                            enabled = available,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("item-people")
                        ) {
                            Text("Kişi veya grup seç")
                        }
                        if (available) draft.selection.selectionError(requireNotNull(directory))?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item("add") {
                Button(
                    { adding = true },
                    enabled = available,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("item-add")
                ) { Text("Ürün ekle") }
                if (draft.items.isEmpty()) Text("İlk ürününü ekle. Fiyat, tüm adetlerin satır toplamıdır.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp))
            }
            items(draft.items, key = { "product:${it.id}" }) { item ->
                val hasConfidenceWarning = draft.receiptInfo?.confidenceWarningItemIds?.contains(item.id) == true
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth().testTag("item-card-${item.id}"),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        1.dp,
                        if (hasConfidenceWarning) paySnapColors.warning.copy(alpha = 0.6f)
                        else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium)
                        if (hasConfidenceWarning) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = paySnapColors.warningContainer
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        tint = paySnapColors.warning,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        "Kaynak fişte şüpheli ürün: bilgileri gözden geçir.",
                                        Modifier.testTag("receipt-confidence-${item.id}"),
                                        color = paySnapColors.onWarningContainer,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                        Text(
                            "${item.quantity} adet · Satır toplamı ${TurkishMoney.format(item.totalPriceKurus)}",
                            style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            assignmentLabel(draft, item.id, directory),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("item-owners-${item.id}")
                        )
                        if (available && draft.lineProblem(requireNotNull(directory), item.id)) {
                            Text("Atama geçersiz. Katılımcı veya adet değişmiş; yeniden ata ya da temizle.",
                                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        } else preview?.lineDistributions?.find { it.lineItemId == item.id }?.let { line ->
                            if (line.unassignedQuantity > 0) Text(
                                "${line.unassignedQuantity} adet atanmadı · ${TurkishMoney.format(line.unassignedTotalKurus)}",
                                color = paySnapColors.warning,
                                style = MaterialTheme.typography.bodySmall.tabularNumbers()
                            )
                        }
                        OutlinedButton(
                            { assigning = item.id },
                            enabled = available && draft.selection.selectionError(requireNotNull(directory)) == null,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("item-assign-${item.id}")
                                .semantics { contentDescription = "${item.name} ürününün atamasını düzenle" }
                        ) { Text("Atamayı düzenle") }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                { editing = item },
                                Modifier.weight(1f).heightIn(min = 48.dp).testTag("item-edit-${item.id}")
                                    .semantics { contentDescription = "${item.name} ürününü düzenle" }
                            ) { Text("Düzenle") }
                            TextButton(
                                { deleting = item },
                                Modifier.weight(1f).heightIn(min = 48.dp).testTag("item-delete-${item.id}")
                                    .semantics { contentDescription = "${item.name} ürününü sil" },
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) { Text("Sil") }
                        }
                        if (draft.allocations.containsKey(item.id)) {
                            TextButton(
                                { onChange(draft.clearAssignment(item.id)) },
                                Modifier.heightIn(min = 48.dp).testTag("item-reset-${item.id}")
                            ) { Text("Atamayı temizle") }
                        }
                    }
                }
            }
            item("adjustments") {
                BillAdjustmentEditor(draft.adjustments, { onChange(draft.withAdjustments(it)) }, enabled = available)
            }
            item("summary") {
                if (preview != null) OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Ürün toplamı: ${TurkishMoney.format(preview.totalKurus)}",
                            style = MaterialTheme.typography.titleMedium.tabularNumbers(),
                            modifier = Modifier.testTag("item-total")
                        )
                        Text(
                            "Dağıtılan: ${TurkishMoney.format(preview.assignedTotalKurus)}",
                            style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                            modifier = Modifier.testTag("item-distributed")
                        )
                        Text(
                            "Atanmayan: ${TurkishMoney.format(preview.unassignedTotalKurus)}",
                            style = MaterialTheme.typography.bodyMedium.tabularNumbers(),
                            color = if (preview.unassignedTotalKurus > 0L) paySnapColors.warning else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            if (preview.unassignedItems.isEmpty() && draft.items.isNotEmpty()) "Tüm ürünler dağıtıldı."
                            else "Tamamlanmadı; eksik adet veya ürün var.",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (preview.unassignedItems.isEmpty() && draft.items.isNotEmpty()) paySnapColors.success else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                validation?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp).testTag("item-validation")
                        .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }) }
                draft.problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp).testTag("item-problem")) }
            }
            if (result != null && financial != null && directory != null) {
                item("financial-summary") { FinancialSummaryCard(financial) }
                item("result-title") { Text("Kişi payları", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("item-result")) }
                items(result.personShares, key = { "result-${it.participant.id}" }) { share ->
                    val id = share.participant.id
                    val name = directory.findPerson(id)?.person?.displayName.orEmpty()
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(name, style = MaterialTheme.typography.titleMedium)
                            FinancialPersonDetails(financial.personShares.single { it.participant.id == id },
                                Modifier.testTag("item-share-$id"))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            result.lineDistributions.forEach { line ->
                                line.personShares.find { it.participant.id == id }?.let { part ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            result.lineItems.single { it.id == line.lineItemId }.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            TurkishMoney.format(part.amountKurus),
                                            style = MaterialTheme.typography.bodyMedium.tabularNumbers()
                                        )
                                    }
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
        confirmButton = {
            TextButton(
                { onChange(draft.removeProduct(item.id)); deleting = null },
                Modifier.heightIn(min = 48.dp).testTag("item-delete-confirm")
            ) { Text("Sil") }
        },
        dismissButton = {
            TextButton(
                { deleting = null },
                Modifier.heightIn(min = 48.dp)
            ) { Text("Vazgeç") }
        }) }
}

private fun assignmentLabel(draft: ItemSplitUiState, id: String, directory: PeopleManagementState?): String {
    fun name(personId: String) = directory?.findPerson(personId)?.person?.displayName ?: "Bulunamayan kişi"
    return when (val allocation = draft.allocations[id]) {
        null -> "Henüz atanmadı"
        is com.example.paysnap.domain.calculator.ItemAllocation.Whole -> "Tek kişi: ${name(allocation.participantId)}"
        is com.example.paysnap.domain.calculator.ItemAllocation.Shared -> "Ortak eşit: ${allocation.participantIds.joinToString { name(it) }}"
        is com.example.paysnap.domain.calculator.ItemAllocation.Quantities -> "Adet: ${allocation.quantitiesByParticipant.entries.joinToString { "${name(it.key)} · ${it.value}" }}"
    }
}
