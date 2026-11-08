package com.example.paysnap.ui.split.receipt

import androidx.compose.material3.*
import androidx.compose.runtime.*

/** Root feedback covers adapter failures and lost payloads without changing A's verification UI. */
@Composable
fun ReceiptHandoffFeedback(state: ReceiptHandoffState, onRetry: () -> Unit, onDismiss: () -> Unit) {
    val host = remember { SnackbarHostState() }
    val retry by rememberUpdatedState(onRetry)
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(state.notice, state.canRetry) {
        state.notice?.let {
            val result = host.showSnackbar(it, actionLabel = if (state.canRetry) "Yeniden dene" else "Kapat",
                withDismissAction = true, duration = SnackbarDuration.Indefinite)
            if (result == SnackbarResult.ActionPerformed && state.canRetry) retry() else dismiss()
        }
    }
    SnackbarHost(host)
}
