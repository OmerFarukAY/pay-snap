package com.example.paysnap.ui.people

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp

@Composable
internal fun PersonNameDialog(
    person: PersonUiModel?,
    busy: Boolean,
    failed: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var name by rememberSaveable(person?.id) { mutableStateOf(person?.displayName.orEmpty()) }
    var attempted by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val validationError = if (attempted) personNameError(name) else null
    fun submit() {
        if (busy) return
        attempted = true
        if (personNameError(name) == null) onSubmit(name)
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        modifier = Modifier.imePadding().testTag("person-name-dialog"),
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (person == null) "Yeni kişi" else "Kişiyi düzenle") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (person == null) "Hesabı birlikte paylaşacağın kişinin adını yaz." else "Yeni ad, aynı kişinin hesabında görünür.")
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    enabled = !busy,
                    label = { Text("Kişi adı") },
                    singleLine = true,
                    isError = validationError != null,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("person-name-input")
                )
                if (validationError != null) PeopleErrorMessage(validationError)
                if (failed) PeopleErrorMessage("İşlem tamamlanamadı. Adı kontrol edip yeniden dene.")
            }
        },
        confirmButton = {
            TextButton(
                onClick = { submit() },
                enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp).testTag("person-save")
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(18.dp))
                    Text("Sonuç bekleniyor", modifier = Modifier.padding(start = 8.dp))
                } else Text("Kaydet")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Vazgeç") }
        }
    )
}

@Composable
internal fun DeactivatePersonDialog(person: PersonUiModel, busy: Boolean, failed: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        modifier = Modifier.imePadding().testTag("person-deactivate-dialog"),
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("${person.displayName} pasifleştirilsin mi?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Bu kişi kayıtlı gruplarda kalır. Pasif üye bulunan gruplarda yeni hesap açmak için kişiyi yeniden etkinleştirmek veya gruptan çıkarmak gerekir.")
                if (failed) PeopleErrorMessage("İşlem tamamlanamadı. Yeniden deneyebilirsin.")
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp).testTag("confirm-deactivate")
            ) { Text("Pasifleştir") }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Vazgeç") }
        }
    )
}

@Composable
internal fun PeopleErrorMessage(message: String) {
    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
        Text(message, color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(12.dp).semantics { error(message); liveRegion = LiveRegionMode.Assertive })
    }
}
