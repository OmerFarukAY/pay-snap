package com.omerfarukay.paysnap.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens

/**
 * Exact 1:1 Android Material 3 bottom navigation screen mirroring
 * lib/core/widgets/main_navigation_screen.dart.
 */
@Composable
fun MainNavigationScreen(
    groupsTab: @Composable () -> Unit,
    settingsTab: @Composable () -> Unit,
) {
    var currentIndex by rememberSaveable { mutableIntStateOf(0) }
    val colors = DenkThemeTokens.colors

    Scaffold(
        containerColor = colors.bg,
        bottomBar = {
            NavigationBar(
                containerColor = colors.surface,
            ) {
                NavigationBarItem(
                    selected = currentIndex == 0,
                    onClick = { currentIndex = 0 },
                    icon = {
                        Icon(
                            imageVector = if (currentIndex == 0) Icons.Rounded.Group else Icons.Outlined.Group,
                            contentDescription = stringResource(R.string.nav_groups),
                        )
                    },
                    label = { Text(text = stringResource(R.string.nav_groups)) },
                )
                NavigationBarItem(
                    selected = currentIndex == 1,
                    onClick = { currentIndex = 1 },
                    icon = {
                        Icon(
                            imageVector = if (currentIndex == 1) Icons.Rounded.Settings else Icons.Outlined.Settings,
                            contentDescription = stringResource(R.string.settings_title),
                        )
                    },
                    label = { Text(text = stringResource(R.string.settings_title)) },
                )
            }
        },
    ) { innerPadding ->
        val bottomPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding())
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottomPadding)
                .consumeWindowInsets(bottomPadding),
        ) {
            if (currentIndex == 0) {
                groupsTab()
            } else {
                settingsTab()
            }
        }
    }
}
