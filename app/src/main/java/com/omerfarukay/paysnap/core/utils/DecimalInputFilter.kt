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
    private val THREE_DECIMALS_REGEX = Regex("^\\d{0,$MAX_INTEGER_DIGITS}\\.?\\d{0,3}$")

    fun filter(oldText: String, newText: String, decimalRange: Int = 2): String {
        if (newText.isEmpty()) return ""

        var normalized = newText.replace(',', '.')
        if (normalized.startsWith('.')) {
            normalized = "0$normalized"
        }

        if (decimalRange <= 0) {
            val integerCandidate = if (normalized.contains('.')) {
                normalized.substringBefore('.')
            } else {
                normalized
            }
            if (integerCandidate.isEmpty()) return ""
            if (INTEGER_ONLY_REGEX.matches(integerCandidate)) return integerCandidate
            val safeOld = oldText.replace(',', '.').substringBefore('.').filter { it.isDigit() }.take(MAX_INTEGER_DIGITS)
            return safeOld
        }

        val regex = when (decimalRange) {
            2 -> TWO_DECIMALS_REGEX
            3 -> THREE_DECIMALS_REGEX
            else -> Regex("^\\d{0,$MAX_INTEGER_DIGITS}\\.?\\d{0,$decimalRange}$")
        }
        return if (regex.matches(normalized)) normalized else oldText
    }
}
