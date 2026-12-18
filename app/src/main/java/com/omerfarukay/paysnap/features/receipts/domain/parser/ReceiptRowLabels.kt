package com.omerfarukay.paysnap.features.receipts.domain.parser

internal object ReceiptRowLabels {
    private val tableHeader = Regex(
        """^(?:URUN(?:LER| ADI)?|ITEMS?(?: DESCRIPTION)?|PRODUCTS?|DESCRIPTION|ARTICULOS?|PRODUITS?|ARTICOL[OI])(?: (?:ADET|QTY|QUANTITY|QUANTITE|CANTIDAD|QUANTITA|KDV|BIRIM FIYAT|UNIT PRICE|PRICE|FIYAT))* (?:TUTAR|AMOUNT|FIYAT|PRICE|PRECIO|MONTANT|IMPORTO)(?: (?:TL|TRY))?$"""
    )
    private val subtotal = Regex("""^(?:ARA\s*TOPLAM|SUB\s*TOTAL|SOUS[- ]TOTAL|SUBTOTALE)(?:\s|:|$)""")
    private val discount = Regex(
        """^(?:(?:GENEL|TOPLAM|SIPARIS) )?(?:INDIRIM(?:I|LER)?|ISKONTO|DISCOUNT|REMISE|SCONTO|DESCUENTO|KUPON|COUPON|VOUCHER|BON DE REDUCTION)(?:\s*[:%\-+]|\s+(?:[₺€$£¥]\s*)?\d|\s*$)"""
    )
    private val fee = Regex(
        """^(?:SERVIS (?:BEDELI|UCRETI)|HIZMET BEDELI|BAHSIS|TESLIMAT (?:BEDELI|UCRETI)|DELIVERY FEE|SERVICE CHARGE|TIP|GRATUITY|FRAIS DE LIVRAISON|GASTOS DE ENVIO|COSTO DI CONSEGNA)(?:\s*[:%]|\s+\d|\s*$)"""
    )
    private val tax = Regex(
        """^(?:TOP\s*KDV|TOPLAM KDV|KDV|VAT|TAX|TVA|IVA)(?:\s*[:%]|\s+\d|\s*$)"""
    )
    private val labeledMetadata = Regex(
        """^(?:(?:PLATFORM )?(?:SIPARIS|ISLEM|FIS|TAKIP|REFERANS|ONAY|POSTA)\s*(?:NO\.?|NUMARASI|KODU)|(?:ODEME )?TARIH(?:I)?|SAAT(?:I)?|ODEME (?:SEKLI|TIPI|TURU)|ADRES|TESLIMAT ADRESI|BINA(?: NO)?|KAT|DAIRE(?: NO)?|APARTMAN(?: NO)?|TELEFON|TEL\.?|MUSTERI(?: NOTU| ADI)?|SIPARIS NOTU|QR(?: ISLEM KODU)?|KAREKOD|ORDER (?:NO\.?|NUMBER|ID)|PHONE|ADDRESS|CUSTOMER(?: NOTE)?|PAYMENT(?: METHOD)?)(?:\s*[:#]|\s+\+?\d|\s*$)"""
    )
    private val dateAndTime = Regex("""(?:^|\s)\d{1,2}[./-]\d{1,2}(?:[./-]\d{2,4})?\s+\d{1,2}[: ]\d{2}(?:\s|$)""")
    private val payment = Regex(
        """^(?:KAPIDA (?:TAHSILAT|ODEME)|KREDI KARTI|NAKIT|PARA USTU|CASH|CARD|CHANGE DUE)(?:\s*:|\s+\d|\s*$)"""
    )
    private val orderHeading = Regex("""^(?:PAKET SIPARIS(?:I)?|PAKET SERVIS|TAKEAWAY ORDER|DELIVERY ORDER)$""")
    private val quantityNoise = Regex("""^[|]+(?=\s*\d{1,2}\s*[xX*])""")

    fun isTableHeader(text: String) = tableHeader.matches(normalize(text))

    fun isAmountHeading(text: String) = normalize(text) in
        setOf("TUTAR", "AMOUNT", "FIYAT", "PRICE", "PRECIO", "MONTANT", "IMPORTO")

    fun isQuantityHeading(text: String) =
        normalize(text) in setOf("ADET", "QTY", "QUANTITY", "QUANTITE", "CANTIDAD", "QUANTITA")

    fun isUnitPriceHeading(text: String) =
        normalize(text) in setOf("BIRIM FIYAT", "UNIT PRICE", "PRIX UNITAIRE", "PRECIO UNITARIO", "PREZZO UNITARIO")

