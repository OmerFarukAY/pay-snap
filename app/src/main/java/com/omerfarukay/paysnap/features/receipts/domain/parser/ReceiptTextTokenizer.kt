package com.omerfarukay.paysnap.features.receipts.domain.parser

import java.text.Normalizer
import java.util.Locale
import kotlin.math.max

data class PriceParseResult(
    val kurus: Long,
    val correctionApplied: Boolean
)

data class QuantityNameResult(
    val quantity: Int,
    val name: String,
    val explicitTotalKurus: Long? = null,
    val explicitTotalNeedsReview: Boolean = false,
)

object ReceiptTextTokenizer {

    private val TR_LOCALE = Locale.forLanguageTag("tr-TR")
    private val GROUPED_WHOLE = Regex("""\d{1,3}(?:([.,])\d{3})(?:\1\d{3})*""")
    private val COMBINING_MARKS_REGEX = Regex("""\p{M}+""")

    private val BLACKLISTED_TOKENS = setOf(
        "MERSIS", "VERGI", "VKN", "TCKN", "KASIYER", "TOPKDV",
        "KDV", "EKU", "ZNO", "TARIH", "TARIK", "SAAT", "KREDIKARTI",
        "MASA", "ADISYON", "GARSON", "POS", "ONAY", "BANKA",
        "MATRAH", "PARA", "USTU", "EARSIV", "ARSIV", "EFATURA", "ETTN", "TELEFON",
        "FATURA", "IRSALIYE", "SERI", "SIRA", "MUSTERI", "ISYERI", "ISLETME",
        "TERM", "TERMINAL", "BOLUM", "SATIS", "MAXIPUAN", "KAZANILAN",
        "REFERANS", "REF", "KAREKOD", "TRKAREKOD", "BELGEYI", "SAKLAYINIZ",
        "MONEY", "INDIRIMLI", "ALISVERIS", "FISINIZDE", "TEBRIKLER", "BILGI", "IBAN",
        "PROVIZYON", "TEMASSIZ", "SLIP", "VISA", "MASTERCARD", "TROY",
        "MALI", "DEGERI", "YOKTUR",
        "SUBTOTAL", "TAX", "VAT", "CASH", "CHANGE"
    )

    private val FOOD_OR_ITEM_KEYWORDS = setOf(
        "CORBA", "CORBASI", "DONER", "PIZZA", "KEBAP", "KEBABI", "TAVUK", "ET",
        "SALATA", "BURGER", "KOFTE", "PILAV", "TATLI", "KAHVE", "CAY", "KADAYIF",
        "POSET", "POSETI", "POSTA", "SU", "AYRAN", "KOLA", "FANTA", "SODA"
    )

    private val DISCOUNT_KEYWORDS = setOf(
        "INDIRIM", "DISCOUNT", "IADE", "KAMPANYA", "ISKONTO", "TENZILAT", "PROMOSYON", "KUPON", "IKRAM"
    )

    private val LOYALTY_PUAN_REGEX = Regex("""(?:MAX[I1L|]?|PARA|WORLD|CHIP|BONUS)?PUA[NM]""")
    private val KAZANILAN_REGEX = Regex("""KAZAN[I1L|]LAN""")
    private val ONAY_KODU_REGEX = Regex("""[O0]NAY\s*K[O0]DU""")
    private val ORTAK_POS_REGEX = Regex("""[O0]RTAK\s*P[O0]S""")
    private val BOLUM_REGEX = Regex("""\bB[O0]L[UÜ]M\b""")
    private val CHIPPARA_REGEX = Regex("""CH[I1L|]PPARA""")
    private val MONEY_ILE_REGEX = Regex("""M[O0]NEY\s*[I1L|]LE""")
    private val ISLETME_NO_REGEX = Regex("""[I1L|]SLETME\s*N[O0]""")
    private val ISYERI_NO_REGEX = Regex("""[I1L|]SYER[I1L|]\s*N[O0]""")
    private val TERM_NO_REGEX = Regex("""TERM(?:[I1L|]NAL)?\s*N[O0]|TERM[I1L|]NAL""")

