package com.omerfarukay.paysnap.core

import com.omerfarukay.paysnap.core.constants.Currency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CurrencyTest {
    @Test
    fun formatMinor_tryAndEurAndJpy() {
        assertEquals("₺12.50", Currency.tryCurrency.formatMinor(1250))
        assertEquals("-₺12.50", Currency.tryCurrency.formatMinor(-1250))
        assertEquals("12.50", Currency.tryCurrency.formatMinor(1250, includeSymbol = false))
        assertEquals("100.05 €", Currency.eurCurrency.formatMinor(10005))
        assertEquals("¥500", Currency.jpyCurrency.formatMinor(500))
        assertEquals("¥0", Currency.jpyCurrency.formatMinor(0))
    }

    @Test
    fun parseToMinor_handlesDotsCommasTruncationAndInvalid() {
        assertEquals(1250L, Currency.tryCurrency.parseToMinor("12.50"))
        assertEquals(1250L, Currency.tryCurrency.parseToMinor("12,50"))
        assertEquals(1250L, Currency.tryCurrency.parseToMinor("12.5"))
        assertEquals(1200L, Currency.tryCurrency.parseToMinor("12"))
        assertEquals(1256L, Currency.tryCurrency.parseToMinor("12.569"))
        assertNull(Currency.tryCurrency.parseToMinor("-5.00"))
        assertNull(Currency.tryCurrency.parseToMinor("abc"))
        assertNull(Currency.tryCurrency.parseToMinor("1.2.3"))
        assertEquals(500L, Currency.jpyCurrency.parseToMinor("500"))
        assertNull(Currency.jpyCurrency.parseToMinor("500.5"))
    }

    @Test
    fun defaultCurrencyForLocale() {
        assertEquals(Currency.tryCurrency, Currency.getDefaultCurrencyForLocale("tr"))
        assertEquals(Currency.eurCurrency, Currency.getDefaultCurrencyForLocale("es"))
        assertEquals(Currency.eurCurrency, Currency.getDefaultCurrencyForLocale("fr"))
        assertEquals(Currency.eurCurrency, Currency.getDefaultCurrencyForLocale("it"))
        assertEquals(Currency.gbpCurrency, Currency.getDefaultCurrencyForLocale("en", "GB"))
        assertEquals(Currency.cadCurrency, Currency.getDefaultCurrencyForLocale("en", "CA"))
        assertEquals(Currency.audCurrency, Currency.getDefaultCurrencyForLocale("en", "AU"))
        assertEquals(Currency.usdCurrency, Currency.getDefaultCurrencyForLocale("en", "US"))
    }

    @Test
    fun parseToMinor_rejectsNegativeSubUnitSignsAndLongOverflow() {
        assertNull(Currency.tryCurrency.parseToMinor("-0.50"))
        assertNull(Currency.tryCurrency.parseToMinor("+12.50"))
        assertNull(Currency.tryCurrency.parseToMinor("12.+5"))
        assertNull(Currency.tryCurrency.parseToMinor("100000000000000000"))
        assertEquals(Currency.usdCurrency, Currency.fromCode(""))
        assertEquals(Currency.usdCurrency, Currency.fromCode("   "))
        assertEquals(0, Currency.fromCode("KRW").minorUnitDigits)
    }
}
