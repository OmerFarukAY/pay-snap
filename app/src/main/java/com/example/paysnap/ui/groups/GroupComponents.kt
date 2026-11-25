package com.example.paysnap.ui.groups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paysnap.ui.people.PersonUiModel
import com.example.paysnap.ui.people.avatarColorIndex
import com.example.paysnap.ui.people.personInitials
import com.example.paysnap.ui.theme.paySnapColors

internal const val INACTIVE_GROUP_WARNING = "Bu grupta pasif kişi var. Yeni hesap için kişiyi etkinleştirmen veya gruptan çıkarman gerekir."

@Composable
internal fun GroupPersonAvatar(person: PersonUiModel, small: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val palette = listOf(
        colors.primaryContainer to colors.onPrimaryContainer,
        colors.secondaryContainer to colors.onSecondaryContainer,
        colors.tertiaryContainer to colors.onTertiaryContainer,
        colors.surfaceContainerHigh to colors.onSurface,
        colors.inverseSurface to colors.inverseOnSurface,
        colors.surfaceVariant to colors.onSurfaceVariant
    )
    val pair = palette[avatarColorIndex(person.id)]
    Box(Modifier.size(if (small) 32.dp else 40.dp).background(pair.first, CircleShape).clearAndSetSemantics {},
        contentAlignment = Alignment.Center) {
        Text(personInitials(person.displayName), color = pair.second,
            style = if (small) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleSmall)
    }
}

@Composable
internal fun GroupCard(
    group: GroupUiModel,
    peopleById: Map<String, PersonUiModel>,
    enabled: Boolean,
    onRename: () -> Unit,
    onMembers: () -> Unit,
    onDelete: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val members = group.memberIds.map { peopleById.getValue(it) }
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("group-${group.id}")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(group.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${members.size} üye", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box {
                    IconButton(onClick = { menu = true }, enabled = enabled,
                        modifier = Modifier.size(48.dp).testTag("group-menu-${group.id}")) {
                        Icon(Icons.Default.MoreVert, contentDescription = "${group.name} grubu için seçenekler")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Adı değiştir") }, enabled = enabled,
                            onClick = { menu = false; onRename() })
                        DropdownMenuItem(text = { Text("Üyeleri yönet") }, enabled = enabled,
                            onClick = { menu = false; onMembers() })
                        DropdownMenuItem(text = { Text("Grubu sil", color = MaterialTheme.colorScheme.error) }, enabled = enabled,
                            onClick = { menu = false; onDelete() })
                    }
                }
            }
            if (members.isEmpty()) Text("Henüz üye yok", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    members.take(3).forEach { GroupPersonAvatar(it, small = true) }
                    if (members.size > 3) Text("+${members.size - 3}", style = MaterialTheme.typography.labelLarge)
                }
                Text(members.take(3).joinToString(", ") { it.displayName } + if (members.size > 3) " ve diğerleri" else "",
                    style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (members.any { !it.isActive }) {
                val paySnapColors = MaterialTheme.paySnapColors
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = paySnapColors.warningContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = paySnapColors.warning,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            INACTIVE_GROUP_WARNING,
                            style = MaterialTheme.typography.bodySmall,
                            color = paySnapColors.onWarningContainer,
                            modifier = Modifier.testTag("group-inactive-${group.id}")
                        )
                    }
                }
            }
            TextButton(onClick = onMembers, enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp).testTag("group-members-${group.id}")) { Text("Üyeleri yönet") }
        }
    }
}

@Composable
internal fun GroupEmptyState(title: String, message: String, tag: String) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(Icons.Default.Group, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center)
    }
}
