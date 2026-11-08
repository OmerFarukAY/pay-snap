package com.example.paysnap.ui.split.app

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.paysnap.ui.split.BillSplitUiState
import com.example.paysnap.ui.split.rememberBillSplitUiState
import com.example.paysnap.ui.split.items.ItemSplitUiState
import com.example.paysnap.ui.split.items.rememberItemSplitUiState
import com.example.paysnap.ui.split.receipt.ReceiptImportSession

internal enum class SplitMode { EQUAL, ITEMS }

/** Root-owned RAM workspace: leaving for scanner/verification must not discard a valid result. */
class BillSplitWorkspace internal constructor(
    internal val equal: MutableState<BillSplitUiState>,
    internal val items: MutableState<ItemSplitUiState>,
    internal val mode: MutableState<SplitMode>,
    internal val imports: MutableState<ReceiptImportSession>,
    internal val history: MutableState<Boolean>,
    internal val detail: MutableState<String?>,
    internal val notice: MutableState<String?>
) {
    /** The explicit independent home entry keeps its existing fresh, equal-split behavior. */
    fun startIndependent() {
        equal.value = BillSplitUiState.empty()
        items.value = ItemSplitUiState.empty()
        mode.value = SplitMode.EQUAL
        imports.value = ReceiptImportSession.empty()
        history.value = false; detail.value = null; notice.value = null
    }
}

/** Existing draft savers are reused; results stay in RAM and no receipt payload is duplicated. */
@Composable
fun rememberBillSplitWorkspace(): BillSplitWorkspace {
    val equal = rememberBillSplitUiState()
    val items = rememberItemSplitUiState()
    val mode = rememberSaveable { mutableStateOf(SplitMode.EQUAL) }
    val imports = rememberSaveable(stateSaver = listSaver<ReceiptImportSession, String>(
        save = { it.saveDraft() }, restore = { ReceiptImportSession.restoreDraft(it) }
    )) { mutableStateOf(ReceiptImportSession.empty()) }
    val history = rememberSaveable { mutableStateOf(false) }
    val detail = rememberSaveable { mutableStateOf<String?>(null) }
    val notice = rememberSaveable { mutableStateOf<String?>(null) }
    return remember { BillSplitWorkspace(equal, items, mode, imports, history, detail, notice) }
}
