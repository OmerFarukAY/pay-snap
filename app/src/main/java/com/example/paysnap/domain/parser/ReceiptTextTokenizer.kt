package com.example.paysnap.domain.parser

import java.util.Locale
import kotlin.math.max

data class PriceParseResult(
    val kurus: Long,
    val correctionApplied: Boolean
)

data class QuantityNameResult(
    val quantity: Int,
    val name: String,
    val explicitTotalKurus: Long? = null
)

object ReceiptTextTokenizer {

    private val TR_LOCALE = Locale.forLanguageTag("tr-TR")

    private val BLACKLISTED_TOKENS = setOf(
        "MERSIS", "VERGI", "VKN", "TCKN", "KASIYER", "TOPKDV",
        "KDV", "EKU", "ZNO", "TARIH", "TARIK", "SAAT", "KREDIKARTI",
        "MASA", "ADISYON", "GARSON", "POS", "ONAY", "BANKA",
        "MATRAH", "PARA", "USTU", "EARSIV", "ETTN", "TEL",
        "FATURA", "IRSALIYE", "SERI", "SIRA", "MUSTERI", "ISYERI",
        "BOLUM", "SATIS", "MAXIPUAN", "KAZANILAN", "REFERANS", "REF",
        "KAREKOD", "BELGEYI", "SAKLAYINIZ", "MONEY", "INDIRIMLI",
        "ALISVERIS", "FISINIZDE", "TEBRIKLER", "BILGI", "IBAN"
    )

    private val FOOD_OR_ITEM_KEYWORDS = listOf(
        "CORBA", "DONER", "PIZZA", "KEBAP", "TAVUK", "ET",
        "SALATA", "BURGER", "KOFTE", "PILAV", "TATLI", "KAHVE", "CAY",
        "POSET", "POSTA", "SU", "AYRAN", "KOLA", "FANTA", "SODA"
    )

    private val MEASUREMENT_UNITS = setOf(
        "UP", "ML", "CL", "L", "LT", "LITRE", "GR", "G", "GRAM", "KG", "KILO",
        "CM", "MM", "VOL", "NO", "NUMARA", "LI", "LU"
    )

    /**
     * Türkçe fiş formatlarındaki fiyatı ayrıştırıp kuruş cinsinden (Long) döndürür.
     * Negatif indirimleri (-5,00), binlik ayıraçları (1.250,00), tamsayıları (280) ve
     * fiyat sütunundaki OCR harf hatalarını (O->0, l/I->1, S->5) düzeltir.
     */
    fun parsePriceKurus(rawToken: String): PriceParseResult? {
        var text = rawToken.trim()
        if (text.isEmpty()) return null

        val isNegative = text.startsWith("-") || text.endsWith("-")

        // Para birimi sembollerini temizle (SADECE sembol ve TL/TI/T1 kelimeleri, baştaki rakam '1' korunur!)
        text = text.replace(Regex("""^(?:[*\s₺\-]|(?i:TL|TI|T1))+"""), "")
        text = text.replace(Regex("""(?:[*\s₺\-]|(?i:TL|TI|T1))+$"""), "")
        text = text.replace(Regex("""\s+"""), "")

        if (text.isEmpty()) return null

        var correctionApplied = false

        // "SOS", "IL", "SOLO" gibi tamamen harf olan kelimelerin yanlışlıkla fiyata dönüşmesini engelle:
        // En az bir gerçek rakam içermiyorsa OCR harf->rakam düzeltmesi uygulama
        val hasDigit = text.any { it.isDigit() }
        if (!hasDigit) return null

        // OCR karakter düzeltmesi (YALNIZCA fiyat token'ı içinde!)
        val correctedBuilder = StringBuilder()
        for (ch in text) {
            when (ch) {
                'O', 'o' -> {
                    correctedBuilder.append('0')
                    correctionApplied = true
                }
                'l', 'I', 'i', '|' -> {
                    correctedBuilder.append('1')
                    correctionApplied = true
                }
                'S', 's' -> {
                    correctedBuilder.append('5')
                    correctionApplied = true
                }
                else -> correctedBuilder.append(ch)
            }
        }
        val cleaned = correctedBuilder.toString()

        // Sadece rakamlar, virgül ve nokta içermelidir
        if (!cleaned.matches(Regex("""^[\d.,]+$"""))) {
            return null
        }

        // Son ayırıcıyı bul (virgül veya nokta)
        val lastComma = cleaned.lastIndexOf(',')
        val lastDot = cleaned.lastIndexOf('.')
        val lastSepIndex = max(lastComma, lastDot)

        try {
            val kurus: Long = if (lastSepIndex != -1) {
                val decimals = cleaned.substring(lastSepIndex + 1)
                val integers = cleaned.substring(0, lastSepIndex).replace(".", "").replace(",", "")

                if (decimals.length == 2) {
                    val intPart = if (integers.isEmpty()) 0L else integers.toLong()
                    val decPart = decimals.toLong()
                    Math.addExact(Math.multiplyExact(intPart, 100L), decPart)
                } else if (decimals.length == 1) {
                    val intPart = if (integers.isEmpty()) 0L else integers.toLong()
                    val decPart = decimals.toLong() * 10L
                    Math.addExact(Math.multiplyExact(intPart, 100L), decPart)
                } else {
                    // Binlik ayırıcıdır (örn: 1.250 -> 1250 TL = 125000 kuruş)
                    val allDigits = cleaned.replace(".", "").replace(",", "")
                    Math.multiplyExact(allDigits.toLong(), 100L)
                }
            } else {
                // Ayırıcı yok, tamsayı fiyat (örn: 280 -> 280.00 TL)
                Math.multiplyExact(cleaned.toLong(), 100L)
            }

            val finalKurus = if (isNegative) -kurus else kurus
            return PriceParseResult(finalKurus, correctionApplied)
        } catch (e: Exception) {
            return null
        }
    }

