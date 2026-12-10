package com.omerfarukay.paysnap.core.constants

import java.util.Locale
import kotlin.math.abs

/**
 * Represents a currency supported by Denk.
 *
 * All financial amounts in the app are stored strictly as 64-bit integer minor units
 * (e.g. cents, kuruş, centimes). [minorUnitDigits] indicates how many decimal
 * places the minor unit represents (e.g. 2 for EUR, 0 for JPY).
 */
data class Currency(
    val code: String,
    val symbol: String,
    val name: String,
    val minorUnitDigits: Int = 2,
    val symbolOnLeft: Boolean = true,
) {
    /** Divisor to convert minor units to major units (e.g. 100 for 2 decimal places). */
    val divisor: Long
        get() {
            var result = 1L
            repeat(minorUnitDigits) { result *= 10L }
            return result
        }

    /**
     * Format an integer minor unit amount into a human-readable string.
     *
     * For example, `formatMinor(1250)` for TRY returns `"₺12.50"`.
     * For JPY, `formatMinor(500)` returns `"¥500"`.
     */
    fun formatMinor(amountMinor: Long, includeSymbol: Boolean = true): String {
        val isNegative = amountMinor < 0L
        val absMinor = abs(amountMinor)

        val numberStr = if (minorUnitDigits == 0) {
            absMinor.toString()
        } else {
            val major = absMinor / divisor
            val minor = absMinor % divisor
            val minorStr = minor.toString().padStart(minorUnitDigits, '0')
            "$major.$minorStr"
        }

        if (!includeSymbol) {
            return if (isNegative) "-$numberStr" else numberStr
        }

        val withSymbol = if (symbolOnLeft) {
            "$symbol$numberStr"
        } else {
            "$numberStr $symbol"
        }
        return if (isNegative) "-$withSymbol" else withSymbol
    }

    /**
     * Parses a user input string (e.g. "12.50" or "12,50") into integer minor units.
     *
     * Returns null if the input is invalid or negative.
     */
    fun parseToMinor(input: String): Long? {
        val clean = input.trim().replace(',', '.')
        if (clean.isEmpty()) return null
        // Reject explicit signs (including "-0.50" and "+12.50")
        if (clean.startsWith('-') || clean.startsWith('+')) return null

        val parts = clean.split('.')
        if (parts.size > 2) return null

        val majorPart = parts[0]
        if (majorPart.isEmpty() || majorPart.any { !it.isDigit() }) return null
        val major = majorPart.toLongOrNull() ?: return null

        if (minorUnitDigits == 0) {
            if (parts.size > 1) return null
            return major
        }

        var minor = 0L
        if (parts.size == 2) {
            val rawFraction = parts[1]
            if (rawFraction.any { !it.isDigit() }) return null
            var fraction = rawFraction
            if (fraction.length > minorUnitDigits) {
                fraction = fraction.substring(0, minorUnitDigits)
            }
            fraction = fraction.padEnd(minorUnitDigits, '0')
            minor = fraction.toLongOrNull() ?: return null
        }

        return try {
            Math.addExact(Math.multiplyExact(major, divisor), minor)
        } catch (_: ArithmeticException) {
            null
        }
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is Currency && code == other.code)

    override fun hashCode(): Int = code.hashCode()

    override fun toString(): String = "$code ($symbol)"

    companion object {
        val tryCurrency = Currency(
            code = "TRY",
            symbol = "₺",
            name = "Turkish Lira",
            minorUnitDigits = 2,
            symbolOnLeft = true,
        )

        val eurCurrency = Currency(
            code = "EUR",
            symbol = "€",
            name = "Euro",
            minorUnitDigits = 2,
            symbolOnLeft = false,
        )

        val usdCurrency = Currency(
            code = "USD",
            symbol = "$",
            name = "US Dollar",
            minorUnitDigits = 2,
            symbolOnLeft = true,
        )

        val gbpCurrency = Currency(
            code = "GBP",
            symbol = "£",
            name = "British Pound",
            minorUnitDigits = 2,
            symbolOnLeft = true,
        )

        val chfCurrency = Currency(
            code = "CHF",
            symbol = "CHF",
            name = "Swiss Franc",
            minorUnitDigits = 2,
            symbolOnLeft = true,
        )

        val jpyCurrency = Currency(
            code = "JPY",
            symbol = "¥",
            name = "Japanese Yen",
            minorUnitDigits = 0,
            symbolOnLeft = true,
        )

        val cadCurrency = Currency(
            code = "CAD",
            symbol = "CA$",
            name = "Canadian Dollar",
            minorUnitDigits = 2,
            symbolOnLeft = true,
        )

        val audCurrency = Currency(
            code = "AUD",
            symbol = "AU$",
            name = "Australian Dollar",
            minorUnitDigits = 2,
            symbolOnLeft = true,
        )

        val supportedCurrencies: List<Currency> = listOf(
            tryCurrency,
            eurCurrency,
            usdCurrency,
            gbpCurrency,
            chfCurrency,
            jpyCurrency,
            cadCurrency,
            audCurrency,
        )

        fun getDefaultCurrencyForLocale(
            languageCode: String,
            countryCode: String? = null,
        ): Currency {
            val lang = languageCode.lowercase(Locale.ROOT)
            val country = countryCode?.uppercase(Locale.ROOT)

            when (country) {
                "TR" -> return tryCurrency
                "CH" -> return chfCurrency
                "JP" -> return jpyCurrency
                "GB" -> return gbpCurrency
                "CA" -> return cadCurrency
                "AU" -> return audCurrency
                "US" -> return usdCurrency
            }

            if (lang == "tr") return tryCurrency
            if (lang == "ja") return jpyCurrency
            if (lang == "es" || lang == "fr" || lang == "it" || lang == "de") return eurCurrency

            return usdCurrency
        }

        fun fromCode(code: String?): Currency {
            if (code.isNullOrBlank()) return usdCurrency
            val upper = code.trim().uppercase(Locale.ROOT)
            return supportedCurrencies.firstOrNull { it.code == upper } ?: Currency(
                code = upper,
                symbol = upper,
                name = upper,
                minorUnitDigits = runCatching {
                    java.util.Currency.getInstance(upper).defaultFractionDigits.coerceAtLeast(0)
                }.getOrDefault(2),
                symbolOnLeft = false,
            )
        }
    }
}
