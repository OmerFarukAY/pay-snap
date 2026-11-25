package com.example.paysnap.ui.split

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.ui.people.integration.PeopleGroupsCoordinator
import com.example.paysnap.ui.split.history.BillHistorySaveAction
import com.example.paysnap.ui.split.history.BillHistorySaveRequest
import com.example.paysnap.ui.split.history.BillHistorySaver
import com.example.paysnap.ui.theme.tabularNumbers
import java.util.Locale

private val DraftSaver = listSaver<BillSplitUiState, Any>(
    save = { listOf(it.mode.name, ArrayList(it.selectedPersonIds), it.selectedGroupId.orEmpty(),
        it.amountInput, it.query, it.chooserOpen) },
    restore = {
        @Suppress("UNCHECKED_CAST")
        BillSplitUiState.restore(SplitSelectionMode.valueOf(it[0] as String), it[1] as List<String>,
            (it[2] as String).ifEmpty { null }, it[3] as String, it[4] as String, it[5] as Boolean)
    }
)

/** Keeps the complete state in memory; its Saver writes presentation choices only. */
@Composable
internal fun rememberBillSplitUiState(initialState: BillSplitUiState = BillSplitUiState.empty()): MutableState<BillSplitUiState> =
    rememberSaveable(stateSaver = DraftSaver) { mutableStateOf(initialState) }

/** Independent B entry point. Caller owns the authoritative directory and loading lifecycle. */
@Composable
fun BillSplitContent(
    directory: PeopleManagementState?,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    loadFailed: Boolean = false,
    onRetry: () -> Unit = {},
    initialState: BillSplitUiState = BillSplitUiState.empty()
) {
    var draft by rememberBillSplitUiState(initialState)
    BillSplitScreen(directory, draft, { draft = it }, modifier, isLoading, loadFailed, onRetry)
}

/** Reads the existing coordinator without opening or owning a database. */
@Composable
fun BillSplitFromPeopleGroups(coordinator: PeopleGroupsCoordinator, modifier: Modifier = Modifier) {
    var draft by rememberBillSplitUiState()
    BillSplitFromPeopleGroups(coordinator, draft, { draft = it }, modifier)
}

/** Controlled bridge lets the route own the state across tab disposal. */
@Composable
internal fun BillSplitFromPeopleGroups(
    coordinator: PeopleGroupsCoordinator,
    state: BillSplitUiState,
    onStateChange: (BillSplitUiState) -> Unit,
    modifier: Modifier = Modifier,
    history: BillHistorySaver? = null
) {
    val source by coordinator.state.collectAsStateWithLifecycle()
    BillSplitScreen(source.snapshot, state, onStateChange, modifier, source.isLoading, source.loadFailed,
        onRetry = { coordinator.reload() }, history = history)
}

