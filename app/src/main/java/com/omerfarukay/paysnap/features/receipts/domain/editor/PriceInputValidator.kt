package com.omerfarukay.paysnap.features.receipts.domain.editor

import com.omerfarukay.paysnap.features.receipts.domain.parser.ReceiptTextTokenizer

data class PriceValidationResult(
    val kurus: Long? = null,
    val errorMessage: String? = null,
    val isValid: Boolean = errorMessage == null && kurus != null
)

object PriceInputValidator {

    /**
     * Kullanıcının girdiği fiyat metnini doğrular.
     * Negatif indirimlere (-15,00) ve tamsayılara (280) izin verir.
     * Geçersiz veya overflow durumlarında kullanıcı dostu hata mesajı döner.
     */
    fun validate(input: String): PriceValidationResult {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            return PriceValidationResult(errorMessage = "Fiyat boş bırakılamaz.")
        }

        val parsed = ReceiptTextTokenizer.parsePriceKurus(trimmed)
            ?: return PriceValidationResult(errorMessage = "Geçersiz fiyat biçimi (Örn: 140,50 veya 280).")

        return PriceValidationResult(kurus = parsed.kurus, errorMessage = null)
    }
}