    /**
     * Satırın başındaki adet bilgisini ve temiz ürün adını ayıklar.
     * "7 UP", "500 ML SU" gibi durumların adet olarak yanlış algılanmasını önler.
     * "2 x 140,00 = 280,00" gibi durumları algılar.
     */
    fun extractQuantityAndName(rawText: String): QuantityNameResult {
        val trimmed = rawText.trim()

        if (trimmed.equals("ADET", ignoreCase = true) ||
            trimmed.equals("AD", ignoreCase = true) ||
            trimmed.equals("X", ignoreCase = true)
        ) {
            return QuantityNameResult(1, "")
        }

        // 1. Durum: "qty x unitPrice = totalPrice" deseni
        val qtyMultiplicationMatch = Regex(
            """^(\d+)\s*[xX*]\s*[\d.,]+\s*=\s*([\d.,]+)\s+(.+)"""
        ).find(trimmed)

        if (qtyMultiplicationMatch != null) {
            val (qtyStr, totalStr, restName) = qtyMultiplicationMatch.destructured
            val qty = qtyStr.toIntOrNull() ?: 1
            val explicitTotal = parsePriceKurus(totalStr)?.kurus
            return QuantityNameResult(qty, cleanItemName(restName), explicitTotal)
        }

        // 2. Durum: Açık adet belirteçleri: "2 AD LAHMACUN", "1 ADET", "2x", "2 *"
        val explicitQtyMatch = Regex(
            """^(\d{1,2})\s*(?:[xX*]|AD\.?|ADET)(?:\s+(.*))?$""",
            RegexOption.IGNORE_CASE
        ).find(trimmed)

        if (explicitQtyMatch != null) {
            val qtyStr = explicitQtyMatch.groupValues[1]
            val restName = explicitQtyMatch.groupValues.getOrNull(2) ?: ""
            val qty = qtyStr.toIntOrNull() ?: 1
            return QuantityNameResult(qty, cleanItemName(restName))
        }

        // 3. Durum: Sadece sayı ile başlayan satırlar (Örn: "2 LAHMACUN" veya "7 UP")
        val leadingNumberMatch = Regex("""^(\d{1,2})\s+([A-Za-zÇĞİÖŞÜçğıöşü]+.*)""").find(trimmed)
        if (leadingNumberMatch != null) {
            val (numStr, restName) = leadingNumberMatch.destructured
            val firstWord = normalizeForComparison(
                restName.split(Regex("""\s+""")).firstOrNull() ?: ""
            )

            // Eğer sayıdan sonra gelen kelime ölçü birimi ise (örn: 7 UP, 500 ML) adet DEĞİLDİR!
            if (!MEASUREMENT_UNITS.contains(firstWord)) {
                val qty = numStr.toIntOrNull() ?: 1
                if (qty in 1..99) {
                    return QuantityNameResult(qty, cleanItemName(restName))
                }
            }
        }

        return QuantityNameResult(1, cleanItemName(trimmed))
    }

