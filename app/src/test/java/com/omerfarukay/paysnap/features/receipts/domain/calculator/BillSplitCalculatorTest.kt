package com.omerfarukay.paysnap.features.receipts.domain.calculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BillSplitCalculatorTest {

    private val participants = listOf(
        SplitParticipant("person-c"),
        SplitParticipant("person-a"),
        SplitParticipant("person-b")
    )

    @Test
    fun splitEqually_300LiraForThree_returnsEqualShares() {
        assertAmounts(30_000L, listOf(10_000L, 10_000L, 10_000L))
    }

    @Test
    fun splitEqually_100LiraForThree_givesRemainderToFirstParticipant() {
        assertAmounts(10_000L, listOf(3_334L, 3_333L, 3_333L))
    }

    @Test
    fun splitEqually_oneLiraForThree_preservesEveryKurus() {
        assertAmounts(100L, listOf(34L, 33L, 33L))
    }

    @Test
    fun splitEqually_oneKurusForThree_allowsZeroShares() {
        assertAmounts(1L, listOf(1L, 0L, 0L))
    }

    @Test
    fun splitEqually_twoKurusForThree_distributesRemainderInOrder() {
        assertAmounts(2L, listOf(1L, 1L, 0L))
    }

    @Test
    fun splitEqually_singleParticipant_receivesEntireTotal() {
        val result = BillSplitCalculator.splitEqually(12_345L, participants.take(1))

        assertEquals(listOf(PersonShare(participants.first(), 12_345L)), result)
    }

    @Test
    fun splitEqually_zeroTotal_returnsZeroForEveryParticipant() {
        assertAmounts(0L, listOf(0L, 0L, 0L))
    }

    @Test
    fun splitEqually_emptyParticipants_isRejectedEvenForZeroTotal() {
        assertThrows(IllegalArgumentException::class.java) {
            BillSplitCalculator.splitEqually(0L, emptyList())
        }
    }

    @Test
    fun splitEqually_negativeTotals_areRejected() {
        for (total in listOf(-1L, Long.MIN_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) {
                BillSplitCalculator.splitEqually(total, participants)
            }
        }
    }

    @Test
    fun splitEqually_duplicateParticipantIds_areRejectedEvenForZeroTotal() {
        val duplicates = listOf(SplitParticipant("same"), SplitParticipant("same"))

        assertThrows(IllegalArgumentException::class.java) {
            BillSplitCalculator.splitEqually(0L, duplicates)
        }
    }

    @Test
    fun splitEqually_repeatedInputs_produceIdenticalResults() {
        val expected = BillSplitCalculator.splitEqually(10_001L, participants)

        repeat(20) {
            assertEquals(expected, BillSplitCalculator.splitEqually(10_001L, participants))
        }
    }

    @Test
    fun splitEqually_preservesParticipantOrderAndInput() {
        val input = participants.toMutableList()
        val original = input.toList()
        val result = BillSplitCalculator.splitEqually(2L, input)

        assertEquals(original, input)
        assertEquals(original, result.map { it.participant })
        assertEquals(listOf(1L, 1L, 0L), result.map { it.amountKurus })
    }

    @Test
    fun splitEqually_longMaxForOne_doesNotOverflow() {
        val result = BillSplitCalculator.splitEqually(Long.MAX_VALUE, participants.take(1))

        assertEquals(Long.MAX_VALUE, result.single().amountKurus)
    }

    @Test
    fun splitEqually_longMaxForTwo_preservesTotalWithoutOverflow() {
        val result = BillSplitCalculator.splitEqually(Long.MAX_VALUE, participants.take(2))

        assertEquals(listOf(4_611_686_018_427_387_904L, 4_611_686_018_427_387_903L),
            result.map { it.amountKurus })
        assertEquals(Long.MAX_VALUE, checkedTotal(result))
    }

    @Test
    fun splitEqually_longMaxForThree_preservesTotalWithoutOverflow() {
        assertAmounts(Long.MAX_VALUE, listOf(
            3_074_457_345_618_258_603L,
            3_074_457_345_618_258_602L,
            3_074_457_345_618_258_602L
        ))
    }

    @Test
    fun splitEqually_boundaryMatrix_preservesTotalOrderAndFairness() {
        val totals = listOf(0L, 1L, 2L, 99L, 100L, 10_000L, Long.MAX_VALUE - 1L, Long.MAX_VALUE)
        for (count in listOf(1, 2, 3, 7, 100, 1_001)) {
            val people = List(count) { SplitParticipant("person-$it") }
            for (total in totals) {
                val shares = BillSplitCalculator.splitEqually(total, people)
                val amounts = shares.map { it.amountKurus }

                assertEquals(total, checkedTotal(shares))
                assertEquals(people, shares.map { it.participant })
                assertTrue(amounts.all { it >= 0L })
                assertTrue(amounts.maxOrNull()!! - amounts.minOrNull()!! <= 1L)
                assertTrue(amounts.zipWithNext().all { (left, right) -> left >= right })
            }
        }
    }

    @Test
    fun splitParticipant_blankId_isRejected() {
        for (id in listOf("", " ", "\t\n")) {
            assertThrows(IllegalArgumentException::class.java) { SplitParticipant(id) }
        }
    }

    @Test
    fun personShare_negativeAmount_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            PersonShare(participants.first(), -1L)
        }
    }

    private fun assertAmounts(totalKurus: Long, expected: List<Long>) {
        val shares = BillSplitCalculator.splitEqually(totalKurus, participants)

        assertEquals(expected, shares.map { it.amountKurus })
        assertEquals(participants, shares.map { it.participant })
        assertEquals(totalKurus, checkedTotal(shares))
    }

    private fun checkedTotal(shares: List<PersonShare>): Long =
        shares.fold(0L) { total, share -> Math.addExact(total, share.amountKurus) }
}
