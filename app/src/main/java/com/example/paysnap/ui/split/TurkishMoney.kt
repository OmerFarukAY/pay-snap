package com.example.paysnap.ui.split

/** Strict Turkish TL input. Formatting separators never participate in money arithmetic. */
object TurkishMoney {
    private val amountPattern = Regex("(?:[0-9]+|[1-9][0-9]{0,2}(?:\\.[0-9]{3})+)(?:,[0-9]{1,2})?")

    fun parse(input: String): Long {
        require(input.length <= 64) { "Tutar desteklenen sınırı aşıyor." }
        require(input.none { it.isISOControl() }) { "Geçerli bir tutar yaz: 1.234,56" }
        val text = input.trim()
        require(text.isNotEmpty()) { "Toplam hesap tutarını yaz." }
        require(!text.startsWith('-')) { "Tutar negatif olamaz." }
        require(amountPattern.matches(text)) { "Geçerli bir tutar yaz: 1.234,56 (en fazla iki kuruş basamağı)." }
        val parts = text.split(',')
        val lira = parts[0].replace(".", "").toLongOrNull()
            ?: throw IllegalArgumentException("Tutar desteklenen sınırı aşıyor.")
        val fraction = parts.getOrNull(1)?.padEnd(2, '0')?.toLong() ?: 0L
        return try {
            Math.addExact(Math.multiplyExact(lira, 100L), fraction)
        } catch (_: ArithmeticException) {
            throw IllegalArgumentException("Tutar desteklenen sınırı aşıyor.")
        }
    }

    fun format(kurus: Long): String {
        require(kurus >= 0)
        val whole = (kurus / 100L).toString().reversed().chunked(3).joinToString(".").reversed()
        return "$whole,${(kurus % 100L).toString().padStart(2, '0')} TL"
    }

    fun error(input: String): String? = try { parse(input); null } catch (error: IllegalArgumentException) {
        error.message
    }
}
