package com.omerfarukay.paysnap.features.receipts.domain.ai

import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptInsightCalculatorTest {

    @Test
    fun calculatePercentageHalfUp_normalValues() {
        // 35 / 100 -> %35
        assertEquals(35, ReceiptInsightCalculator.calculatePercentageHalfUp(3500L, 10000L))

        // 355 / 1000 -> 35.5% -> HALF_UP -> 36%
        assertEquals(36, ReceiptInsightCalculator.calculatePercentageHalfUp(3550L, 10000L))

        // 354 / 1000 -> 35.4% -> HALF_UP -> 35%
        assertEquals(35, ReceiptInsightCalculator.calculatePercentageHalfUp(3540L, 10000L))

        // 1 / 3 -> 33.333% -> 33%
        assertEquals(33, ReceiptInsightCalculator.calculatePercentageHalfUp(100L, 300L))

        // 2 / 3 -> 66.666% -> 67%
        assertEquals(67, ReceiptInsightCalculator.calculatePercentageHalfUp(200L, 300L))
    }

    @Test
    fun calculatePercentageHalfUp_boundariesAndGuards() {
        // Sıfır veya negatif toplam
        assertEquals(0, ReceiptInsightCalculator.calculatePercentageHalfUp(100L, 0L))
        assertEquals(0, ReceiptInsightCalculator.calculatePercentageHalfUp(100L, -500L))

        // Sıfır veya negatif kalem
        assertEquals(0, ReceiptInsightCalculator.calculatePercentageHalfUp(0L, 1000L))
        assertEquals(0, ReceiptInsightCalculator.calculatePercentageHalfUp(-50L, 1000L))

        // Kalem >= toplam -> %100
        assertEquals(100, ReceiptInsightCalculator.calculatePercentageHalfUp(1000L, 1000L))
        assertEquals(100, ReceiptInsightCalculator.calculatePercentageHalfUp(1500L, 1000L))
    }

    @Test
    fun calculatePercentageHalfUp_longOverflowBoundary() {
        // Long.MAX_VALUE / 1000L civarındaki devasa değerlerde taşma olmadan hesaplama
        val largeItem = Long.MAX_VALUE / 2000L
        val largeTotal = Long.MAX_VALUE / 1000L

        val pct = ReceiptInsightCalculator.calculatePercentageHalfUp(largeItem, largeTotal)
        assertEquals(50, pct)
    }

    @Test
    fun generateSpendingInsight_singleItem() {
        val items = listOf(
            ReceiptItem(name = "Karışık Pizza", quantity = 1, totalPriceKurus = 25000L)
        )
        val insight = ReceiptInsightCalculator.generateSpendingInsight(items, 25000L)
        assertNotNull(insight)
        assertTrue(insight!!.contains("Tek kalemli adisyon"))
        assertTrue(insight.contains("Karışık Pizza"))
    }

    @Test
    fun generateSpendingInsight_multiItem_highlightsTopExpense() {
        val items = listOf(
            ReceiptItem(name = "Kola", quantity = 2, totalPriceKurus = 8000L),
            ReceiptItem(name = "Antrikot", quantity = 2, totalPriceKurus = 72000L), // %72
            ReceiptItem(name = "Patates", quantity = 1, totalPriceKurus = 20000L)
        )
        val totalKurus = 100000L
        val insight = ReceiptInsightCalculator.generateSpendingInsight(items, totalKurus)

        assertNotNull(insight)
        assertTrue(insight!!.contains("Masanın en yüksek harcama kalemi: Antrikot"))
        assertTrue(insight.contains("%72"))
    }

    @Test
    fun generateSpendingInsight_emptyOrZeroTotal_returnsNull() {
        assertNull(ReceiptInsightCalculator.generateSpendingInsight(emptyList(), 5000L))
        assertNull(ReceiptInsightCalculator.generateSpendingInsight(listOf(ReceiptItem(name = "Su", totalPriceKurus = 100L)), 0L))
    }
}

