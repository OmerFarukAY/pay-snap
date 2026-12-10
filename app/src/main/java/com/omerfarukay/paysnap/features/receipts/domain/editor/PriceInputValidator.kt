package com.omerfarukay.paysnap.features.receipts.domain.editor

data class PriceValidationResult(
    val kurus: Long? = null,
    val errorMessage: String? = null,
    val isValid: Boolean = errorMessage == null && kurus != null
)

object PriceInputValidator {

    private const val MAX_KURUS = 100_000_000_00L // 100,000,000.00 TL
    private val MANUAL_PRICE_REGEX = Regex("^(-?)(\\d{1,9})(?:[.,](\\d{1,2}))?$")

    /**
     * Kullanıcının girdiği fiyat metnini katı (OCR harf dönüşümü olmadan) doğrular.
     * [allowNegative] true ise negatif indirimlere (-15,00) izin verir;
     * resmi fiş toplamı gibi alanlarda false geçilerek negatif değerler reddedilir.
     */
    fun validate(input: String, allowNegative: Boolean = true): PriceValidationResult {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            return PriceValidationResult(errorMessage = "Fiyat boş bırakılamaz.")
        }

        val match = MANUAL_PRICE_REGEX.matchEntire(trimmed)
            ?: return PriceValidationResult(errorMessage = "Geçersiz fiyat biçimi (Örn: 140,50 veya 280).")

        val isNegative = match.groupValues[1] == "-"
        if (isNegative && !allowNegative) {
            return PriceValidationResult(errorMessage = "Toplam tutar negatif olamaz.")
        }

        val major = match.groupValues[2].toLongOrNull()
            ?: return PriceValidationResult(errorMessage = "Geçersiz fiyat biçimi (Örn: 140,50 veya 280).")
        val fracStr = match.groupValues[3]
        val minor = if (fracStr.isEmpty()) 0L else fracStr.padEnd(2, '0').toLong()

        val absKurus = try {
            Math.addExact(Math.multiplyExact(major, 100L), minor)
        } catch (_: ArithmeticException) {
            return PriceValidationResult(errorMessage = "Fiyat izin verilen üst sınırı aşıyor.")
        }

        if (absKurus > MAX_KURUS) {
            return PriceValidationResult(errorMessage = "Fiyat izin verilen üst sınırı aşıyor.")
        }

        val signedKurus = if (isNegative) -absKurus else absKurus
        return PriceValidationResult(kurus = signedKurus, errorMessage = null)
    }
}

