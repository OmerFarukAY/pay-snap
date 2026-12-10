package com.omerfarukay.paysnap.features.expenses.domain

import java.util.Calendar
import java.util.Date
import kotlin.math.floor

data class CategorySlice(
    val category: ExpenseCategory,
    val totalMinor: Long,
    val fraction: Float,
    val percentage: Int,
    val expenseCount: Int,
)

data class DailySpendingPoint(
    val dayStartMillis: Long,
    val date: Date,
    val totalMinor: Long,
    val fractionOfMax: Float,
    val expenseCount: Int,
)

data class GroupAnalyticsSnapshot(
    val totalMinor: Long,
    val expenseCount: Int,
    val averagePerExpenseMinor: Long,
    val categorySlices: List<CategorySlice>,
    val dailySeries: List<DailySpendingPoint>,
    val peakDay: DailySpendingPoint?,
)

/**
 * Pure-Kotlin analytics engine for group expenses using 64-bit integer minor units.
 */
object GroupAnalyticsCalculator {

    fun calculate(
        expenses: List<ExpenseModel>,
        currencyCode: String,
        maxDays: Int = 7,
    ): GroupAnalyticsSnapshot {
        val filtered = expenses.filter { it.currency.equals(currencyCode, ignoreCase = true) }
        if (filtered.isEmpty()) {
            return GroupAnalyticsSnapshot(
                totalMinor = 0L,
                expenseCount = 0,
                averagePerExpenseMinor = 0L,
                categorySlices = emptyList(),
                dailySeries = emptyList(),
                peakDay = null,
            )
        }

        val totalMinor = filtered.sumOf { it.totalMinor }
        val expenseCount = filtered.size
        val averagePerExpenseMinor = totalMinor / expenseCount

        // Category breakdown sorted descending by total spend
        val categoryTotals = LinkedHashMap<ExpenseCategory, Long>()
        val categoryCounts = LinkedHashMap<ExpenseCategory, Int>()
        for (expense in filtered) {
            categoryTotals[expense.category] = (categoryTotals[expense.category] ?: 0L) + expense.totalMinor
            categoryCounts[expense.category] = (categoryCounts[expense.category] ?: 0) + 1
        }

        val sortedEntries = categoryTotals.entries.sortedByDescending { it.value }
        val percentages = computeLargestRemainderPercentages(
            amounts = sortedEntries.map { it.value },
            total = totalMinor,
        )
        val categorySlices = sortedEntries.mapIndexed { index, (category, amount) ->
            val fraction = if (totalMinor > 0L) {
                (amount.toFloat() / totalMinor.toFloat()).coerceIn(0f, 1f)
            } else 0f
            CategorySlice(
                category = category,
                totalMinor = amount,
                fraction = fraction,
                percentage = percentages[index],
                expenseCount = categoryCounts[category] ?: 0,
            )
        }

        // Daily spending trend (most recent `maxDays` active days, ordered chronologically)
        val dayTotals = LinkedHashMap<Long, Long>()
        val dayCounts = LinkedHashMap<Long, Int>()
        for (expense in filtered) {
            val dayStart = normalizeToDayStart(expense.date)
            dayTotals[dayStart] = (dayTotals[dayStart] ?: 0L) + expense.totalMinor
            dayCounts[dayStart] = (dayCounts[dayStart] ?: 0) + 1
        }

        val recentDays = dayTotals.entries
            .sortedBy { it.key }
            .takeLast(maxDays.coerceAtLeast(1))

        val maxDayMinor = recentDays.maxOfOrNull { it.value } ?: 0L
        val dailySeries = recentDays.map { (dayStart, amount) ->
            val fraction = if (maxDayMinor > 0L) {
                (amount.toFloat() / maxDayMinor.toFloat()).coerceIn(0f, 1f)
            } else 0f
            DailySpendingPoint(
                dayStartMillis = dayStart,
                date = Date(dayStart),
                totalMinor = amount,
                fractionOfMax = fraction,
                expenseCount = dayCounts[dayStart] ?: 0,
            )
        }

        val peakDay = dailySeries.maxByOrNull { it.totalMinor }

        return GroupAnalyticsSnapshot(
            totalMinor = totalMinor,
            expenseCount = expenseCount,
            averagePerExpenseMinor = averagePerExpenseMinor,
            categorySlices = categorySlices,
            dailySeries = dailySeries,
            peakDay = peakDay,
        )
    }

    private fun computeLargestRemainderPercentages(
        amounts: List<Long>,
        total: Long,
    ): List<Int> {
        if (amounts.isEmpty()) return emptyList()
        if (total <= 0L) return List(amounts.size) { 0 }

        val exact = amounts.map { (it.toDouble() * 100.0) / total.toDouble() }
        val floors = exact.map { floor(it).toInt() }.toMutableList()
        var remainder = 100 - floors.sum()
        if (remainder > 0) {
            val order = exact.indices.sortedByDescending { exact[it] - floors[it] }
            for (i in 0 until remainder.coerceAtMost(order.size)) {
                floors[order[i]] += 1
            }
        }
        return floors
    }

    private fun normalizeToDayStart(date: Date): Long {
        val cal = Calendar.getInstance()
        cal.time = date
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
