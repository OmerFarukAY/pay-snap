package com.omerfarukay.paysnap

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omerfarukay.paysnap.core.theme.AppThemeMode
import com.omerfarukay.paysnap.features.auth.presentation.AuthViewModel
import com.omerfarukay.paysnap.widget.WidgetActions
import dagger.hilt.android.AndroidEntryPoint

data class PendingWidgetCommand(
    val action: String,
    val groupId: String?,
    val nonce: Long = System.nanoTime(),
)

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private val pendingWidgetCommand = mutableStateOf<PendingWidgetCommand?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureWidgetCommand(intent)

        setContent {
            val authViewModel: AuthViewModel = hiltViewModel()
            val authState by authViewModel.uiState.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val isDark = when (authState.themeMode) {
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
                AppThemeMode.SYSTEM -> systemDark
            }

            val view = LocalView.current
            DisposableEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                )
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !isDark
                insetsController.isAppearanceLightNavigationBars = !isDark
                onDispose {}
            }

            PaySnapApp(
                authViewModel = authViewModel,
                widgetCommand = pendingWidgetCommand.value,
                onWidgetCommandConsumed = { pendingWidgetCommand.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureWidgetCommand(intent)
    }

    private fun captureWidgetCommand(intent: Intent?) {
        val action = intent?.getStringExtra(WidgetActions.EXTRA_ACTION) ?: return
        val groupId = intent.getStringExtra(WidgetActions.EXTRA_GROUP_ID)
        pendingWidgetCommand.value = PendingWidgetCommand(action = action, groupId = groupId)
        intent.removeExtra(WidgetActions.EXTRA_ACTION)
        intent.removeExtra(WidgetActions.EXTRA_GROUP_ID)
    }
}
