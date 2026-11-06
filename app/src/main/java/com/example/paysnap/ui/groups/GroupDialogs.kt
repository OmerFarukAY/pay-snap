package com.example.paysnap.ui.groups

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.paysnap.ui.people.PeopleErrorMessage
import com.example.paysnap.ui.people.PersonUiModel
import java.util.Locale

internal enum class GroupEditorMode { CREATE, RENAME, MEMBERS }

/** Dialog chrome keeps actions outside the scrolling form, including with a visible IME. */
@Composable
private fun GroupFormShell(
    title: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    tag: String,
    confirmLabel: String = "Kaydet",
    content: LazyListScope.() -> Unit
) {
    val dialogWidth = minOf(560.dp, LocalConfiguration.current.screenWidthDp.dp - 32.dp)
    val density = LocalDensity.current
    Dialog(onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalDensity provides density) {
            BoxWithConstraints(Modifier.fillMaxSize().imePadding().padding(16.dp), contentAlignment = Alignment.Center) {
                Surface(Modifier.widthIn(max = dialogWidth).fillMaxWidth().heightIn(max = maxHeight).testTag(tag),
                    shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
                    Column {
                        Text(title, style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp))
                        LazyColumn(Modifier.weight(1f, fill = false).testTag("group-form-list"),
                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
                        HorizontalDivider()
                        if (busy) Text("İşlem sonucu bekleniyor…", style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
                        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = onDismiss, enabled = !busy,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Vazgeç") }
                            Button(onClick = onSave, enabled = !busy,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("group-save")) { Text(confirmLabel) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GroupEditorDialog(
    mode: GroupEditorMode,
    group: GroupUiModel?,
    people: List<PersonUiModel>,
    busy: Boolean,
    failed: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, List<String>) -> Unit
) {
    var name by rememberSaveable(mode, group?.id) { mutableStateOf(group?.name.orEmpty()) }
    val original by rememberSaveable(mode, group?.id) { mutableStateOf(ArrayList(group?.memberIds.orEmpty())) }
    var selected by rememberSaveable(mode, group?.id) { mutableStateOf(ArrayList(original)) }
    var query by rememberSaveable { mutableStateOf("") }
    var attempted by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val hasName = mode != GroupEditorMode.MEMBERS
    val hasMembers = mode != GroupEditorMode.RENAME
    val nameError = if (hasName) groupNameError(name) else null
    val membersError = if (hasMembers) memberSelectionError(original, selected, people) else null
    fun submit() {
        if (busy) return
        attempted = true
        if (nameError == null && membersError == null) onSave(name, selected.toList())
    }
    // The name is the first lazy item and composed when the form opens.
    LaunchedEffect(mode) { if (hasName) focus.requestFocus() }
    GroupFormShell(
        title = when (mode) {
            GroupEditorMode.CREATE -> "Yeni grup"
            GroupEditorMode.RENAME -> "Grup adını değiştir"
            GroupEditorMode.MEMBERS -> "Üyeleri yönet"
        },
        busy = busy, onDismiss = onDismiss, onSave = { submit() }, tag = "group-editor",
        confirmLabel = if (mode == GroupEditorMode.CREATE) "Oluştur" else "Kaydet"
    ) {
        if (group != null) item(key = "identity") { Text(group.name, style = MaterialTheme.typography.titleMedium) }
        if (hasName) item(key = "name") {
            OutlinedTextField(name, { name = it }, enabled = !busy, singleLine = true,
                label = { Text("Grup adı") }, isError = attempted && nameError != null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("group-name-input"))
        }
        if (attempted && nameError != null) item(key = "name-error") { PeopleErrorMessage(nameError) }
        if (membersError != null) item(key = "members-error") { PeopleErrorMessage(membersError) }
        if (failed) item(key = "action-error") { PeopleErrorMessage("Grup işlemi tamamlanamadı. Değişikliklerini koruduk; yeniden deneyebilirsin.") }
        if (hasMembers) memberPickerItems(selected, people, query, busy,
            onQuery = { query = it },
            onToggle = { person -> selected = ArrayList(toggleGroupMember(selected, person)) },
            onMove = { id, direction -> selected = ArrayList(moveGroupMember(selected, id, direction)) })
    }
}

private fun LazyListScope.memberPickerItems(
    selected: List<String>,
    people: List<PersonUiModel>,
    query: String,
    busy: Boolean,
    onQuery: (String) -> Unit,
    onToggle: (PersonUiModel) -> Unit,
    onMove: (String, Int) -> Unit
) {
    val byId = people.associateBy { it.id }
    item(key = "selected-summary") {
        Text("Seçili üyeler · ${selected.size}", style = MaterialTheme.typography.titleMedium)
        if (selected.isEmpty()) Text("Henüz üye yok. Boş grup olarak kaydedebilirsin.", style = MaterialTheme.typography.bodySmall)
    }
    if (selected.any { byId[it]?.isActive == false }) item(key = "inactive-warning") {
        Text(INACTIVE_GROUP_WARNING, style = MaterialTheme.typography.bodySmall)
    }
    items(selected, key = { "selected-$it" }) { id ->
        val person = byId[id]
        if (person != null) {
            val position = selected.indexOf(id)
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().testTag("selected-$id")) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GroupPersonAvatar(person)
                        Column(Modifier.weight(1f).semantics {
                            stateDescription = if (person.isActive) "Seçili, aktif" else "Seçili, pasif"
                        }) {
                            Text("${position + 1}. ${person.displayName}", style = MaterialTheme.typography.titleSmall)
                            Text(if (person.isActive) "Aktif · Seçili" else "Pasif · Mevcut üye", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(Modifier.align(Alignment.End)) {
                        IconButton(onClick = { onMove(id, -1) }, enabled = !busy && position > 0,
                            modifier = Modifier.size(48.dp).testTag("member-up-$id")) {
                            Icon(Icons.Default.ArrowUpward, "${person.displayName} üyesini yukarı taşı")
                        }
                        IconButton(onClick = { onMove(id, 1) }, enabled = !busy && position < selected.lastIndex,
                            modifier = Modifier.size(48.dp).testTag("member-down-$id")) {
                            Icon(Icons.Default.ArrowDownward, "${person.displayName} üyesini aşağı taşı")
                        }
                        IconButton(onClick = { onToggle(person) }, enabled = !busy,
                            modifier = Modifier.size(48.dp).testTag("member-remove-$id")) {
                            Icon(Icons.Default.Close, "${person.displayName} kişisini gruptan çıkar")
                        }
                    }
                }
            }
        }
    }
    item(key = "candidate-title") { Text("Kişi ekle", style = MaterialTheme.typography.titleMedium) }
    item(key = "candidate-search") {
        OutlinedTextField(query, onQuery, enabled = !busy, singleLine = true, label = { Text("Seçilecek kişiyi ara") },
            modifier = Modifier.fillMaxWidth().testTag("member-search"))
    }
    val locale = Locale.forLanguageTag("tr-TR")
    val available = people.filter { it.id !in selected && it.displayName.lowercase(locale).contains(query.trim().lowercase(locale)) }
    if (available.isEmpty()) item(key = "no-candidates") { Text("Seçilebilecek başka kişi bulunamadı.") }
    items(available, key = { "candidate-${it.id}" }) { person ->
        Surface(onClick = { onToggle(person) }, enabled = !busy && person.isActive,
            shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("candidate-${person.id}")
                .semantics { stateDescription = if (person.isActive) "Seçili değil, aktif" else "Seçilemez, pasif" }) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GroupPersonAvatar(person)
                Column(Modifier.weight(1f)) {
                    Text(person.displayName)
                    Text(if (person.isActive) "Aktif · Eklemek için seç" else "Pasif · Yeni üye olarak eklenemez",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
internal fun DeleteGroupDialog(group: GroupUiModel, busy: Boolean, failed: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    GroupFormShell("Grubu sil", busy, onDismiss, onConfirm, "group-delete-dialog", "Grubu sil") {
        item { Text("“${group.name}” silinecek. Kişiler korunacak, grubun üyelikleri sona erecek. Bu işlem geri alınamaz; silinen grup kimliği yeniden kullanılamaz.") }
        if (failed) item { PeopleErrorMessage("Grup silinemedi. Yeniden deneyebilirsin.") }
    }
}
