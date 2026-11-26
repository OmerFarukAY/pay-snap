package com.example.paysnap.ui.split.items

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.paysnap.domain.calculator.*
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.ui.split.*
import java.util.UUID

@Composable
internal fun ItemProductDialog(item: SplitLineItem?, onSave: (String, String, String, String) -> String?, onDismiss: () -> Unit) {
    var name by remember(item) { mutableStateOf(item?.name.orEmpty()) }
    var price by remember(item) { mutableStateOf(item?.let { TurkishMoney.format(it.totalPriceKurus).removeSuffix(" TL") }.orEmpty()) }
    var count by remember(item) { mutableStateOf(item?.quantity?.toString() ?: "1") }
    var error by remember { mutableStateOf<String?>(null) }
    val id = remember(item) { item?.id ?: UUID.randomUUID().toString() }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (item == null) "Ürün ekle" else "Ürünü düzenle") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Fiyat, tüm adetlerin toplamıdır; birim fiyat değildir. Kesirli adet desteklenmez.")
                OutlinedTextField(name, { name = it; error = null }, label = { Text("Ürün adı") },
                    modifier = Modifier.fillMaxWidth().testTag("item-name"), singleLine = true)
                OutlinedTextField(price, { price = it; error = null }, label = { Text("Satır toplamı (TL)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("item-price"), singleLine = true)
                OutlinedTextField(count, { count = it; error = null }, label = { Text("Adet (tam sayı)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("item-quantity"), singleLine = true)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("item-dialog-error")) }
            }
        }, confirmButton = {
            TextButton({ error = onSave(id, name, price, count) }, Modifier.heightIn(min = 48.dp).testTag("item-save")) { Text("Kaydet") }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.heightIn(min = 48.dp)) { Text("Vazgeç") }
        })
}

@Composable
internal fun ItemParticipantDialog(directory: PeopleManagementState, initial: BillSplitUiState,
                                   onSave: (BillSplitUiState) -> Unit, onDismiss: () -> Unit) {
    var selection by remember(initial) { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Katılımcıları seç") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Seçim değişince eski sonuç kaldırılır. Eski ürün atamalarını yeniden kontrol et.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selection.mode == SplitSelectionMode.PEOPLE, { selection = selection.withMode(SplitSelectionMode.PEOPLE) },
                    label = { Text("Kişiler") }, modifier = Modifier.heightIn(min = 48.dp).testTag("item-mode-people"))
                FilterChip(selection.mode == SplitSelectionMode.GROUP, { selection = selection.withMode(SplitSelectionMode.GROUP) },
                    label = { Text("Gruplar") }, modifier = Modifier.heightIn(min = 48.dp).testTag("item-mode-group"))
            }
            if (selection.mode == SplitSelectionMode.PEOPLE) {
                OutlinedTextField(selection.query, { selection = selection.withQuery(it) }, label = { Text("Kişi ara") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("item-search"))
                val query = selection.query.trim()
                val people = if (query.isBlank()) directory.activePeople else runCatching { directory.searchPeople(query) }.getOrDefault(emptyList())
                people.forEach { person -> SplitPersonChoice(person.id, person.displayName, person.id in selection.selectedPersonIds,
                    directory.activePeople.count { it.displayName == person.displayName } > 1) {
                    selection = selection.selectPerson(directory, person.id, it)
                } }
                selection.selectedPersonIds.filter { directory.findPerson(it)?.isActive != true }.forEach { id ->
                    SplitSelectedPerson(id, directory.findPerson(id)?.person?.displayName ?: "Bulunamayan kişi", false, true) {
                        selection = selection.selectPerson(directory, id, false)
                    }
                }
                if (directory.activePeople.isEmpty()) Text("Aktif kişi yok. Kişi yönetiminden ekleyebilirsin.")
            } else {
                directory.groups.forEach { group -> SplitGroupChoice(group.id, group.name, group.memberIds.size,
                    selection.selectedGroupId == group.id) { selection = selection.withGroup(directory, group.id) } }
                if (directory.groups.isEmpty()) Text("Henüz grup yok.")
            }
            selection.selectionError(directory)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        TextButton({ onSave(selection) }, Modifier.heightIn(min = 48.dp).testTag("item-selection-save")) { Text("Seçimi uygula") }
    },
        dismissButton = {
            TextButton(onDismiss, Modifier.heightIn(min = 48.dp)) { Text("Vazgeç") }
        })
}

