package com.omerfarukay.paysnap.core.utils

/**
 * Sanitizes and validates non-negative decimal inputs:
 * - Only digits (0-9) and at most one decimal separator (. or ,)
 * - Normalizes commas (,) into dots (.) automatically for international / Turkish numpads
 * - Converts initial separator (. or ,) to "0." automatically
 * - Enforces maximum decimal places (defaults to 2)
 * - Blocks letters, spaces, symbols, and negative signs
 *
 * Exact 1:1 port of lib/core/utils/decimal_text_input_formatter.dart.
 */
object DecimalInputFilter {
    private const val MAX_INTEGER_DIGITS = 12
    private val INTEGER_ONLY_REGEX = Regex("^\\d{1,$MAX_INTEGER_DIGITS}$")
    private val TWO_DECIMALS_REGEX = Regex("^\\d{0,$MAX_INTEGER_DIGITS}\\.?\\d{0,2}$")

    fun filter(oldText: String, newText: String, decimalRange: Int = 2): String {
        if (newText.isEmpty()) return ""

        var normalized = newText.replace(',', '.')
        if (normalized.startsWith('.')) {
            normalized = "0$normalized"
        }

        if (decimalRange <= 0) {
            return if (INTEGER_ONLY_REGEX.matches(normalized)) normalized else oldText
        }

        val regex = if (decimalRange == 2) {
            TWO_DECIMALS_REGEX
        } else {
            Regex("^\\d{0,$MAX_INTEGER_DIGITS}\\.?\\d{0,$decimalRange}$")
        }
        return if (regex.matches(normalized)) normalized else oldText
    }
}
