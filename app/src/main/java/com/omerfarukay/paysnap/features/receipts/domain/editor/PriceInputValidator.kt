package com.omerfarukay.paysnap.features.receipts.domain.editor

enum class PriceValidationError {
    EMPTY,
    INVALID_FORMAT,
    NEGATIVE_NOT_ALLOWED,
    EXCEEDS_MAX,
}

data class PriceValidationResult(
    val kurus: Long? = null,
    val error: PriceValidationError? = null,
    val isValid: Boolean = error == null && kurus != null
)

object PriceInputValidator {

    private const val MAX_KURUS = 100_000_000_00L // 100,000,000.00 TL
    private val MANUAL_PRICE_REGEX = Regex("^(-?)(\\d{1,9})(?:[.,](\\d{1,2}))?$")

    /**
     * Strictly validates manual price input without OCR letter coercion.
     * When [allowNegative] is true, negative discounts (e.g. -15,00) are permitted;
     * for official receipt totals, pass false to reject negative values.
     */
    fun validate(input: String, allowNegative: Boolean = true): PriceValidationResult {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            return PriceValidationResult(error = PriceValidationError.EMPTY)
        }

        val match = MANUAL_PRICE_REGEX.matchEntire(trimmed)
            ?: return PriceValidationResult(error = PriceValidationError.INVALID_FORMAT)

        val isNegative = match.groupValues[1] == "-"
        if (isNegative && !allowNegative) {
            return PriceValidationResult(error = PriceValidationError.NEGATIVE_NOT_ALLOWED)
        }

        val major = match.groupValues[2].toLongOrNull()
            ?: return PriceValidationResult(error = PriceValidationError.INVALID_FORMAT)
        val fracStr = match.groupValues[3]
        val minor = if (fracStr.isEmpty()) 0L else fracStr.padEnd(2, '0').toLong()

        val absKurus = try {
            Math.addExact(Math.multiplyExact(major, 100L), minor)
        } catch (_: ArithmeticException) {
            return PriceValidationResult(error = PriceValidationError.EXCEEDS_MAX)
        }

        if (absKurus > MAX_KURUS) {
            return PriceValidationResult(error = PriceValidationError.EXCEEDS_MAX)
        }

        val signedKurus = if (isNegative) -absKurus else absKurus
        return PriceValidationResult(kurus = signedKurus, error = null)
    }
}