    /**
     * Ürün adındaki KDV etiketlerini (%1, %10, %20), gereksiz yıldız ve sembolleri temizler.
     */
    fun cleanItemName(rawName: String): String {
        return rawName
            .replace(Regex("""%\s*\d{1,2}"""), "") // %10, %20, % 8
            .replace(Regex("""\bKDV\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""[*\-_]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    /**
     * Satırın başlık, alt bilgi veya çöp satır olup olmadığını belirler.
     * "POSET", "POSTA", "NAKİT ÇORBA" gibi meşru ürünlerin elenmesini önler.
     */
    fun isBlacklistedHeaderOrFooter(lineText: String): Boolean {
        val normalized = normalizeForComparison(lineText)

        // Eğer meşru bir yemek veya ürün kelimesi içeriyorsa (örn: "NAKİT ÇORBA", "POŞET") çöp değildir!
        for (foodKeyword in FOOD_OR_ITEM_KEYWORDS) {
            if (normalized.contains(foodKeyword)) {
                return false
            }
        }

        // "ARA TOPLAM", "KREDİ KARTI", "FİŞ NO" gibi çok kelimeli başlıklar veya maskeli kart / tarih satırları
        if (normalized.contains("ARA TOPLAM") ||
            normalized.contains("KREDI KARTI") ||
            normalized.contains("FIS NO") ||
            normalized.contains("VERGI DAIRESI") ||
            normalized.contains("BILGI FISI") ||
            lineText.contains("****") ||
            lineText.contains("XXXX", ignoreCase = true) ||
            Regex("""^\d{2}[./]\d{2}[./]\d{2,4}""").containsMatchIn(lineText.trim())
        ) {
            return true
        }

        // Kelime/token sınırlarına göre kontrol
        val tokens = normalized.split(Regex("""[^A-Z0-9]+""")).filter { it.isNotBlank() }
        for (token in tokens) {
            if (token in BLACKLISTED_TOKENS) {
                return true
            }
        }

        // Tek başına ödeme türü olan "NAKİT" satırı (örn: "NAKİT 250,00")
        if (tokens.contains("NAKIT") && !normalized.contains("CORBA")) {
            return true
        }

        return false
    }

    /**
     * Satırın fişin resmi toplam satırı olup olmadığını kontrol eder.
     * "ARA TOPLAM" ve "TOPKDV" satırlarını hariç tutar. Boşluklu "T O P L A M" deseni destekler.
     */
    fun isTotalLine(lineText: String): Boolean {
        val normalized = normalizeForComparison(lineText)

        // Ara toplam, KDV, indirim, puan veya ödeme türü toplamları resmi genel toplam değildir
        if (normalized.contains("ARA TOPLAM") ||
            normalized.contains("TOPKDV") ||
            normalized.contains("TOP KDV") ||
            normalized.contains("TOPLAM KDV") ||
            normalized.contains("TOPLAM INDIRIM") ||
            normalized.contains("TOPLAM ADET") ||
            normalized.contains("KREDI KARTI") ||
            normalized.contains("MAXIPUAN") ||
            normalized.contains("PARAPUAN") ||
            normalized.contains("WORLDPUAN") ||
            normalized.contains("BONUS") ||
            normalized.contains("PUAN")
        ) {
            return false
        }

        val noSpaces = normalized.replace(" ", "")

        return noSpaces.contains("TOPLAM") ||
                noSpaces.contains("GENELTOPLAM") ||
                noSpaces.contains("GENELTOP") ||
                noSpaces.contains("G.TOP") ||
                normalized.contains("ODENECEK")
    }

    /**
     * Türkçe diakritik harfleri ASCII muadillerine çevirerek güvenli karşılaştırma sağlar.
     */
    private fun normalizeForComparison(text: String): String {
        return text.uppercase(TR_LOCALE)
            .replace('İ', 'I')
            .replace('ı', 'i')
            .replace('Ş', 'S')
            .replace('ş', 's')
            .replace('Ç', 'C')
            .replace('ç', 'c')
            .replace('Ğ', 'G')
            .replace('ğ', 'g')
            .replace('Ö', 'O')
            .replace('ö', 'o')
            .replace('Ü', 'U')
            .replace('ü', 'u')
    }
}
