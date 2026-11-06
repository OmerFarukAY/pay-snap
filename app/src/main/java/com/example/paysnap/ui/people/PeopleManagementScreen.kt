package com.example.paysnap.ui.people

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

/**
 * Independent UI: no Room, Context, ViewModel, ID generation or navigation ownership.
 * A callback only dispatches a request. The owner must publish a new actionResult.sequence
 * on completion; until then requests are locked, including across recomposition/restoration.
 * A failure keeps the form draft; success closes it without inventing persistence feedback.
 */
@Composable
fun PeopleManagementScreen(
    state: PeopleUiState,
    onQueryChange: (String) -> Unit,
    onFilterChange: (PeopleFilter) -> Unit,
    onAddPerson: (String) -> Unit,
    onRenamePerson: (String, String) -> Unit,
    onSetPersonActive: (String, Boolean) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deactivatingId by rememberSaveable { mutableStateOf<String?>(null) }
    var waiting by rememberSaveable { mutableStateOf(false) }
    var submittedSequence by rememberSaveable { mutableStateOf(-1L) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val people = state.people
    val editing = people.find { it.id == editingId }
    val deactivating = people.find { it.id == deactivatingId }
    val busy = waiting || state.isSaving
    val enabled = !busy && !state.isLoading && !state.loadFailed
    val search = isSearching(state.query)
    val result = remember(state) {
        try { Result.success(state.filteredPeople()) } catch (failure: IllegalArgumentException) { Result.failure(failure) }
    }
    val visible = result.getOrDefault(emptyList())
    val focus = LocalFocusManager.current

    fun closeDialogs() { adding = false; editingId = null; deactivatingId = null; failed = false }
    fun dispatch(action: () -> Unit) {
        if (waiting || state.isSaving || state.isLoading || state.loadFailed) return
        submittedSequence = state.actionResult?.sequence ?: -1L
        failed = false
        waiting = true
        action()
    }
    LaunchedEffect(state.actionResult?.sequence) {
        val completion = state.actionResult
        if (waiting && completion != null && completion.sequence > submittedSequence) {
            waiting = false
            if (completion.succeeded) closeDialogs() else failed = true
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            Button(onClick = { closeDialogs(); adding = true }, enabled = enabled,
                shape = RoundedCornerShape(18.dp), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                modifier = Modifier.testTag("people-add")) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text("Kişi ekle", modifier = Modifier.padding(start = 8.dp))
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().testTag("people-list"),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "header") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("PAY SNAP / BİRLİKTE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text("Kişiler", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() })
                        Text("Hesabı paylaşacağın kişileri yönet.", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (busy) item(key = "saving") {
                    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("İşlem sonucu bekleniyor…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    }
                }
                if (failed && !adding && editing == null && deactivating == null) item(key = "action-error") {
                    PeopleErrorMessage("İşlem tamamlanamadı. Yeniden deneyebilirsin.")
                }
                when {
                    state.isLoading -> item(key = "loading") {
                        Column(Modifier.fillMaxWidth().padding(32.dp).testTag("people-loading"),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            CircularProgressIndicator()
                            Text("Kişiler yükleniyor…")
                        }
                    }
                    state.loadFailed -> item(key = "load-error") {
                        PeopleEmptyState("Kişiler yüklenemedi", "Bir sorun oluştu. Kişileri yeniden yüklemeyi dene.", "people-load-error")
                        TextButton(onClick = onRetry, modifier = Modifier.testTag("people-retry")) { Text("Yeniden dene") }
                    }
                    else -> {
                        item(key = "summary") {
                            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(Icons.Default.Group, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                    Column {
                                        Text("${people.size} kişi", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer)
                                        Text("${state.activeCount} aktif · ${people.size - state.activeCount} pasif",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    }
                                }
                            }
                        }
                        item(key = "search") {
                            OutlinedTextField(value = state.query, onValueChange = onQueryChange, singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                                label = { Text("Aktif kişilerde ara") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                                trailingIcon = { if (state.query.isNotEmpty()) IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.Clear, contentDescription = "Aramayı temizle")
                                } }, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().testTag("people-search"))
                        }
                        item(key = "filters") {
                            if (search) Text("Arama sonuçları · Aktif kişiler", style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PeopleFilter.entries.forEach { filter ->
                                    FilterChip(selected = state.filter == filter, onClick = { onFilterChange(filter) },
                                        label = { Text(filter.label) }, modifier = Modifier.testTag("people-filter-${filter.name}"))
                                }
                            }
                        }
                        when {
                            result.isFailure -> item(key = "search-error") { PeopleErrorMessage("Aramada kontrol karakteri kullanma.") }
                            people.isEmpty() -> item(key = "empty") {
                                PeopleEmptyState("İlk kişiyi ekle", "Birlikte yediğin, paylaştığın insanlarla başla.", "people-empty")
                            }
                            visible.isEmpty() -> item(key = "no-results") {
                                PeopleEmptyState(if (search) "Aradığın kişi bulunamadı" else "Bu filtrede kişi yok",
                                    if (search) "Farklı bir ad dene veya pasif kişileri görmek için aramayı temizle." else "Diğer kişileri görmek için Tümü filtresini seç.",
                                    "people-no-results")
                            }
                            else -> items(visible, key = { it.id }) { person ->
                                PersonCard(person, enabled,
                                    onEdit = { closeDialogs(); editingId = person.id },
                                    onSetActive = {
                                        if (person.isActive) { closeDialogs(); deactivatingId = person.id }
                                        else dispatch { onSetPersonActive(person.id, true) }
                                    })
                            }
                        }
                    }
                }
            }
        }
    }
    if (adding || editing != null) PersonNameDialog(editing, busy, failed, onDismiss = { closeDialogs() }) { name ->
        dispatch { if (adding) onAddPerson(name) else editing?.let { onRenamePerson(it.id, name) } }
    }
    if (deactivating != null) DeactivatePersonDialog(deactivating, busy, failed, onDismiss = { closeDialogs() }) {
        dispatch { onSetPersonActive(deactivating.id, false) }
    }
}

@Composable
private fun PersonCard(person: PersonUiModel, enabled: Boolean, onEdit: () -> Unit, onSetActive: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.testTag("person-${person.id}")) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PersonAvatar(person)
            Column(Modifier.weight(1f).semantics { stateDescription = if (person.isActive) "Aktif kişi" else "Pasif kişi" }) {
                Text(person.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(if (person.isActive) "Aktif" else "Pasif", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row {
                IconButton(onClick = onEdit, enabled = enabled, modifier = Modifier.size(48.dp).testTag("edit-${person.id}")) {
                    Icon(Icons.Default.Edit, contentDescription = "${person.displayName} kişisini düzenle")
                }
                Box {
                    IconButton(onClick = { menu = true }, enabled = enabled, modifier = Modifier.size(48.dp).testTag("menu-${person.id}")) {
                        Icon(Icons.Default.MoreVert, contentDescription = "${person.displayName} için seçenekler")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Düzenle") }, onClick = { menu = false; onEdit() }, enabled = enabled)
                        DropdownMenuItem(text = { Text(if (person.isActive) "Pasifleştir" else "Yeniden etkinleştir") },
                            onClick = { menu = false; onSetActive() }, enabled = enabled)
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonAvatar(person: PersonUiModel) {
    val colors = MaterialTheme.colorScheme
    val palette = listOf(colors.primaryContainer to colors.onPrimaryContainer, colors.secondaryContainer to colors.onSecondaryContainer,
        colors.tertiaryContainer to colors.onTertiaryContainer, colors.surfaceContainerHigh to colors.onSurface,
        colors.inverseSurface to colors.inverseOnSurface, colors.surfaceVariant to colors.onSurfaceVariant)
    val pair = palette[avatarColorIndex(person.id)]
    Box(Modifier.size(48.dp).background(pair.first, CircleShape).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Text(personInitials(person.displayName), color = pair.second, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PeopleEmptyState(title: String, description: String, tag: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp).testTag(tag), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Default.PersonOutline, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
