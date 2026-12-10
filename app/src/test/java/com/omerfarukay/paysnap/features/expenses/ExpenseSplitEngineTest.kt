package com.omerfarukay.paysnap.features.expenses

import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseSplitEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ExpenseSplitEngineTest {
    @Test
    fun equalSplit_distributesRemainderWithoutLosingCent() {
        val splits = ExpenseSplitEngine.calculateEqualSplits(
            totalMinor = 1000L,
            participantUids = listOf("u1", "u2", "u3"),
        )
        assertEquals(334L, splits["u1"])
        assertEquals(333L, splits["u2"])
        assertEquals(333L, splits["u3"])
        assertEquals(1000L, splits.values.sum())
    }

    @Test
    fun percentageSplit_roundsAndPreservesSum() {
        val splits = ExpenseSplitEngine.calculatePercentageSplits(
            totalMinor = 1000L,
            percentages = linkedMapOf("u1" to 33.33, "u2" to 33.33, "u3" to 33.34),
        )
        assertEquals(1000L, splits.values.sum())
    }

    @Test
    fun percentageSplit_rejectsInvalidTotal() {
        val ex = assertThrows(AppException::class.java) {
            ExpenseSplitEngine.calculatePercentageSplits(
                totalMinor = 1000L,
                percentages = mapOf("u1" to 50.0, "u2" to 40.0),
            )
        }
        assertEquals("invalid-percentage-sum", ex.code)
    }

    @Test
    fun validatePayers_andCustomSplits() {
        ExpenseSplitEngine.validatePayers(2000L, mapOf("u1" to 1200L, "u2" to 800L))
        ExpenseSplitEngine.validateCustomSplits(2000L, mapOf("u1" to 500L, "u2" to 1500L))

        val mismatch = assertThrows(AppException::class.java) {
            ExpenseSplitEngine.validatePayers(2000L, mapOf("u1" to 1000L))
        }
        assertEquals("payer-sum-mismatch", mismatch.code)

        val neg = assertThrows(AppException::class.java) {
            ExpenseSplitEngine.validateCustomSplits(1000L, mapOf("u1" to -100L, "u2" to 1100L))
        }
        assertEquals("negative-split-amount", neg.code)
    }

    @Test
    fun percentageSplit_neverProducesNegativeShareEvenAtExact100Percent() {
        val splits = ExpenseSplitEngine.calculatePercentageSplits(
            totalMinor = 5L,
            percentages = linkedMapOf("A" to 1.0, "B" to 33.0, "C" to 33.0, "D" to 33.0),
        )
        assertEquals(5L, splits.values.sum())
        assertEquals(true, splits.values.all { it >= 0L })
    }

    @Test
    fun percentageSplit_rejectsNaNAndNegativeValues() {
        assertThrows(AppException::class.java) {
            ExpenseSplitEngine.calculatePercentageSplits(
                totalMinor = 1000L,
                percentages = mapOf("u1" to Double.NaN, "u2" to 100.0),
            )
        }
        assertThrows(AppException::class.java) {
            ExpenseSplitEngine.calculatePercentageSplits(
                totalMinor = 1000L,
                percentages = mapOf("u1" to -10.0, "u2" to 110.0),
            )
        }
    }

    @Test
    fun equalSplit_deduplicatesParticipantUids() {
        val splits = ExpenseSplitEngine.calculateEqualSplits(
            totalMinor = 1000L,
            participantUids = listOf("u1", "u1", "u2"),
        )
        assertEquals(2, splits.size)
        assertEquals(1000L, splits.values.sum())
    }
}
