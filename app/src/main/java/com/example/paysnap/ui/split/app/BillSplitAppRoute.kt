package com.example.paysnap.ui.split.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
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
import com.example.paysnap.ui.split.items.ItemSplitFromPeopleGroups
import com.example.paysnap.ui.split.history.BillHistoryScreen
import com.example.paysnap.ui.split.history.BillHistoryDetailScreen
import com.example.paysnap.ui.split.receipt.*
import kotlinx.coroutines.launch

/**
 * The existing when/Scaffold has the Activity as LocalViewModelStoreOwner. The same model
 * class/default key as PeopleGroupsAppRoute reuses its owner, DB and coordinator. Creating
 * a factory here does not create another model or database when that key already exists.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillSplitAppRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    receiptDelivery: ReceiptSplitDelivery? = null,
    onReceiptDeliveryHandled: (ReceiptDeliveryResult) -> Unit = {},
    workspace: BillSplitWorkspace = rememberBillSplitWorkspace()
) {
    val applicationContext = LocalContext.current.applicationContext
    val factory = remember(applicationContext) { PeopleGroupsAppViewModel.factory(applicationContext) }
    val model: PeopleGroupsAppViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    var mode by workspace.mode
    var historyOpen by workspace.history
    var detailId by workspace.detail
    var historyNotice by workspace.notice
    val historyScroll = rememberLazyListState()
    val uiScope = rememberCoroutineScope()
    val drafts = rememberSaveableStateHolder()
    // Root may retain this workspace while scanning/verifying the next receipt.
    var equalState by workspace.equal
    var itemState by workspace.items
    var receiptSession by workspace.imports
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
        TopAppBar(
            title = {
                Text(
                    "Hesabı Bölüştür",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() }
                )
            },
            actions = {
                TextButton(
                    onClick = {
                        keyboard?.hide(); focus.clearFocus()
                        ready?.historyList?.refresh() // Clear stale pages before the history screen becomes visible.
                        uiScope.launch { historyScroll.scrollToItem(0) }
                        historyNotice = null
                        historyOpen = true
                    },
                    enabled = ready != null,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("app-bill-history-entry")
                ) {
                    Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Geçmiş")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
        )
        when (val current = state) {
            PeopleGroupsAppState.Opening -> {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(Modifier.fillMaxWidth().weight(1f).testTag("app-bill-split-opening"),
                    contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Text("Kişi ve gruplar açılıyor…", Modifier.padding(16.dp))
                    }
                }
            }
            PeopleGroupsAppState.Unavailable -> {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    Modifier.fillMaxWidth().padding(20.dp).testTag("app-bill-split-unavailable"),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Kayıtlı kişi ve gruplar açılamadı. Kayıtlarını silmeden yeniden dene.",
                        color = MaterialTheme.colorScheme.error)
                    Button(model::retryOpening, Modifier.heightIn(min = 48.dp).testTag("app-bill-split-retry")) {
                        Text("Yeniden dene")
                    }
                }
            }
            is PeopleGroupsAppState.Ready -> {
                PrimaryTabRow(
                    selectedTabIndex = mode.ordinal,
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    Tab(selected = mode == SplitMode.EQUAL, onClick = { mode = SplitMode.EQUAL },
                        text = { Text("Eşit Bölüştür", textAlign = TextAlign.Center) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("app-split-mode-equal"))
                    Tab(selected = mode == SplitMode.ITEMS, onClick = { mode = SplitMode.ITEMS },
                        text = { Text("Ürün Bazlı Bölüştür", textAlign = TextAlign.Center) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("app-split-mode-items"))
                }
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
