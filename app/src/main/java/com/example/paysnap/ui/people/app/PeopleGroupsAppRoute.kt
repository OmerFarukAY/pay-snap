package com.example.paysnap.ui.people.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.paysnap.ui.people.PeopleErrorMessage
import com.example.paysnap.ui.people.integration.PeopleGroupsContent

/** One entry in the existing scanner Scaffold; no replacement navigation system. */
@Composable
fun PeopleGroupsHomeEntry(onOpen: () -> Unit) {
    Surface {
        Box(Modifier.fillMaxWidth().statusBarsPadding()) {
            OutlinedButton(
                onClick = onOpen,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                    .fillMaxWidth().heightIn(min = 48.dp).testTag("app-people-groups-entry")
            ) {
                Icon(Icons.Default.Group, contentDescription = null)
                Text("Kişiler ve Gruplar", Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
fun PeopleGroupsAppRoute(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val applicationContext = LocalContext.current.applicationContext
    val factory = remember(applicationContext) { PeopleGroupsAppViewModel.factory(applicationContext) }
    val model: PeopleGroupsAppViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)
    Column(modifier.fillMaxSize().testTag("app-people-groups-route")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("app-people-groups-back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Ana ekrana dön")
            }
            Text("Kişiler ve Gruplar", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).padding(vertical = 12.dp).semantics { heading() })
        }
        when (val current = state) {
            PeopleGroupsAppState.Opening -> Box(
                Modifier.fillMaxWidth().weight(1f).testTag("app-people-groups-opening"),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Text("Kişiler ve gruplar yükleniyor…", Modifier.padding(16.dp))
                }
            }
            PeopleGroupsAppState.Unavailable -> Column(
                Modifier.fillMaxWidth().padding(20.dp).testTag("app-people-groups-unavailable"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PeopleErrorMessage("Kişiler ve gruplar açılamadı. Kayıtlarını silmeden yeniden dene.")
                Button(onClick = model::retryOpening, modifier = Modifier.testTag("app-people-groups-retry")) {
                    Text("Yeniden dene")
                }
            }
            is PeopleGroupsAppState.Ready -> PeopleGroupsContent(current.coordinator, Modifier.weight(1f))
        }
    }
}
