package com.example.paysnap

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.paysnap.domain.model.ConfirmedReceipt
import com.example.paysnap.domain.model.ParsedReceipt
import com.example.paysnap.ui.scanner.ReceiptScannerScreen
import com.example.paysnap.ui.people.app.PeopleGroupsAppRoute
import com.example.paysnap.ui.split.app.BillSplitAppRoute
import com.example.paysnap.ui.split.app.rememberBillSplitWorkspace
import com.example.paysnap.ui.split.receipt.ReceiptHandoffViewModel
import com.example.paysnap.ui.split.receipt.ReceiptHandoffFeedback
import java.util.UUID
import com.example.paysnap.ui.theme.PaySnapTheme
import com.example.paysnap.ui.verification.ReceiptVerificationScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface AppScreen {
    data object Scanner : AppScreen
    data object PeopleGroups : AppScreen
    data object BillSplit : AppScreen
    data class Verification(
        val receipt: ParsedReceipt,
        val imageUriString: String?,
        val autoTriggerAi: Boolean = false,
        val handoffEventId: String = UUID.randomUUID().toString()
    ) : AppScreen
}

class MainNavigationViewModel : ViewModel() {
    private val _currentScreen = MutableStateFlow<AppScreen>(AppScreen.Scanner)
    val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

    fun navigateToVerification(receipt: ParsedReceipt, imageUriString: String?, autoTriggerAi: Boolean = false) {
        _currentScreen.value = AppScreen.Verification(receipt, imageUriString, autoTriggerAi)
    }

    fun navigateToScanner() {
        _currentScreen.value = AppScreen.Scanner
    }

    fun navigateToPeopleGroups() {
        _currentScreen.value = AppScreen.PeopleGroups
    }

    fun navigateToBillSplit() {
        _currentScreen.value = AppScreen.BillSplit
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PaySnapTheme {
                val navViewModel: MainNavigationViewModel = viewModel()
                val currentScreen by navViewModel.currentScreen.collectAsStateWithLifecycle()
                val handoff: ReceiptHandoffViewModel = viewModel()
                val handoffState by handoff.state.collectAsStateWithLifecycle()
                val splitWorkspace = rememberBillSplitWorkspace()

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = { ReceiptHandoffFeedback(handoffState,
                        onRetry = { if (handoff.retry()) navViewModel.navigateToBillSplit() },
                        onDismiss = handoff::dismissNotice) },
                    bottomBar = {
                        if (currentScreen !is AppScreen.Verification) {
                            Column {
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 0.dp
                                ) {
                                    val scannerSelected = currentScreen is AppScreen.Scanner
                                    NavigationBarItem(
                                        selected = scannerSelected,
                                        onClick = navViewModel::navigateToScanner,
                                        icon = {
                                            Icon(
                                                imageVector = if (scannerSelected) Icons.Filled.DocumentScanner else Icons.Outlined.DocumentScanner,
                                                contentDescription = null
                                            )
                                        },
                                        label = { Text("Tara") },
                                        modifier = Modifier.testTag("app-scanner-entry")
                                    )
                                    val splitSelected = currentScreen is AppScreen.BillSplit
                                    NavigationBarItem(
                                        selected = splitSelected,
                                        onClick = {
                                            if (currentScreen !is AppScreen.BillSplit) {
                                                splitWorkspace.startIndependent()
                                                navViewModel.navigateToBillSplit()
                                            }
                                        },
                                        icon = {
                                            Icon(
                                                imageVector = if (splitSelected) Icons.AutoMirrored.Filled.ReceiptLong else Icons.AutoMirrored.Outlined.ReceiptLong,
                                                contentDescription = null
                                            )
                                        },
                                        label = { Text("Bölüştür") },
                                        modifier = Modifier.testTag("app-bill-split-entry")
                                    )
                                    val peopleSelected = currentScreen is AppScreen.PeopleGroups
                                    NavigationBarItem(
                                        selected = peopleSelected,
                                        onClick = navViewModel::navigateToPeopleGroups,
                                        icon = {
                                            Icon(
                                                imageVector = if (peopleSelected) Icons.Filled.Group else Icons.Outlined.Group,
                                                contentDescription = null
                                            )
                                        },
                                        label = { Text("Kişiler") },
                                        modifier = Modifier.testTag("app-people-groups-entry")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    val bottomBarPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding())
                    when (val screen = currentScreen) {
                        is AppScreen.Scanner -> {
                            ReceiptScannerScreen(
                                modifier = Modifier.padding(bottomBarPadding).consumeWindowInsets(bottomBarPadding),
                                onProceedToStep4 = { receipt, uriString, autoTriggerAi ->
                                    navViewModel.navigateToVerification(receipt, uriString, autoTriggerAi)
                                }
                            )
                        }

                        is AppScreen.PeopleGroups -> PeopleGroupsAppRoute(
                            onBack = navViewModel::navigateToScanner,
                            modifier = Modifier.padding(bottomBarPadding).consumeWindowInsets(bottomBarPadding)
                        )

                        is AppScreen.BillSplit -> BillSplitAppRoute(
                            onBack = navViewModel::navigateToScanner,
                            workspace = splitWorkspace,
                            receiptDelivery = handoffState.pending,
                            onReceiptDeliveryHandled = handoff::handled,
                            modifier = Modifier.padding(bottomBarPadding).consumeWindowInsets(bottomBarPadding)
                        )

                        is AppScreen.Verification -> {
                            BackHandler {
                                navViewModel.navigateToScanner()
                            }

                            ReceiptVerificationScreen(
                                // A new scan must not reuse the previous verification editor.
                                viewModel = viewModel(key = "receipt-verification:${screen.handoffEventId}"),
                                initialReceipt = screen.receipt,
                                imageUriString = screen.imageUriString,
                                autoTriggerAi = screen.autoTriggerAi,
                                onNavigateBack = {
                                    navViewModel.navigateToScanner()
                                },
                                onConfirmHandoff = { confirmedReceipt: ConfirmedReceipt ->
                                    // Use only this verification event's final ConfirmedReceipt.
                                    if (navViewModel.currentScreen.value == screen &&
                                        handoff.confirm(screen.handoffEventId, confirmedReceipt)) {
                                        navViewModel.navigateToBillSplit()
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
