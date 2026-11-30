package com.omerfarukay.paysnap.core

import com.omerfarukay.paysnap.core.utils.DecimalInputFilter
import org.junit.Assert.assertEquals
import org.junit.Test

class DecimalInputFilterTest {
    @Test
    fun normalizesCommasAndLeadingSeparator() {
        assertEquals("12.5", DecimalInputFilter.filter("12", "12,5"))
        assertEquals("0.", DecimalInputFilter.filter("", "."))
        assertEquals("0.", DecimalInputFilter.filter("", ","))
        assertEquals("0.5", DecimalInputFilter.filter("", ".5"))
    }

    @Test
    fun enforcesDecimalRangeAndBlocksInvalidChars() {
        assertEquals("12.34", DecimalInputFilter.filter("12.34", "12.345", decimalRange = 2))
        assertEquals("12", DecimalInputFilter.filter("12", "12a"))
        assertEquals("12", DecimalInputFilter.filter("12", "-12"))
        assertEquals("12", DecimalInputFilter.filter("12", "12.5", decimalRange = 0))
        assertEquals("125", DecimalInputFilter.filter("12", "125", decimalRange = 0))
    }
}
