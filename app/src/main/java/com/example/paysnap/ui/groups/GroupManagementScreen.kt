package com.example.paysnap.ui.groups

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.paysnap.ui.people.PeopleErrorMessage

/**
 * Independent presentation boundary. The owner acknowledges EVERY group request (including
 * failures) with a newer GroupActionResult sequence. Success includes the refreshed snapshot.
 * Member replacement is an ordered intent, NOT a claim that PeopleManagement has a reorder API.
 * The future coordinator validates/constructs one next snapshot and persists it atomically.
 */
@Composable
fun GroupManagementScreen(
    state: GroupUiState,
    onQueryChange: (String) -> Unit,
    onCreateGroup: (String, List<String>) -> Unit,
    onRenameGroup: (String, String) -> Unit,
    onSetGroupMembers: (String, List<String>) -> Unit,
    onDeleteGroup: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    var groupId by rememberSaveable { mutableStateOf<String?>(null) }
    var waiting by rememberSaveable { mutableStateOf(false) }
    var submittedSequence by rememberSaveable { mutableStateOf(-1L) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val groups = state.groups
    val people = state.people
    val peopleById = remember(state) { people.associateBy { it.id } }
    val group = groups.find { it.id == groupId }
    val busy = waiting || state.isSaving
    val enabled = !busy && !state.isLoading && !state.loadFailed
    val focus = LocalFocusManager.current
    val result = remember(state) {
        try { Result.success(state.filteredGroups()) }
        catch (failure: IllegalArgumentException) { Result.failure(failure) }
    }
    fun close() { dialog = null; groupId = null; failed = false }
    fun open(mode: String, id: String? = null) { close(); dialog = mode; groupId = id }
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
            if (completion.succeeded) close() else failed = true
        }
    }
    Scaffold(modifier = modifier, containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterEnd) {
                    Button(onClick = { open("CREATE") }, enabled = enabled, shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                        modifier = Modifier.testTag("group-create")) {
                        Icon(Icons.Default.Add, null)
                        Text("Grup oluştur", Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = 680.dp).fillMaxWidth().testTag("groups-list"),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "header") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("PAY SNAP / BİRLİKTE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text("Gruplar", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() })
                        Text("Birlikte hesap paylaştığın grupları yönet.", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (busy) item(key = "saving") {
                    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Grup işlemi sonucu bekleniyor…", style = MaterialTheme.typography.bodySmall)
                    }
                }
                when {
                    state.isLoading -> item(key = "loading") {
                        Column(Modifier.fillMaxWidth().padding(32.dp).testTag("groups-loading"),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Text("Gruplar yükleniyor…", Modifier.padding(top = 16.dp))
                        }
                    }
                    state.loadFailed -> item(key = "error") {
                        GroupEmptyState("Gruplar yüklenemedi", "Bir sorun oluştu. Grupları yeniden yüklemeyi dene.", "groups-error")
                        TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp).testTag("groups-retry")) { Text("Yeniden dene") }
                    }
                    else -> {
                        item(key = "summary") {
                            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(20.dp)) {
                                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                                    Text("${groups.size} grup", style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    Text("Paylaşacağın insanlar, bir arada.", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                            }
                        }
                        item(key = "search") {
                            OutlinedTextField(state.query, onQueryChange, singleLine = true, label = { Text("Grup adına göre ara") },
                                leadingIcon = { Icon(Icons.Default.Search, null) },
                                trailingIcon = { if (state.query.isNotEmpty()) IconButton(onClick = { onQueryChange("") }, Modifier.size(48.dp)) {
                                    Icon(Icons.Default.Clear, "Grup aramasını temizle")
                                } },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                                shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().testTag("groups-search"))
                        }
                        when {
                            result.isFailure -> item(key = "search-error") { PeopleErrorMessage("Aramada kontrol karakteri kullanma.") }
                            groups.isEmpty() -> item(key = "empty") {
                                GroupEmptyState("İlk grubunu oluştur", "Okul, ev veya arkadaşların için birlikte bir başlangıç yap.", "groups-empty")
                            }
                            result.getOrThrow().isEmpty() -> item(key = "no-results") {
                                GroupEmptyState("Aradığın grup bulunamadı", "Farklı bir ad dene veya aramayı temizle.", "groups-no-results")
                            }
                            else -> items(result.getOrThrow(), key = { it.id }) { item ->
                                GroupCard(item, peopleById, enabled,
                                    onRename = { open("RENAME", item.id) },
                                    onMembers = { open("MEMBERS", item.id) },
                                    onDelete = { open("DELETE", item.id) })
                            }
                        }
                    }
                }
            }
        }
    }
    if (dialog == "DELETE" && group != null) {
        DeleteGroupDialog(group, busy, failed, ::close) { dispatch { onDeleteGroup(group.id) } }
    } else if (dialog != null && (dialog == "CREATE" || group != null)) {
        val mode = GroupEditorMode.valueOf(dialog!!)
        GroupEditorDialog(mode, group, people, busy, failed, ::close) { name, members ->
            dispatch {
                when (mode) {
                    GroupEditorMode.CREATE -> onCreateGroup(name, members)
                    GroupEditorMode.RENAME -> onRenameGroup(requireNotNull(group).id, name)
                    GroupEditorMode.MEMBERS -> onSetGroupMembers(requireNotNull(group).id, members)
                }
            }
        }
    }
}
