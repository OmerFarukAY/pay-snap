package com.example.paysnap.ui.split

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.paysnap.ui.theme.tabularNumbers

@Composable
internal fun SplitPersonChoice(id: String, name: String, selected: Boolean, duplicateName: Boolean, onSelect: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag("split-choice-$id")
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = onSelect)
            .semantics { stateDescription = if (selected) "Seçili kişi" else "Seçili değil" }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SplitAvatar(name)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            if (duplicateName) Text("Kimlik: $id", style = MaterialTheme.typography.bodySmall)
        }
        Checkbox(checked = selected, onCheckedChange = null)
    }
}

@Composable
internal fun SplitGroupChoice(id: String, name: String, count: Int, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).testTag("split-group-$id")
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .semantics { stateDescription = if (selected) "Seçili grup" else "Seçili değil" }
            .padding(8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected, onClick = null)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text("$count üye", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun SplitSelectedPerson(id: String, name: String, active: Boolean, duplicateName: Boolean, onRemove: (() -> Unit)?) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("split-selected-$id")
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SplitAvatar(name)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                if (duplicateName) Text("Kimlik: $id", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!active) Text("Pasif veya bulunamayan kişi", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (onRemove != null) IconButton(onClick = onRemove, modifier = Modifier.size(48.dp)
                .testTag("split-remove-$id")) { Icon(Icons.Default.Close, contentDescription = "$name kişisini seçimden kaldır") }
        }
    }
}

@Composable
internal fun SplitResultPerson(row: BillSplitResultRow, duplicateName: Boolean) {
    OutlinedCard(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("split-result-${row.personId}")
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            SplitAvatar(row.name)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(row.name, style = MaterialTheme.typography.titleMedium)
                if (duplicateName) Text("Kimlik: ${row.personId}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("split-result-identity-${row.personId}"))
                if (row.extraKurus) Text("Kalan kuruştan +1 kuruş", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(12.dp))
            Text(
                TurkishMoney.format(row.amountKurus),
                style = MaterialTheme.typography.titleLarge.tabularNumbers(),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("split-share-${row.personId}")
            )
        }
    }
}

@Composable
private fun SplitAvatar(name: String) {
    Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
        .clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Text(name.takeIf { it.isNotEmpty() }?.let { it.substring(0, it.offsetByCodePoints(0, 1)) }.orEmpty(),
            color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}
