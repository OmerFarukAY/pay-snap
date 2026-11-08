package com.example.paysnap.ui.split.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.paysnap.ui.people.app.PeopleGroupsAppState
import com.example.paysnap.ui.people.app.PeopleGroupsAppViewModel
import com.example.paysnap.ui.split.BillSplitFromPeopleGroups
import com.example.paysnap.ui.split.rememberBillSplitUiState
import com.example.paysnap.ui.split.items.ItemSplitFromPeopleGroups
import com.example.paysnap.ui.split.items.rememberItemSplitUiState
import com.example.paysnap.ui.split.history.BillHistoryScreen
import com.example.paysnap.ui.split.history.BillHistoryDetailScreen
import com.example.paysnap.ui.split.receipt.*
import kotlinx.coroutines.launch

private enum class SplitMode { EQUAL, ITEMS }

/** Both existing scanner actions stay outside the receipt/verification handoff. */
@Composable
fun BillSplitHomeEntries(onPeopleGroups: () -> Unit, onBillSplit: () -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    Surface {
        BoxWithConstraints(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
            // Keep the same one-row footprint at 320 dp / large text. The group icon retains
            // its spoken label; the new equal-split entry always has its full visible text.
            val compact = maxWidth < 320.dp || fontScale > 1.3f
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = onPeopleGroups,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = (if (compact) Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp) else
                        Modifier.weight(1f).heightIn(min = 48.dp)).testTag("app-people-groups-entry")
                ) {
                    if (compact) Icon(Icons.Default.Group, contentDescription = "Kişiler ve Gruplar")
                    else Text("Kişiler ve Gruplar", textAlign = TextAlign.Center)
                }
                FilledTonalButton(
                    onClick = onBillSplit, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("app-bill-split-entry")
                ) { Text("Hesabı Bölüştür", textAlign = TextAlign.Center) }
            }
        }
    }
}

/**
 * The existing when/Scaffold has the Activity as LocalViewModelStoreOwner. The same model
 * class/default key as PeopleGroupsAppRoute reuses its owner, DB and coordinator. Creating
 * a factory here does not create another model or database when that key already exists.
 */
