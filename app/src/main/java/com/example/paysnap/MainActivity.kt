package com.example.paysnap

import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.paysnap.domain.model.ConfirmedReceipt
import com.example.paysnap.domain.model.ParsedReceipt
import com.example.paysnap.ui.scanner.ReceiptScannerScreen
import com.example.paysnap.ui.people.app.PeopleGroupsAppRoute
import com.example.paysnap.ui.split.app.BillSplitAppRoute
import com.example.paysnap.ui.split.app.BillSplitHomeEntries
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
        val imageUriString: String?
    ) : AppScreen
}

class MainNavigationViewModel : ViewModel() {
    private val _currentScreen = MutableStateFlow<AppScreen>(AppScreen.Scanner)
    val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

    fun navigateToVerification(receipt: ParsedReceipt, imageUriString: String?) {
        _currentScreen.value = AppScreen.Verification(receipt, imageUriString)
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

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    topBar = {
                        if (currentScreen == AppScreen.Scanner) {
                            BillSplitHomeEntries(
                                onPeopleGroups = navViewModel::navigateToPeopleGroups,
                                onBillSplit = navViewModel::navigateToBillSplit
                            )
                        }
                    }
                ) { innerPadding ->
                    when (val screen = currentScreen) {
                        is AppScreen.Scanner -> {
                            ReceiptScannerScreen(
                                modifier = Modifier.padding(innerPadding),
                                onProceedToStep4 = { receipt, uriString ->
                                    navViewModel.navigateToVerification(receipt, uriString)
                                }
                            )
                        }

                        is AppScreen.PeopleGroups -> PeopleGroupsAppRoute(
                            onBack = navViewModel::navigateToScanner,
                            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)
                        )

                        is AppScreen.BillSplit -> BillSplitAppRoute(
                            onBack = navViewModel::navigateToScanner,
                            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)
                        )

                        is AppScreen.Verification -> {
                            BackHandler {
                                navViewModel.navigateToScanner()
                            }

                            ReceiptVerificationScreen(
                                initialReceipt = screen.receipt,
                                imageUriString = screen.imageUriString,
                                onNavigateBack = {
                                    navViewModel.navigateToScanner()
                                },
                                onConfirmHandoff = { confirmedReceipt: ConfirmedReceipt ->
                                    Log.d("PaySnap", "Handoff to Developer B: $confirmedReceipt")
                                    Toast.makeText(
                                        this,
                                        "Fiş onaylandı (${confirmedReceipt.items.size} kalem, ${confirmedReceipt.formattedCalculatedTotal}). Geliştirici B'ye aktarıldı!",
                                        Toast.LENGTH_LONG
                                    ).show()
                                },
                                modifier = Modifier.padding(innerPadding)
                            )
                        }
                    }
                }
            }
        }
    }
}
