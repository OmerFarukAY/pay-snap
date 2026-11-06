package com.example.paysnap.ui.split

import org.junit.Assert.*
import org.junit.Test

class TurkishMoneyTest {
    @Test fun wholeLira() = assertEquals(10000L, TurkishMoney.parse("100"))
    @Test fun oneFractionDigit() = assertEquals(10050L, TurkishMoney.parse("100,5"))
    @Test fun twoFractionDigits() = assertEquals(10050L, TurkishMoney.parse("100,50"))
    @Test fun turkishGrouping() = assertEquals(123456L, TurkishMoney.parse("1.234,56"))
    @Test fun groupedIntegerHasExplicitTurkishMeaning() = assertEquals(123400L, TurkishMoney.parse("1.234"))
    @Test fun outerSpacesAndUngroupedLeadingZeros() = assertEquals(100L, TurkishMoney.parse("  001,00  "))
    @Test fun zeroAndOneKurus() {
        assertEquals(0L, TurkishMoney.parse("0,00"))
        assertEquals(1L, TurkishMoney.parse("0,01"))
    }
    @Test fun emptyIsRejected() { invalid("", " ") }
    @Test fun negativeAndSignedAreRejected() { invalid("-1", "-0", "+1") }
    @Test fun ambiguousAndMalformedSeparatorsAreRejected() {
        invalid("100.50", "1,234", "1,234.56", "1.23", "1..000", "01.000", "1 234,56", "100,", ",50")
    }
    @Test fun extraFractionDigitsNeverRound() { invalid("1,001", "100,999") }
    @Test fun exponentNonAsciiAndControlInputIsRejected() { invalid("1e3", "NaN", "∞", "١٠", "10\n", "1\t0", "1 TL") }
    @Test fun exactLongMaximumIsAccepted() = assertEquals(Long.MAX_VALUE, TurkishMoney.parse("92.233.720.368.547.758,07"))
    @Test fun overflowAndOversizeFailSafely() { invalid("92.233.720.368.547.758,08", "92233720368547759", "9".repeat(10000)) }
    @Test fun formattingRoundTripsBoundaryValues() {
        for (value in listOf(0L, 1L, 33L, 334L, 10000L, 123456L, Long.MAX_VALUE)) {
            assertEquals(value, TurkishMoney.parse(TurkishMoney.format(value).removeSuffix(" TL")))
        }
        assertEquals("1.234,56 TL", TurkishMoney.format(123456L))
    }
    @Test fun formatterRejectsNegativeValues() { assertThrows(IllegalArgumentException::class.java) { TurkishMoney.format(-1) } }

    private fun invalid(vararg inputs: String) = inputs.forEach {
        assertThrows("Unexpected accepted input: ${it.take(40)}", IllegalArgumentException::class.java) { TurkishMoney.parse(it) }
        assertNotNull(TurkishMoney.error(it))
    }
}
