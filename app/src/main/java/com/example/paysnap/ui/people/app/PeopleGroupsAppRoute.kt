package com.example.paysnap.ui.people.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeopleGroupsAppRoute(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val applicationContext = LocalContext.current.applicationContext
    val factory = remember(applicationContext) { PeopleGroupsAppViewModel.factory(applicationContext) }
    val model: PeopleGroupsAppViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)
    Column(modifier.fillMaxSize().testTag("app-people-groups-route")) {
        TopAppBar(
            title = {
                Text(
                    "Kişiler ve Gruplar",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() }
                )
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
        )
        when (val current = state) {
            PeopleGroupsAppState.Opening -> {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(
                    Modifier.fillMaxWidth().weight(1f).testTag("app-people-groups-opening"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Text("Kişiler ve gruplar yükleniyor…", Modifier.padding(16.dp))
                    }
                }
            }
            PeopleGroupsAppState.Unavailable -> {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    Modifier.fillMaxWidth().padding(20.dp).testTag("app-people-groups-unavailable"),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PeopleErrorMessage("Kişiler ve gruplar açılamadı. Kayıtlarını silmeden yeniden dene.")
                    Button(
                        onClick = model::retryOpening,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("app-people-groups-retry")
                    ) {
                        Text("Yeniden dene")
                    }
                }
            }
            is PeopleGroupsAppState.Ready -> PeopleGroupsContent(current.coordinator, Modifier.weight(1f))
        }
    }
}