    private val MEASUREMENT_UNITS = setOf(
        "UP", "ML", "CL", "L", "LT", "LITRE", "GR", "G", "GRAM", "KG", "KILO",
        "CM", "MM", "VOL", "NO", "NUMARA", "LI", "LU"
    )

    /**
     * Türkçe fiş formatlarındaki fiyatı ayrıştırıp kuruş cinsinden (Long) döndürür.
     * Negatif indirimleri (-5,00, *-25,35), binlik ayıraçları (1.250,00), tamsayıları (280) ve
     * fiyat sütunundaki OCR harf hatalarını (O->0, l/I->1, S->5) düzeltir.
     */
    fun parsePriceKurus(rawToken: String): PriceParseResult? {
        var text = rawToken.trim()
        if (text.isEmpty()) return null

        // "50,00 I" veya "50,00 S" gibi boşlukla ayrılmış OCR yanlış ₺ okumalarını boşluk silmeden önce temizle
        text = text.replace(Regex("""(\d[.,]\d{2})\s+[Il|StLT₺€$£¥]+$"""), "$1")

        // Para birimi sembolleri ve yıldızları önce temizle ki "*-25,35", "$12.50" ve "15,00- TL" doğru algılansın
        text = text.replace(Regex("""^(?:[*\s₺€$£¥]|(?i:TRY|USD|EUR|GBP|TL|TI|T1))+"""), "")
        text = text.replace(Regex("""(?:[*\s₺€$£¥]|(?i:TRY|USD|EUR|GBP|TL|TI|T1))+$"""), "")
        text = text.trim()

        val isNegative = text.startsWith("-") || text.endsWith("-")

        text = text.replace(Regex("""^(?:[*\s₺€$£¥\-]|(?i:TRY|USD|EUR|GBP|TL|TI|T1))+"""), "")
        text = text.replace(Regex("""(?:[*\s₺€$£¥\-]|(?i:TRY|USD|EUR|GBP|TL|TI|T1))+$"""), "")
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
                'B', 'b' -> {
                    // A decimal separator helps distinguish prices from product codes such as B12.
                    if ('.' !in text && ',' !in text) return null
                    correctedBuilder.append('8')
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

        val fractionalDigits = if (lastSepIndex == -1) 0 else cleaned.length - lastSepIndex - 1
        val hasDecimal = fractionalDigits in 1..2
        val whole = if (hasDecimal) cleaned.substring(0, lastSepIndex) else cleaned
        val validWhole = whole.all { it in '0'..'9' } ||
            (GROUPED_WHOLE.matches(whole) && (!hasDecimal || cleaned[lastSepIndex] !in whole))
        if (!validWhole || whole.isEmpty() && !hasDecimal) return null

        try {
            val integerDigits = whole.replace(".", "").replace(",", "")
            val wholeUnits = if (integerDigits.isEmpty()) 0L else integerDigits.toLong()
            val minorUnits = if (hasDecimal) {
                cleaned.substring(lastSepIndex + 1).padEnd(2, '0').toLong()
            } else {
                0L
            }
            val kurus = Math.addExact(Math.multiplyExact(wholeUnits, 100L), minorUnits)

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
            """^(\d+)\s*[xX×*]\s*([\d.,]+)\s*=\s*([\d.,]+)\s+(.+)"""
        ).find(trimmed)

        if (qtyMultiplicationMatch != null) {
            val (qtyStr, unitStr, totalStr, restName) = qtyMultiplicationMatch.destructured
            val qty = qtyStr.toIntOrNull()
            if (qty != null && qty in 1..99) {
                val unit = parsePriceKurus(unitStr)
                val printed = parsePriceKurus(totalStr)
                val computed = unit?.let {
                    runCatching { Math.multiplyExact(it.kurus, qty.toLong()) }.getOrNull()
                }
                val fractionalDigits = totalStr.substringAfterLast('.').substringAfterLast(',').length
                val incompleteFraction = ('.' in totalStr || ',' in totalStr) && fractionalDigits == 1
                val needsReview = printed == null || printed.kurus != computed ||
                    printed.correctionApplied || unit?.correctionApplied == true || incompleteFraction
                return QuantityNameResult(qty, cleanItemName(restName), printed?.kurus, needsReview)
            }
        }

        // 2. Durum: Açık adet belirteçleri: "2 AD LAHMACUN", "1 ADET", "2x", "2 *"
        val explicitQtyMatch = Regex(
            """^(\d{1,2})\s*(?:[xX×*](?:\s*(?=\p{L})(.*)|\s*)|(?:ADET|AD\.?)(?:\s+(.*))?)$""",
            RegexOption.IGNORE_CASE
        ).find(trimmed)

        if (explicitQtyMatch != null) {
            val qtyStr = explicitQtyMatch.groupValues[1]
            val restName = explicitQtyMatch.groupValues[2].ifBlank { explicitQtyMatch.groupValues[3] }
            val qty = qtyStr.toIntOrNull()
            if (qty != null && qty in 1..99) {
                return QuantityNameResult(qty, cleanItemName(restName))
            }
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
     * Satırın indirim/iade/kampanya satırı olup olmadığını kontrol eder.
     */
    fun isDiscountLine(text: String): Boolean {
        val normalized = normalizeForComparison(text)
        return DISCOUNT_KEYWORDS.any { normalized.contains(it) }
    }

    /**
     * "SU", "ET" gibi 2 harfli meşru ürün adlarını tanımlar.
     */
    fun isKnownShortItemName(text: String): Boolean {
        val tokens = normalizeForComparison(text)
            .split(Regex("""[^A-Z0-9]+"""))
            .filter { it.isNotBlank() }
        return tokens.any { it in FOOD_OR_ITEM_KEYWORDS }
    }

    /**
     * Ürün adındaki KDV etiketlerini (%1, %10, %20), sarkan KDV oranlarını (20, 0, X1, X0),
     * gereksiz yıldız ve sembolleri temizler; indirim satırlarındaki "% 30 % INDIRIM" oranını korur.
     */
    fun cleanItemName(rawName: String): String {
        var cleaned = rawName
            .replace(Regex("""\bKDV\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""[*\-_]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        if (!isDiscountLine(cleaned)) {
            // %0, %1, %8, %10, %18, %20 gibi 1-2 haneli KDV etiketlerini sil (%100'ü bozma)
            cleaned = cleaned.replace(Regex("""%\s*\d{1,2}(?!\d)"""), "")
            // Termal fişlerde '%' yerine OCR'ın '$', '§', '&' veya 's/S' olarak okuduğu KDV etiketlerini temizle
            cleaned = cleaned.replace(Regex("""(?:^|\s)[$§&]\s*(?:0|1|8|10|18|20)(?=\s|$)"""), " ")
            cleaned = cleaned.replace(
                Regex("""(?<=[A-Za-zÇĞİÖŞÜçğıöşü]{2})\s+[sS]\s*(?:0|1|8|10|18|20)\s*$"""),
                ""
            )
            // Ürün adının sonuna sızmış KDV oranını veya X0/X1/X8/X10/X18/X20 belirtecini temizle
            cleaned = cleaned.replace(
                Regex("""(?<=[A-Za-zÇĞİÖŞÜçğıöşü]{2})\s+(?:[xX]\s*)?(?:0|1|8|10|18|20)\s*$"""),
                ""
            )
        } else {
            // İndirim satırlarında "% 30 % INDIRIM" korunur; yalnızca sondaki KDV/adet bayrağı (X1, X0 vb.) temizlenir
            cleaned = cleaned.replace(Regex("""\s+[xX]\s*(?:0|1|8|10|18|20)\s*$"""), "")
        }

        return cleaned.replace(Regex("""\s+"""), " ").trim()
    }

    /**
     * Satırın başlık, alt bilgi veya çöp satır olup olmadığını belirler.
     * Kelime sınırı eşleştirmesi ile "ISLETME"/"ETTN" gibi kelimelerin "ET" yüzünden kaçmasını önler,
     * "POSET", "POSTA", "NAKİT ÇORBA", "ET DONER", "500 ML SU" gibi meşru ürünleri korur.
     */
    fun isBlacklistedHeaderOrFooter(lineText: String, hasProductEvidence: Boolean = false): Boolean {
        val normalized = normalizeForComparison(lineText)
        val tokens = normalized.split(Regex("""[^A-Z0-9]+""")).filter { it.isNotBlank() }

        // Çok kelimeli kesin başlık/alt bilgi, maskeli kart, tarih veya tekrarlayan OCR gürültüsü
        // (yemek/ürün koruması öncesinde kontrol edilir; örn. "ET KEBAP VERGI DAIRESI", "KAHVE DUNYASI 25/11/2026")
        if (normalized.contains("ARA TOPLAM") ||
            normalized.contains("TOPLAM INDIRIM") ||
            normalized.contains("TOPLAM ADET") ||
            normalized.contains("TOTAL ITEMS") ||
            normalized.contains("SUB TOTAL") ||
            normalized.contains("CREDIT CARD") ||
            normalized.contains("CHANGE DUE") ||
            normalized.contains("KREDI KARTI") ||
            normalized.contains("FIS NO") ||
            normalized.contains("VERGI DAIRESI") ||
            normalized.contains("BILGI FISI") ||
            normalized.contains("E-ARSIV") ||
            normalized.contains("E ARSIV") ||
            normalized.contains("EARSIV") ||
            normalized.contains("E-FATURA") ||
            normalized.contains("E FATURA") ||
            normalized.contains("ORTAK POS") ||
            normalized.contains("ONAY KODU") ||
            normalized.contains("ISLETME NO") ||
            normalized.contains("ISYERI NO") ||
            normalized.contains("TERM NO") ||
            normalized.contains("PARA USTU") ||
            Regex("""\bTEL\s*[:.]?\s*\+?\d""").containsMatchIn(normalized) ||
            tokens.any { it == "MERSIS" || it == "VKN" || it == "TCKN" || it == "ETTN" } ||
            lineText.contains("****") ||
            lineText.contains("XXXX", ignoreCase = true) ||
            Regex("""[*xX#]{3,}""").containsMatchIn(lineText) ||
            Regex("""([A-Z])\1{3,}""").containsMatchIn(normalized) ||
            Regex("""\b\d{2}[./]\d{2}[./]\d{2,4}\b""").containsMatchIn(lineText) ||
            (normalized.count { it.isLetter() } < 2 && !Regex("""^[A-Z]\d{2,4}$""").matches(normalized))
        ) {
            return true
        }

        // Kelime sınırında meşru yemek veya ürün kelimesi varsa (örn. "POSET", "NAKİT ÇORBA", "500 ML SU") çöp değildir
        if (hasProductEvidence || tokens.any { it in FOOD_OR_ITEM_KEYWORDS }) {
            return false
        }

        for (token in tokens) {
            if (token in BLACKLISTED_TOKENS) {
                return true
            }
        }

        // Tek başına ödeme türü olan "NAKİT" satırı (örn: "NAKİT 250,00")
        if (tokens.contains("NAKIT") && !tokens.contains("CORBA") && !tokens.contains("CORBASI")) {
            return true
        }

        return false
    }

    /**
     * Ürün gövdesi tamamlandıktan sonra gelen POS slip / sadakat puanı alt bilgi bloğunu tespit eder.
     * Bu sınırın altındaki satırlar ürün veya birincil toplam olarak alınmaz.
     */
    fun isPosOrLoyaltyFooterCutoff(lineText: String): Boolean {
        val normalized = normalizeForComparison(lineText)
        return LOYALTY_PUAN_REGEX.containsMatchIn(normalized) ||
            KAZANILAN_REGEX.containsMatchIn(normalized) ||
            ONAY_KODU_REGEX.containsMatchIn(normalized) ||
            ORTAK_POS_REGEX.containsMatchIn(normalized) ||
            BOLUM_REGEX.containsMatchIn(normalized) ||
            CHIPPARA_REGEX.containsMatchIn(normalized) ||
            MONEY_ILE_REGEX.containsMatchIn(normalized) ||
            ISLETME_NO_REGEX.containsMatchIn(normalized) ||
            ISYERI_NO_REGEX.containsMatchIn(normalized) ||
            TERM_NO_REGEX.containsMatchIn(normalized) ||
            normalized.contains("PROVIZYON") ||
            normalized.contains("KREDI KARTI") ||
            normalized.contains("PARA USTU") ||
            normalized.contains("BELGEYI SAKLAYINIZ") ||
            lineText.contains("****")
    }

    /**
     * Satırın fişin resmi toplam satırı olup olmadığını kontrol eder.
     * "ARA TOPLAM", "TOPKDV" ve sadakat puanı satırlarını hariç tutar. Boşluklu "T O P L A M" destekler.
     */
    fun isTotalLine(lineText: String): Boolean {
        val normalized = normalizeForComparison(lineText)

        // Ara toplam, KDV, indirim, puan veya ödeme türü toplamları resmi genel toplam değildir
        if (normalized.contains("ARA TOPLAM") ||
            normalized.contains("SUBTOTAL") ||
            normalized.contains("SUB TOTAL") ||
            normalized.contains("TOTAL TAX") ||
            normalized.contains("TOTAL VAT") ||
            normalized.contains("TOTAL ITEMS") ||
            normalized.contains("TOPKDV") ||
            normalized.contains("TOP KDV") ||
            normalized.contains("TOPLAM KDV") ||
            normalized.contains("TOPLAM INDIRIM") ||
            normalized.contains("TOPLAM ADET") ||
            normalized.contains("KREDI KARTI") ||
            normalized.contains("MAXIPUAN") ||
            normalized.contains("MAX1PUAN") ||
            normalized.contains("MAXIPUAM") ||
            normalized.contains("PARAPUAN") ||
            normalized.contains("WORLDPUAN") ||
            normalized.contains("CHIPPARA") ||
            normalized.contains("KAZANILAN") ||
            normalized.contains("MONEY") ||
            normalized.contains("BONUS") ||
            normalized.contains("PUAN")
        ) {
            return false
        }

        val noSpaces = normalized.replace(" ", "")
        val tokens = normalized.split(Regex("""[^A-Z0-9]+""")).filter { it.isNotBlank() }

        return noSpaces.contains("TOPLAM") ||
            noSpaces.contains("GENELTOPLAM") ||
            noSpaces.contains("GENELTOP") ||
            noSpaces.contains("G.TOP") ||
            normalized.contains("ODENECEK") ||
            normalized.contains("GRAND TOTAL") ||
            normalized.contains("AMOUNT DUE") ||
            normalized.contains("BALANCE DUE") ||
            tokens.any { it == "TOTAL" || it == "TOTALE" }
    }

    /**
     * Türkçe ve OCR kaynaklı yabancı diakritik harfleri (Í, Ī, Â vb.)
     * NFD ayrıştırması ile ASCII muadillerine çevirir.
     */
    fun normalizeForComparison(text: String): String {
        val preMapped = text.uppercase(TR_LOCALE)
            .replace('İ', 'I')
            .replace('ı', 'I')
            .replace('Ş', 'S')
            .replace('Ç', 'C')
            .replace('Ğ', 'G')
            .replace('Ö', 'O')
            .replace('Ü', 'U')
        val decomposed = Normalizer.normalize(preMapped, Normalizer.Form.NFD)
        return decomposed
            .replace(COMBINING_MARKS_REGEX, "")
            .uppercase(Locale.ROOT)
    }
}
