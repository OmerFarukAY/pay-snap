package com.example.paysnap.ui.people.app

import com.example.paysnap.AppScreen
import com.example.paysnap.MainNavigationViewModel
import com.example.paysnap.domain.model.ParsedReceipt
import org.junit.Assert.*
import org.junit.Test

class MainNavigationIntegrationTest {
    @Test fun launcherStillStartsAtScannerAndManagementReturnsThere() {
        val navigation = MainNavigationViewModel()
        assertEquals(AppScreen.Scanner, navigation.currentScreen.value)
        navigation.navigateToPeopleGroups()
        assertEquals(AppScreen.PeopleGroups, navigation.currentScreen.value)
        navigation.navigateToScanner()
        assertEquals(AppScreen.Scanner, navigation.currentScreen.value)
    }

    @Test fun existingReceiptAndImageHandoffRemainIntact() {
        val navigation = MainNavigationViewModel()
        val receipt = ParsedReceipt(merchantName = "Örnek Mekan", detectedTotalKurus = 100L)
        val image = "content://fixture/receipt"
        navigation.navigateToVerification(receipt, image)
        val screen = navigation.currentScreen.value as AppScreen.Verification
        assertSame(receipt, screen.receipt)
        assertEquals(image, screen.imageUriString)
        navigation.navigateToScanner()
        assertEquals(AppScreen.Scanner, navigation.currentScreen.value)
    }

    @Test fun returningFromManagementDoesNotReplaceTheExistingVerificationRoute() {
        val navigation = MainNavigationViewModel()
        navigation.navigateToPeopleGroups()
        navigation.navigateToScanner()
        val receipt = ParsedReceipt(merchantName = "Yeni Fiş")
        navigation.navigateToVerification(receipt, null)
        val screen = navigation.currentScreen.value as AppScreen.Verification
        assertSame(receipt, screen.receipt)
        assertNull(screen.imageUriString)
    }
}