private enum class AllocationMode(val label: String) { WHOLE("Tek kişi"), SHARED("Ortak eşit"), QUANTITIES("Adet dağıt") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ItemAllocationDialog(directory: PeopleManagementState, draft: ItemSplitUiState, id: String,
                                  onSave: (ItemAllocation) -> String?, onDismiss: () -> Unit) {
    val existing = draft.allocations[id]
    var mode by remember(id) { mutableStateOf(when (existing) {
        is ItemAllocation.Shared -> AllocationMode.SHARED
        is ItemAllocation.Quantities -> AllocationMode.QUANTITIES
        else -> AllocationMode.WHOLE
    }) }
    var selected by remember(id) { mutableStateOf(when (existing) {
        is ItemAllocation.Whole -> listOf(existing.participantId)
        is ItemAllocation.Shared -> existing.participantIds
        else -> emptyList()
    }) }
    var quantities by remember(id) { mutableStateOf((existing as? ItemAllocation.Quantities)?.quantitiesByParticipant?.mapValues { it.value.toString() }.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    val people = runCatching { ItemSplitCalculatorAdapter.people(draft, directory).second }.getOrDefault(emptyList())
    val ids = people.map { it.participant.id }
    val invalid = (selected + quantities.keys).filter { it !in ids }.distinct()
    AlertDialog(onDismissRequest = onDismiss, title = { Text(draft.items.single { it.id == id }.name) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Uygula, bu ürünün önceki atamasının tamamını değiştirir. Ortak eşit tüm satır tutarını; adet dağıtımı tam sayı adetleri paylaşır.")
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AllocationMode.entries.forEach { option ->
                    FilterChip(
                        selected = mode == option,
                        onClick = { mode = option; selected = emptyList(); quantities = emptyMap(); error = null },
                        label = { Text(option.label) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("item-allocation-${option.name}")
                    )
                }
            }
            invalid.forEach { personId -> TextButton(
                { selected = selected - personId; quantities = quantities - personId },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                val invalidName = directory.findPerson(personId)?.person?.displayName ?: "Kayıtsız katılımcı"
                Text("Geçersiz eski katılımcıyı kaldır: $invalidName")
            } }
            people.forEach { person ->
                val personId = person.participant.id
                val hasDuplicateName = people.count { it.name == person.name } > 1
                val displayLabel = if (hasDuplicateName) "${person.name} (${personId.takeLast(4)})" else person.name
                if (mode == AllocationMode.QUANTITIES) OutlinedTextField(quantities[personId].orEmpty(), {
                    quantities = quantities + (personId to it); error = null
                }, label = { Text("$displayLabel · Adet") }, singleLine = true,
                    supportingText = { Text("Atanmıyorsa boş bırak; pozitif tam sayı gir.") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("item-count-$personId"))
                else if (mode == AllocationMode.WHOLE) Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag("split-choice-$personId")
                        .selectable(personId in selected, role = Role.RadioButton) { selected = listOf(personId); error = null }
                        .padding(8.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(personId in selected, onClick = null)
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        Text(person.name)
                        if (hasDuplicateName) Text("#${personId.takeLast(4)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else SplitPersonChoice(personId, person.name, personId in selected, hasDuplicateName) { checked ->
                    selected = if (checked) selected + personId else selected - personId; error = null
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("item-allocation-error")) }
        }
    }, confirmButton = { TextButton({
        val allocation = when (mode) {
            AllocationMode.WHOLE -> selected.singleOrNull()?.let(ItemAllocation::Whole)
            AllocationMode.SHARED -> selected.takeIf { it.isNotEmpty() }?.let(ItemAllocation::Shared)
            AllocationMode.QUANTITIES -> {
                val entries = quantities.filterValues { it.isNotEmpty() }
                if (entries.isEmpty() || entries.values.any { value -> value.any { it !in '0'..'9' } || value.toIntOrNull()?.let { it <= 0 } != false }) null
                else ItemAllocation.Quantities(entries.mapValues { it.value.toInt() })
            }
        }
        error = if (allocation == null) "En az bir kişi ve geçerli pozitif adet seç." else onSave(allocation)
    }, Modifier.heightIn(min = 48.dp).testTag("item-allocation-save")) { Text("Atamayı uygula") } },
        dismissButton = { TextButton(onDismiss, Modifier.heightIn(min = 48.dp)) { Text("Vazgeç") } })
}
