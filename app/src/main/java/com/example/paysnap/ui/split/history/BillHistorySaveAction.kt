package com.example.paysnap.ui.split.history

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun BillHistorySaveAction(
    request: BillHistorySaveRequest?,
    saver: BillHistorySaver?,
    tag: String,
    isSecondary: Boolean = false
) {
    val flow = remember(request?.calculation, saver) { request?.let { saver?.stateFor(it) } }
    val status = flow?.collectAsState()?.value ?: BillHistorySaveStatus.Idle
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val onClick = {
        keyboard?.hide(); focus.clearFocus()
        if (request != null) saver?.save(request)
    }
    val enabled = request != null && saver != null && status != BillHistorySaveStatus.Saving && status !is BillHistorySaveStatus.Saved
    val buttonModifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag)
    val buttonContent: @Composable RowScope.() -> Unit = {
        if (status == BillHistorySaveStatus.Saving) {
            CircularProgressIndicator(Modifier.size(20.dp).testTag("$tag-loading"), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(when (status) {
            BillHistorySaveStatus.Saving -> "Kaydediliyor…"
            is BillHistorySaveStatus.Saved -> "Kaydedildi"
            is BillHistorySaveStatus.Failed -> "Kaydetmeyi yeniden dene"
            else -> "Hesabı Kaydet"
        })
    }
    if (isSecondary) {
        FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(14.dp),
            modifier = buttonModifier,
            content = buttonContent
        )
    } else {
        Button(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(14.dp),
            modifier = buttonModifier,
            content = buttonContent
        )
    }
    when (status) {
        is BillHistorySaveStatus.Saved -> Text("Hesap kaydedildi", Modifier.testTag("$tag-success")
            .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall)
        is BillHistorySaveStatus.Failed -> Text(status.message, Modifier.testTag("$tag-error")
            .semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall)
        else -> Unit
    }
}