@Composable
fun BillSplitScreen(
    directory: PeopleManagementState?,
    state: BillSplitUiState,
    onStateChange: (BillSplitUiState) -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    loadFailed: Boolean = false,
    onRetry: () -> Unit = {},
    history: BillHistorySaver? = null
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val available = directory != null && !isLoading && !loadFailed
    val result = if (available) state.resultFor(requireNotNull(directory)) else null
    val canCalculate = available && state.canCalculate(requireNotNull(directory))
    val hideKeyboard = { keyboard?.hide(); focus.clearFocus(); Unit }
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val actions: @Composable () -> Unit = {
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp)) {
                    Button(
                        onClick = {
                            hideKeyboard()
                            if (available) onStateChange(state.calculate(requireNotNull(directory)))
                        },
                        enabled = canCalculate,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("split-calculate")
                    ) { Text("Hesabı bölüştür") }
                    Spacer(Modifier.height(12.dp))
                    BillHistorySaveAction(
                        if (result != null) BillHistorySaveRequest.equal(state, requireNotNull(directory)) else null,
                        history,
                        "split-save",
                        isSecondary = true
                    )
                }
            }
        }
    }
    Scaffold(
        modifier = modifier.fillMaxSize().testTag("split-screen"),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = { if (!imeVisible) actions() }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().testTag("split-list"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = if (imeVisible) 8.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item("header") {
                Text("Hesabı seçtiğin kişiler arasında kuruşu kuruşuna eşit paylaş.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (isLoading) item("loading") {
                LinearProgressIndicator(Modifier.fillMaxWidth().testTag("split-loading"))
                Text("Kişi ve gruplar yükleniyor…")
            } else if (loadFailed || directory == null) item("load-error") {
                Text("Kişi ve gruplar yüklenemedi. Yeniden dene.", color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("split-load-error"))
                OutlinedButton(onRetry, Modifier.heightIn(min = 48.dp).testTag("split-retry")) { Text("Yeniden yükle") }
            }
            item("amount") {
                val error = TurkishMoney.error(state.amountInput)
                OutlinedTextField(
                    value = state.amountInput, onValueChange = { onStateChange(state.withAmount(it)) },
                    enabled = available, label = { Text("Toplam hesap tutarı") },
                    placeholder = { Text("1.234,56") }, suffix = { Text("TL") },
                    isError = state.amountInput.isNotEmpty() && error != null,
                    supportingText = { Text(error ?: if (TurkishMoney.parse(state.amountInput) == 0L)
                        "Sıfır tutar: herkesin payı 0,00 TL olur." else "Virgülden sonra en fazla iki basamak.") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { hideKeyboard() }), singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("split-amount")
                )
            }
            item("mode") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(state.mode == SplitSelectionMode.PEOPLE,
                        { hideKeyboard(); onStateChange(state.withMode(SplitSelectionMode.PEOPLE)) },
                        { Text("Kişilerden seç") }, enabled = available,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("split-mode-people"))
                    FilterChip(state.mode == SplitSelectionMode.GROUP,
                        { hideKeyboard(); onStateChange(state.withMode(SplitSelectionMode.GROUP)) },
                        { Text("Gruptan seç") }, enabled = available,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("split-mode-group"))
                }
                Text("Mod değişince önceki seçim temizlenir.", style = MaterialTheme.typography.bodySmall)
            }
            if (available) {
                val source = requireNotNull(directory)
                val selected = state.selectedPeople(source)
                item("selection-summary") {
                    Text("${selected.size} kişi seçili", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.testTag("split-count"))
                    if (state.mode == SplitSelectionMode.GROUP && state.selectedGroupId != null) {
                        Text(source.findGroup(state.selectedGroupId)?.name ?: "Bulunamayan grup")
                    }
                    state.selectionError(source)?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("split-selection-error"))
                    }
                    OutlinedButton({ hideKeyboard(); onStateChange(state.withChooser(!state.chooserOpen)) },
                        Modifier.heightIn(min = 48.dp).testTag("split-chooser-toggle")) {
                        Text(if (state.chooserOpen) "Seçimi kapat" else "Seçimi düzenle")
                    }
                }
                state.calculationError?.let { message -> item("calculation-error") {
                    Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("split-calculation-error"))
                } }
                if (result != null) {
                    item("result-summary") {
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth().testTag("split-totals"),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            colors = CardDefaults.outlinedCardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            )
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Herkesin payı hazır", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "Toplam hesap: ${TurkishMoney.format(result.totalKurus)}",
                                    style = MaterialTheme.typography.bodyMedium.tabularNumbers()
                                )
                                Text(
                                    "Toplam dağıtılan: ${TurkishMoney.format(result.distributedKurus)}",
                                    style = MaterialTheme.typography.titleMedium.tabularNumbers(),
                                    modifier = Modifier.testTag("split-distributed")
                                )
                                Text(
                                    "Artan kuruşlar varsa seçim sırasıyla dağıtılır.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    val resultNameCounts = result.rows.groupingBy { it.name }.eachCount()
                    items(result.rows, key = { "result:${it.personId}" }) {
                        SplitResultPerson(it, (resultNameCounts[it.name] ?: 0) > 1)
                    }
                } else if (!state.chooserOpen) {
                    val selectedNameCounts = selected.groupingBy { it.second }.eachCount()
                    items(selected, key = { "selected:${it.first}" }) { (id, name) ->
                        SplitSelectedPerson(id, name, source.findPerson(id)?.isActive == true,
                            (selectedNameCounts[name] ?: 0) > 1,
                            if (state.mode == SplitSelectionMode.PEOPLE) ({ onStateChange(state.selectPerson(source, id, false)) }) else null)
                    }
                }
                if (state.chooserOpen) {
                    item("search") {
                        OutlinedTextField(state.query, { onStateChange(state.withQuery(it)) },
                            label = { Text(if (state.mode == SplitSelectionMode.PEOPLE) "Kişilerde ara" else "Gruplarda ara") },
                            modifier = Modifier.fillMaxWidth().testTag("split-search"), singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { hideKeyboard() }))
                    }
                    if (state.mode == SplitSelectionMode.PEOPLE) {
                        val people = try {
                            if (state.query.isBlank() && state.query.none { it.isISOControl() }) source.activePeople
                            else source.searchPeople(state.query)
                        } catch (_: IllegalArgumentException) { emptyList() }
                        if (source.activePeople.isEmpty()) item("empty-people") {
                            Text("Aktif kişi bulunmuyor. Kişi yönetiminden kişi ekleyebilirsin.", modifier = Modifier.testTag("split-empty"))
                        } else if (people.isEmpty()) item("no-matches") { Text("Aramana uygun kişi bulunamadı.") }
                        val names = source.activePeople.groupingBy { it.displayName }.eachCount()
                        items(people, key = { "choice:${it.id}" }) { person ->
                            SplitPersonChoice(person.id, person.displayName, person.id in state.selectedPersonIds,
                                (names[person.displayName] ?: 0) > 1) {
                                onStateChange(state.selectPerson(source, person.id, it))
                            }
                        }
                    } else {
                        val locale = Locale.forLanguageTag("tr-TR")
                        val groups = source.groups.filter {
                            it.name.lowercase(locale).contains(state.query.trim().lowercase(locale))
                        }
                        if (source.groups.isEmpty()) item("empty-groups") {
                            Text("Grup bulunmuyor. Grup yönetiminden bir grup oluşturabilirsin.", modifier = Modifier.testTag("split-empty"))
                        } else if (groups.isEmpty()) item("no-group-matches") { Text("Aramana uygun grup bulunamadı.") }
                        items(groups, key = { "group:${it.id}" }) { group ->
                            SplitGroupChoice(group.id, group.name, group.memberIds.size, group.id == state.selectedGroupId) {
                                hideKeyboard(); onStateChange(state.withGroup(source, group.id).withChooser(false))
                            }
                        }
                    }
                }
            }
            // Lazy items measure their content at its natural height, even above a tall IME.
            if (imeVisible) item("actions") { actions() }
        }
    }
}
