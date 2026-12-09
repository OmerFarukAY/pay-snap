package com.omerfarukay.paysnap.features.expenses

import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.GroupAnalyticsCalculator
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Date

class GroupAnalyticsCalculatorTest {

    private fun dateAt(year: Int, month: Int, day: Int, hour: Int = 12): Date {
        return Calendar.getInstance().apply {
            set(year, month - 1, day, hour, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.time
    }

    private fun expense(
        id: String,
        category: ExpenseCategory,
        totalMinor: Long,
        currency: String = "TRY",
        date: Date = dateAt(2026, 5, 10),
    ): ExpenseModel = ExpenseModel(
        id = id,
        groupId = "g1",
        title = "Item $id",
        category = category,
        currency = currency,
        totalMinor = totalMinor,
        date = date,
        splitMethod = SplitMethod.EQUAL,
        payers = mapOf("u1" to totalMinor),
        participants = listOf("u1", "u2"),
        splits = mapOf("u1" to totalMinor / 2, "u2" to totalMinor - totalMinor / 2),
        createdBy = "u1",
        createdAt = date,
        updatedAt = date,
    )

    @Test
    fun emptyExpenses_returnsEmptySnapshot() {
        val snapshot = GroupAnalyticsCalculator.calculate(emptyList(), "TRY")
        assertEquals(0L, snapshot.totalMinor)
        assertEquals(0, snapshot.expenseCount)
        assertEquals(0L, snapshot.averagePerExpenseMinor)
        assertTrue(snapshot.categorySlices.isEmpty())
        assertTrue(snapshot.dailySeries.isEmpty())
        assertNull(snapshot.peakDay)
    }

    @Test
    fun filtersByCurrencyAndSortsCategoriesDescending() {
        val expenses = listOf(
            expense("1", ExpenseCategory.FOOD, 30000L, "TRY"),
            expense("2", ExpenseCategory.GROCERIES, 10000L, "TRY"),
            expense("3", ExpenseCategory.FOOD, 20000L, "TRY"),
            expense("4", ExpenseCategory.TRAVEL, 99900L, "USD"),
        )

        val snapshot = GroupAnalyticsCalculator.calculate(expenses, "TRY")
        assertEquals(60000L, snapshot.totalMinor)
        assertEquals(3, snapshot.expenseCount)
        assertEquals(20000L, snapshot.averagePerExpenseMinor)
        assertEquals(2, snapshot.categorySlices.size)

        val top = snapshot.categorySlices[0]
        assertEquals(ExpenseCategory.FOOD, top.category)
        assertEquals(50000L, top.totalMinor)
        assertEquals(2, top.expenseCount)
        assertEquals(83, top.percentage)

        val second = snapshot.categorySlices[1]
        assertEquals(ExpenseCategory.GROCERIES, second.category)
        assertEquals(10000L, second.totalMinor)
        assertEquals(17, second.percentage)
    }

    @Test
    fun groupsSameDayExpensesAndCapsAtMaxDaysChronologically() {
        val expenses = listOf(
            expense("1", ExpenseCategory.FOOD, 10000L, date = dateAt(2026, 5, 1, 9)),
            expense("2", ExpenseCategory.FOOD, 15000L, date = dateAt(2026, 5, 1, 18)),
            expense("3", ExpenseCategory.TRANSPORT, 50000L, date = dateAt(2026, 5, 3, 14)),
            expense("4", ExpenseCategory.BILLS, 25000L, date = dateAt(2026, 5, 5, 11)),
            expense("5", ExpenseCategory.OTHER, 5000L, date = dateAt(2026, 5, 6, 20)),
        )

        val snapshot = GroupAnalyticsCalculator.calculate(expenses, "TRY", maxDays = 3)
        assertEquals(3, snapshot.dailySeries.size)
        // Most recent 3 active days: May 3 (50000), May 5 (25000), May 6 (5000)
        assertEquals(50000L, snapshot.dailySeries[0].totalMinor)
        assertEquals(1.0f, snapshot.dailySeries[0].fractionOfMax, 0.001f)
        assertEquals(25000L, snapshot.dailySeries[1].totalMinor)
        assertEquals(0.5f, snapshot.dailySeries[1].fractionOfMax, 0.001f)
        assertEquals(5000L, snapshot.dailySeries[2].totalMinor)
        assertEquals(50000L, snapshot.peakDay?.totalMinor)
    }
}
