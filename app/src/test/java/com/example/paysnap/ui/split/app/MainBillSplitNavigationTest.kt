package com.example.paysnap.ui.split.app

import com.example.paysnap.AppScreen
import com.example.paysnap.MainNavigationViewModel
import com.example.paysnap.domain.model.ParsedReceipt
import org.junit.Assert.*
import org.junit.Test

class MainBillSplitNavigationTest {
    @Test fun scannerOpensEqualSplit() {
        val navigation = MainNavigationViewModel()
        assertEquals(AppScreen.Scanner, navigation.currentScreen.value)
        navigation.navigateToBillSplit()
        assertEquals(AppScreen.BillSplit, navigation.currentScreen.value)
    }

    @Test fun splitReturnsToScanner() {
        val navigation = MainNavigationViewModel()
        navigation.navigateToBillSplit()
        navigation.navigateToScanner()
        assertEquals(AppScreen.Scanner, navigation.currentScreen.value)
    }

    @Test fun repeatedEntryKeepsOneDestinationInsteadOfInventingAStack() {
        val navigation = MainNavigationViewModel()
        navigation.navigateToBillSplit()
        val destination = navigation.currentScreen.value
        navigation.navigateToBillSplit()
        assertSame(destination, navigation.currentScreen.value)
    }

    @Test fun managementAndSplitCanBeVisitedIndependentlyThroughScanner() {
        val navigation = MainNavigationViewModel()
        navigation.navigateToPeopleGroups()
        assertEquals(AppScreen.PeopleGroups, navigation.currentScreen.value)
        navigation.navigateToScanner()
        navigation.navigateToBillSplit()
        assertEquals(AppScreen.BillSplit, navigation.currentScreen.value)
        navigation.navigateToScanner()
        navigation.navigateToPeopleGroups()
        assertEquals(AppScreen.PeopleGroups, navigation.currentScreen.value)
    }

    @Test fun receiptIdentityAndImageSurviveTheExistingVerificationContract() {
        val navigation = MainNavigationViewModel()
        val receipt = ParsedReceipt(merchantName = "7.2 Navigation Fişi", detectedTotalKurus = 10000L)
        navigation.navigateToBillSplit()
        navigation.navigateToScanner()
        navigation.navigateToVerification(receipt, "content://test/receipt")
        val screen = navigation.currentScreen.value as AppScreen.Verification
        assertSame(receipt, screen.receipt)
        assertEquals("content://test/receipt", screen.imageUriString)
        navigation.navigateToScanner()
        assertEquals(AppScreen.Scanner, navigation.currentScreen.value)
    }

    @Test fun enteringSplitDoesNotCarryAReceiptOrFinancialResultIntoNavigation() {
        val navigation = MainNavigationViewModel()
        navigation.navigateToVerification(ParsedReceipt(merchantName = "Ayrı fiş akışı"), null)
        navigation.navigateToScanner()
        navigation.navigateToBillSplit()
        assertSame(AppScreen.BillSplit, navigation.currentScreen.value)
        navigation.navigateToScanner()
        navigation.navigateToBillSplit()
        assertSame(AppScreen.BillSplit, navigation.currentScreen.value)
    }
}