    private val markedQuantityCell = Regex("""(?:[xX×]\s*(\d{1,2})|(\d{1,2})\s*(?:[xX×]|AD(?:ET)?\.?))""", RegexOption.IGNORE_CASE)
    private val bareQuantityCell = Regex("""\d{1,2}""")
    private val weightCell = Regex("""\d{1,4}[.,]\d{1,3}\s*(?:KG|G|GR|LB|OZ)""", RegexOption.IGNORE_CASE)

    fun quantityCell(text: String, markedOnly: Boolean): Int? {
        val cell = text.trim()
        val marked = markedQuantityCell.matchEntire(cell)
        val value = marked?.groupValues?.get(1)?.ifEmpty { marked.groupValues[2] }
            ?: cell.takeIf { !markedOnly && bareQuantityCell.matches(it) }
        return value?.toIntOrNull()?.takeIf { it in 1..99 }
    }

    private val markedTaxRate = Regex("""(?:%\s*\.?\s*(\d{1,2})|(\d{1,2})\s*%)""")
    private val misreadTaxRate = Regex("""(?:[§&sS]\s*\.?\s*(\d{1,2}))""")
    private val dollarMisreadTaxRate = Regex("""(?:\$\s*(\d{1,2}))""")
    private val taxIntegers = setOf(0, 1, 8, 10, 18, 20)
    private val unmarkedRate = Regex("""\d{1,3}""")

    fun isMarkedTaxCell(text: String, allowDollarMisread: Boolean = false): Boolean {
        val trimmed = text.trim()
        val match = markedTaxRate.matchEntire(trimmed)
            ?: misreadTaxRate.matchEntire(trimmed)
            ?: (if (allowDollarMisread) dollarMisreadTaxRate.matchEntire(trimmed) else null)
            ?: return false
        val rateText = match.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: return false
        return rateText.toIntOrNull() in taxIntegers
    }

    fun isUnmarkedTaxCell(text: String): Boolean =
        unmarkedRate.matches(text.trim()) && text.trim().toIntOrNull() in taxIntegers

    fun isPaddedTaxCell(text: String): Boolean =
        text.trim().let { it.length == 3 && it.startsWith('0') && isUnmarkedTaxCell(it) }

    fun isWeightCell(text: String): Boolean = weightCell.matches(text.trim())

    fun isSubtotal(text: String) = subtotal.containsMatchIn(normalize(text))

    fun isDiscount(text: String) = discount.containsMatchIn(normalize(text))

    private val longerDiscountLabels = listOf("INDIRIM", "ISKONTO", "DISCOUNT", "REMISE", "SCONTO", "DESCUENTO")

    fun isNearDiscountLabel(text: String): Boolean {
        val term = normalize(text).trimEnd(':')
        return longerDiscountLabels.any { label ->
            term.length == label.length && term.all { it.isLetter() } &&
                term.indices.count { term[it] != label[it] } == 1
        }
    }

    fun isFee(text: String) = fee.containsMatchIn(normalize(text))

    fun isTax(text: String) = tax.containsMatchIn(normalize(text))

    private val explicitQuantity = Regex("""^\d{1,2}\s*(?:[xX×*](?=\s*\p{L}|\s|$)|(?:AD(?:ET)?)(?:[.\s]|$))""", RegexOption.IGNORE_CASE)
    private val ambiguousQuantity = Regex("""^[ILl|]\s*[xX×]\s*\p{L}""")

    fun hasExplicitQuantity(text: String) = explicitQuantity.containsMatchIn(text.trimStart())

    fun hasAmbiguousQuantity(text: String) = ambiguousQuantity.containsMatchIn(text.trimStart())

    fun isOrderHeading(text: String) = orderHeading.matches(normalize(text))

    fun isNonProduct(text: String): Boolean {
        val normalized = normalize(text)
        return tax.containsMatchIn(normalized) || labeledMetadata.containsMatchIn(normalized) ||
            payment.containsMatchIn(normalized) || isOrderHeading(text) || dateAndTime.containsMatchIn(text)
    }

    fun cleanName(text: String): String = text.replace("&amp;", "&", ignoreCase = true)

    fun cleanProductRow(text: String): String = cleanName(text).replace(quantityNoise, "").trimStart()

    private fun normalize(text: String) = ReceiptTextTokenizer.normalizeForComparison(text)
        .trim().replace(Regex("""\s+"""), " ")
}