@Composable
fun BillSplitAppRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    receiptDelivery: ReceiptSplitDelivery? = null,
    onReceiptDeliveryHandled: (ReceiptDeliveryResult) -> Unit = {}
) {
    val applicationContext = LocalContext.current.applicationContext
    val factory = remember(applicationContext) { PeopleGroupsAppViewModel.factory(applicationContext) }
    val model: PeopleGroupsAppViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableStateOf(SplitMode.EQUAL) }
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var historyNotice by rememberSaveable { mutableStateOf<String?>(null) }
    val historyScroll = rememberLazyListState()
    val uiScope = rememberCoroutineScope()
    val drafts = rememberSaveableStateHolder()
    // Route lifetime: tab changes retain both results; recreation restores only their drafts.
    var equalState by rememberBillSplitUiState()
    var itemState by rememberItemSplitUiState()
    var receiptSession by rememberSaveable(stateSaver = listSaver<ReceiptImportSession, String>(
        save = { it.saveDraft() }, restore = { ReceiptImportSession.restoreDraft(it) }
    )) { mutableStateOf(ReceiptImportSession.empty()) }
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val ready = state as? PeopleGroupsAppState.Ready
    val handleDelivery by rememberUpdatedState(onReceiptDeliveryHandled)
    val updateImport: (ReceiptImportUpdate) -> Unit = { update ->
        itemState = update.draft
        receiptSession = update.session
        if (update.applied) {
            mode = SplitMode.ITEMS; historyOpen = false; detailId = null
            keyboard?.hide(); focus.clearFocus()
        }
    }
    LaunchedEffect(receiptDelivery?.deliveryId) {
        // An open product tab can also contain an unsaved product dialog, outside the model.
        receiptDelivery?.let { updateImport(receiptSession.offer(itemState, it, requireConfirmation = mode == SplitMode.ITEMS)) }
    }
    val deliveryResult = receiptSession.lastResult
    LaunchedEffect(deliveryResult) {
        deliveryResult?.let { handleDelivery(it) }
    }
    ReceiptImportDialogs(receiptSession,
        onConfirm = { updateImport(receiptSession.confirm(itemState)) },
        onCancel = { updateImport(receiptSession.cancel(itemState)) },
        onDismissError = { receiptSession = receiptSession.dismissError() })
    // Restore an already-open history route after recreation / asynchronous DB opening.
    LaunchedEffect(ready?.historyList) {
        if (historyOpen) {
            ready?.historyList?.refresh()
            detailId?.let { ready?.historyDetails?.open(it) }
        }
    }
    // Let the platform IME consume the first system Back; a subsequent Back leaves this route.
    val returnFromDetail: () -> Unit = {
        if (ready?.historyDetails?.state?.value?.isDeleting != true) {
            if (ready?.historyDetails?.state?.value?.missing == true) ready.historyList.refresh()
            detailId = null
        }
    }
    BackHandler(enabled = !imeVisible) {
        if (detailId != null) returnFromDetail() else if (historyOpen) historyOpen = false else onBack()
    }
    if (historyOpen && ready != null) {
        val historyState by ready.historyList.state.collectAsStateWithLifecycle()
        val detailState by ready.historyDetails.state.collectAsStateWithLifecycle()
        LaunchedEffect(detailId, detailState.deleted) {
            if (detailId != null && detailState.id == detailId && detailState.deleted) {
                ready.historyList.refresh()
                historyScroll.scrollToItem(0)
                historyNotice = "Hesap silindi."
                detailId = null
            }
        }
        Box(modifier.fillMaxSize().testTag("app-bill-split-route")) {
            if (detailId != null) BillHistoryDetailScreen(detailState, returnFromDetail, ready.historyDetails::retryRead, ready.historyDetails::deleteConfirmed)
            else BillHistoryScreen(historyState, { historyOpen = false }, ready.historyList::loadMore, ready.historyList::retry,
                onQueryChange = {
                    historyNotice = null
                    ready.historyList.setQuery(it)
                    uiScope.launch { historyScroll.scrollToItem(0) }
                }, onOpen = {
                    keyboard?.hide(); focus.clearFocus(); historyNotice = null
                    ready.historyDetails.open(it)
                    detailId = it
                }, notice = historyNotice, listState = historyScroll)
        }
        return
    }
    Column(modifier.fillMaxSize().testTag("app-bill-split-route")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp).testTag("app-bill-split-back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Ana ekrana dön")
            }
            Text("Hesabı Bölüştür", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).padding(vertical = 12.dp).semantics { heading() })
            TextButton(onClick = {
                keyboard?.hide(); focus.clearFocus()
                ready?.historyList?.refresh() // Clear stale pages before the history screen becomes visible.
                uiScope.launch { historyScroll.scrollToItem(0) }
                historyNotice = null
                historyOpen = true
            }, enabled = ready != null, modifier = Modifier.heightIn(min = 48.dp).testTag("app-bill-history-entry")) {
                Text("Geçmiş")
            }
        }
        when (val current = state) {
            PeopleGroupsAppState.Opening -> Box(Modifier.fillMaxWidth().weight(1f).testTag("app-bill-split-opening"),
                contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Text("Kişi ve gruplar açılıyor…", Modifier.padding(16.dp))
                }
            }
            PeopleGroupsAppState.Unavailable -> Column(
                Modifier.fillMaxWidth().padding(20.dp).testTag("app-bill-split-unavailable"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Kayıtlı kişi ve gruplar açılamadı. Kayıtlarını silmeden yeniden dene.",
                    color = MaterialTheme.colorScheme.error)
                Button(model::retryOpening, Modifier.heightIn(min = 48.dp).testTag("app-bill-split-retry")) {
                    Text("Yeniden dene")
                }
            }
            is PeopleGroupsAppState.Ready -> {
                PrimaryTabRow(selectedTabIndex = mode.ordinal) {
                    Tab(selected = mode == SplitMode.EQUAL, onClick = { mode = SplitMode.EQUAL },
                        text = { Text("Eşit Bölüştür", textAlign = TextAlign.Center) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("app-split-mode-equal"))
                    Tab(selected = mode == SplitMode.ITEMS, onClick = { mode = SplitMode.ITEMS },
                        text = { Text("Ürün Bazlı Bölüştür", textAlign = TextAlign.Center) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("app-split-mode-items"))
                }
                Text("Geçerli sonuçlar bu oturumda korunur; bilgiler değişirse yeniden hesapla.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    // Preserve each tab's local scroll state; calculations are owned above.
                    drafts.SaveableStateProvider(mode.name) {
                        when (mode) {
                            SplitMode.EQUAL -> BillSplitFromPeopleGroups(current.coordinator, equalState, { equalState = it }, history = current.history)
                            SplitMode.ITEMS -> key(itemState.receiptInfo?.deliveryId) {
                                ItemSplitFromPeopleGroups(current.coordinator, itemState, { itemState = it }, history = current.history)
                            }
                        }
                    }
                }
            }
        }
    }
}
