package com.example.paysnap.ui.people.integration

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.paysnap.ui.groups.GroupManagementScreen
import com.example.paysnap.ui.people.PeopleErrorMessage
import com.example.paysnap.ui.people.PeopleManagementScreen

/**
 * B-only integration entry. The caller owns coordinator lifetime and the database separately.
 * Collects while composed; this is not an application route or a database factory.
 */
@Composable
fun PeopleGroupsContent(coordinator: PeopleGroupsCoordinator, modifier: Modifier = Modifier) {
    // A replacement holder reloads disk and must not inherit another holder's pending latch.
    // A retained holder keeps the same key, so its ordinary saveable UI state can be restored.
    key(coordinator.uiSessionId) { PeopleGroupsSessionContent(coordinator, modifier) }
}

@Composable
private fun PeopleGroupsSessionContent(coordinator: PeopleGroupsCoordinator, modifier: Modifier) {
    val state by coordinator.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val screenState = rememberSaveableStateHolder()
    Column(modifier.fillMaxSize()) {
        PrimaryTabRow(
            selectedTabIndex = selected,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Tab(selected == 0, onClick = { selected = 0 }, text = { Text("Kişiler") },
                modifier = Modifier.heightIn(min = 48.dp).testTag("integration-people-tab"))
            Tab(selected == 1, onClick = { selected = 1 }, text = { Text("Gruplar") },
                modifier = Modifier.heightIn(min = 48.dp).testTag("integration-groups-tab"))
        }
        state.problem?.let { PeopleErrorMessage(it.message) }
        screenState.SaveableStateProvider(selected) {
            if (selected == 0) PeopleManagementScreen(
                state.peopleUi, coordinator::setPeopleQuery, coordinator::setPeopleFilter,
                onAddPerson = { coordinator.addPerson(it) },
                onRenamePerson = { id, name -> coordinator.renamePerson(id, name) },
                onSetPersonActive = { id, active -> coordinator.setPersonActive(id, active) },
                onRetry = { coordinator.reload() }, modifier = Modifier.weight(1f)
            ) else GroupManagementScreen(
                state.groupsUi, coordinator::setGroupQuery,
                onCreateGroup = { name, ids -> coordinator.createGroup(name, ids) },
                onRenameGroup = { id, name -> coordinator.renameGroup(id, name) },
                onSetGroupMembers = { id, ids -> coordinator.setGroupMembers(id, ids) },
                onDeleteGroup = { coordinator.deleteGroup(it) },
                onRetry = { coordinator.reload() }, modifier = Modifier.weight(1f)
            )
        }
    }
}
