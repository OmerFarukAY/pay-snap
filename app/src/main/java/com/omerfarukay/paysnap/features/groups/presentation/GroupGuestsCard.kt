package com.omerfarukay.paysnap.features.groups.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.errors.localizedErrorMessage
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.core.utils.ToastManager
import com.omerfarukay.paysnap.features.groups.domain.GuestParticipant
import com.omerfarukay.paysnap.features.groups.domain.GuestRoster
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun GroupGuestsCard(
    guests: List<GuestParticipant>,
    canManage: Boolean,
    onSave: suspend (String?, String) -> Unit,
    onArchive: suspend (String) -> Unit,
    onRestore: suspend (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var editDraft by remember { mutableStateOf<String?>(null) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var archiveTarget by remember { mutableStateOf<GuestParticipant?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun runChange(onSuccess: () -> Unit = {}, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                action()
                onSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ToastManager.showError(context.localizedErrorMessage(e))
            } finally {
                busy = false
            }
        }
    }

    DenkCard(padding = PaddingValues(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.guests_title), Modifier.weight(1f), style = AppTypography.H3)
                if (canManage) {
                    TextButton(enabled = !busy, onClick = {
                        editingId = null
                        editDraft = ""
                    }) { Text(stringResource(R.string.guest_add)) }
                }
            }
            guests.forEach { guest ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(guest.name, style = AppTypography.BodyMedium)
                        Text(
                            stringResource(if (guest.archived) R.string.guest_archived else R.string.guest_label),
                            style = AppTypography.BodySmall,
                        )
                    }
                    if (canManage && guest.archived) {
                        IconButton(enabled = !busy, onClick = {
                            runChange { onRestore(guest.id) }
                        }) {
                            Icon(Icons.Rounded.Unarchive, stringResource(R.string.guest_restore))
                        }
                    } else if (canManage) {
                        IconButton(enabled = !busy, onClick = {
                            editingId = guest.id
                            editDraft = guest.name
                        }) {
                            Icon(Icons.Rounded.Edit, stringResource(R.string.guest_edit))
                        }
                        IconButton(enabled = !busy && !com.omerfarukay.paysnap.BuildConfig.DENK_PERSONAL_PILOT, onClick = { archiveTarget = guest }) {
                            Icon(Icons.Rounded.Archive, stringResource(R.string.guest_archive))
                        }
                    }
                }
            }
        }
    }

    if (!canManage) return
    editDraft?.let { name ->
        AlertDialog(
            onDismissRequest = { if (!busy) editDraft = null },
            title = { Text(stringResource(if (editingId == null) R.string.guest_add else R.string.guest_edit)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { editDraft = it },
                    singleLine = true,
                    enabled = !busy,
                    label = { Text(stringResource(R.string.guest_name)) },
                    isError = name.isNotEmpty() && GuestRoster.validName(name) == null,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(enabled = !busy && GuestRoster.validName(name) != null, onClick = {
                    val id = editingId
                    runChange(onSuccess = { editDraft = null }) { onSave(id, name) }
                }) { Text(stringResource(R.string.common_save)) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { editDraft = null }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }
    archiveTarget?.let { guest ->
        AlertDialog(
            onDismissRequest = { if (!busy) archiveTarget = null },
            title = { Text(stringResource(R.string.guest_archive)) },
            text = { Text(stringResource(R.string.guest_archive_notice)) },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    runChange(onSuccess = { archiveTarget = null }) { onArchive(guest.id) }
                }) { Text(stringResource(R.string.common_confirm)) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { archiveTarget = null }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }
}
