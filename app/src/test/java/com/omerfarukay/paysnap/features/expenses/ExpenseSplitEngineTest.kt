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

    @Test
    fun percentageSplit_preservesLongMaxForEqualPercentages() {
        val splits = ExpenseSplitEngine.calculatePercentageSplits(
            Long.MAX_VALUE, linkedMapOf("first" to 50.0, "second" to 50.0),
        )

        assertEquals(
            linkedMapOf("first" to 4611686018427387904L, "second" to 4611686018427387903L),
            splits,
        )
        ExpenseSplitEngine.validateCustomSplits(Long.MAX_VALUE, splits)
    }

    @Test
    fun percentageSplit_preservesLongMaxForUnequalPercentages() {
        val splits = ExpenseSplitEngine.calculatePercentageSplits(
            Long.MAX_VALUE, linkedMapOf("a" to 17.5, "b" to 32.5, "c" to 50.0),
        )

        assertEquals(
            linkedMapOf("a" to 1614090106449585766L, "b" to 2997595911977802137L, "c" to 4611686018427387904L),
            splits,
        )
        ExpenseSplitEngine.validateCustomSplits(Long.MAX_VALUE, splits)
    }

    @Test
    fun percentageSplit_fourMinorUnitsForEightPeoplePreservesInputOrderForTies() {
        val people = List(8) { "u${8 - it}" }
        val splits = ExpenseSplitEngine.calculatePercentageSplits(4L, people.associateWith { 12.5 })

        assertEquals(people, splits.keys.toList())
        assertEquals(listOf(1L, 1L, 1L, 1L, 0L, 0L, 0L, 0L), splits.values.toList())
    }

    @Test
    fun percentageSplit_zeroWeightsNeverReceiveRemainders() {
        val splits = ExpenseSplitEngine.calculatePercentageSplits(
            2L, linkedMapOf("zero" to 0.0, "z" to 33.33, "a" to 33.33, "m" to 33.33),
        )

        assertEquals(listOf("zero", "z", "a", "m"), splits.keys.toList())
        assertEquals(listOf(0L, 1L, 1L, 0L), splits.values.toList())
    }

    @Test
    fun percentageSplit_preservesSumToleranceAndRejectsNonFiniteInputs() {
        for (percent in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -1.0)) {
            val error = assertThrows(AppException::class.java) {
                ExpenseSplitEngine.calculatePercentageSplits(10L, mapOf("u1" to percent, "u2" to 100.0))
            }
            assertEquals("invalid-percentage-value", error.code)
        }
        for (percent in listOf(0.0, 99.89, 100.11)) {
            val error = assertThrows(AppException::class.java) {
                ExpenseSplitEngine.calculatePercentageSplits(10L, mapOf("u1" to percent))
            }
            assertEquals("invalid-percentage-sum", error.code)
        }

        assertEquals(mapOf("u1" to 10L), ExpenseSplitEngine.calculatePercentageSplits(10L, mapOf("u1" to 99.9)))
        assertEquals(mapOf("u1" to 10L), ExpenseSplitEngine.calculatePercentageSplits(10L, mapOf("u1" to 100.1)))
    }
}
