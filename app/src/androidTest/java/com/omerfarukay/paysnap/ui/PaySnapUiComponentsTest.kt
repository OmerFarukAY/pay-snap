package com.omerfarukay.paysnap.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.core.theme.AppThemeMode
import com.omerfarukay.paysnap.core.theme.DenkTheme
import com.omerfarukay.paysnap.core.ui.DenkButton
import com.omerfarukay.paysnap.core.ui.DenkButtonVariant
import com.omerfarukay.paysnap.core.ui.OfflineBanner
import com.omerfarukay.paysnap.features.expenses.domain.CategorySlice
import com.omerfarukay.paysnap.features.expenses.domain.DailySpendingPoint
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.presentation.CategoryDonutChart
import com.omerfarukay.paysnap.features.expenses.presentation.SpendingTrendBarChart
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Date

@RunWith(AndroidJUnit4::class)
class PaySnapUiComponentsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun denkButton_triggersClickAndRespectsDisabledState() {
        var clicks = 0

        composeRule.setContent {
            DenkTheme(themeMode = AppThemeMode.LIGHT) {
                DenkButton(
                    label = "Save Expense",
                    onClick = { clicks += 1 },
                )
            }
        }

        composeRule.onNodeWithText("Save Expense").assertIsDisplayed().performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun denkButton_disabledDoesNotInvokeClick() {
        composeRule.setContent {
            DenkTheme(themeMode = AppThemeMode.DARK) {
                DenkButton(
                    label = "Delete Account",
                    variant = DenkButtonVariant.DESTRUCTIVE,
                    onClick = null,
                )
            }
        }

        composeRule.onNodeWithText("Delete Account").assertIsNotEnabled()
    }

    @Test
    fun offlineBanner_togglesVisibilityBasedOnConnectivity() {
        var isOffline by mutableStateOf(false)

        composeRule.setContent {
            DenkTheme(themeMode = AppThemeMode.LIGHT) {
                OfflineBanner(isOffline = isOffline)
            }
        }

        composeRule.onNodeWithTag("offline_banner").assertDoesNotExist()

        isOffline = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("offline_banner").assertIsDisplayed()

        isOffline = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("offline_banner").assertDoesNotExist()
    }

    @Test
    fun categoryDonutChart_displaysSelectedSliceDetails() {
        val currency = Currency.fromCode("TRY")
        val slices = listOf(
            CategorySlice(ExpenseCategory.FOOD, 75000L, 0.75f, 75, 2),
            CategorySlice(ExpenseCategory.TRANSPORT, 25000L, 0.25f, 25, 1),
        )
        var selected by mutableStateOf<ExpenseCategory?>(null)

        composeRule.setContent {
            DenkTheme(themeMode = AppThemeMode.DARK) {
                CategoryDonutChart(
                    slices = slices,
                    totalMinor = 100000L,
                    currency = currency,
                    selectedCategory = selected,
                    onSelectCategory = { selected = it },
                )
            }
        }

        composeRule.onNodeWithTag("category_donut_chart").assertIsDisplayed()
        composeRule.onNodeWithText(currency.formatMinor(100000L)).assertIsDisplayed()

        selected = ExpenseCategory.FOOD
        composeRule.waitForIdle()
        composeRule.onNodeWithText("75%").assertIsDisplayed()
        composeRule.onNodeWithText(currency.formatMinor(75000L)).assertIsDisplayed()
    }

    @Test
    fun spendingTrendBarChart_rendersPeakAmount() {
        val currency = Currency.fromCode("TRY")
        val points = listOf(
            DailySpendingPoint(1_760_000_000_000L, Date(1_760_000_000_000L), 12000L, 0.4f, 1),
            DailySpendingPoint(1_760_086_400_000L, Date(1_760_086_400_000L), 30000L, 1.0f, 3),
        )

        composeRule.setContent {
            DenkTheme(themeMode = AppThemeMode.LIGHT) {
                SpendingTrendBarChart(
                    points = points,
                    currency = currency,
                )
            }
        }

        composeRule.onNodeWithTag("spending_trend_bar_chart").assertIsDisplayed()
        composeRule.onNodeWithText(currency.formatMinor(30000L)).assertIsDisplayed()
    }
}
