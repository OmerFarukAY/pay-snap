package com.omerfarukay.paysnap.features.receipts.domain.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptTextTokenizerTest {

    @Test
    fun parsePriceKurus_standardFormats() {
        assertEquals(14000L, ReceiptTextTokenizer.parsePriceKurus("*140,00")?.kurus)
        assertEquals(28050L, ReceiptTextTokenizer.parsePriceKurus("280.50 TL")?.kurus)
        assertEquals(125000L, ReceiptTextTokenizer.parsePriceKurus("1.250,00 ₺")?.kurus)
        assertEquals(28000L, ReceiptTextTokenizer.parsePriceKurus("280")?.kurus)
        assertEquals(-500L, ReceiptTextTokenizer.parsePriceKurus("-5,00")?.kurus)
        assertEquals(-1500L, ReceiptTextTokenizer.parsePriceKurus("15,00-")?.kurus)
    }

    @Test
    fun parsePriceKurus_ocrLetterCorrections() {
        // "O" -> "0", "l" -> "1"
        val result1 = ReceiptTextTokenizer.parsePriceKurus("1O,OO")
        assertNotNull(result1)
        assertEquals(1000L, result1?.kurus)
        assertTrue(result1?.correctionApplied == true)

        val result2 = ReceiptTextTokenizer.parsePriceKurus("l40,00")
        assertNotNull(result2)
        assertEquals(14000L, result2?.kurus)
        assertTrue(result2?.correctionApplied == true)
    }

    @Test
    fun parsePriceKurus_garbageReturnsNull() {
        assertNull(ReceiptTextTokenizer.parsePriceKurus("XYZ"))
        assertNull(ReceiptTextTokenizer.parsePriceKurus("LAHMACUN"))
        assertNull(ReceiptTextTokenizer.parsePriceKurus(""))
    }

    @Test
    fun extractQuantityAndName_explicitAndMeasurementUnits() {
        // Açık adetler
        val q1 = ReceiptTextTokenizer.extractQuantityAndName("2 ADET LAHMACUN")
        assertEquals(2, q1.quantity)
        assertEquals("LAHMACUN", q1.name)

        val q2 = ReceiptTextTokenizer.extractQuantityAndName("3x KOLA")
        assertEquals(3, q2.quantity)
        assertEquals("KOLA", q2.name)

        // Ölçü birimleri adet DEĞİLDİR
        val q3 = ReceiptTextTokenizer.extractQuantityAndName("7 UP KUTU")
        assertEquals(1, q3.quantity)
        assertEquals("7 UP KUTU", q3.name)

        val q4 = ReceiptTextTokenizer.extractQuantityAndName("500 ML SU")
        assertEquals(1, q4.quantity)
        assertEquals("500 ML SU", q4.name)

        // "qty x unit = total" deseni
        val q5 = ReceiptTextTokenizer.extractQuantityAndName("2 x 140,00 = 280,00 LAHMACUN")
        assertEquals(2, q5.quantity)
        assertEquals(28000L, q5.explicitTotalKurus)
        assertEquals("LAHMACUN", q5.name)
    }

    @Test
    fun isBlacklistedHeaderOrFooter_wordBoundariesDoNotDropLegitimateItems() {
        // POS kelimesi "POSET" veya "POSTA" içinde geçiyor ama elenmemeli!
        assertFalse(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("POSET 0,25"))
        assertFalse(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("POSTA 15,00"))

        // NAKİT kelimesi meşru yemek adında geçiyorsa elenmemeli!
        assertFalse(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("NAKİT ÇORBA"))

        // Gerçek çöp satırlar elenmeli
        assertTrue(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("MERSİS NO: 0123456789"))
        assertTrue(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("VERGİ DAİRESİ: BEYOĞLU"))
        assertTrue(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("KDV %10"))
        assertTrue(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("KREDİ KARTI"))
    }

    @Test
    fun isTotalLine_detectsTotalAndIgnoresAraToplam() {
        assertTrue(ReceiptTextTokenizer.isTotalLine("GENEL TOPLAM 540,00"))
        assertTrue(ReceiptTextTokenizer.isTotalLine("TOPLAM 350,00"))
        assertTrue(ReceiptTextTokenizer.isTotalLine("T O P L A M * 420,00")) // Boşluklu varyant

        assertFalse(ReceiptTextTokenizer.isTotalLine("ARA TOPLAM 300,00"))
        assertFalse(ReceiptTextTokenizer.isTotalLine("TOPKDV 45,00"))
    }

    @Test
    fun normalizeAndBlacklist_nfdDiacriticsAndWordBoundaries() {
        assertTrue(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("KASÍYER : 015"))
        assertTrue(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("ĪRSALİYE NO: 123"))
        assertTrue(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("ISLETME NO: 192707404"))
        assertTrue(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("ETTN: ABC-123"))
        assertTrue(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("E-ARŞIV FATURA"))
        assertTrue(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("TERM. NO: EC481340"))
        assertTrue(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("MONEY ILE BU FIŞINIZDE 25,35TL INDIRIMLI ALIŞVERIŞ"))
        assertTrue(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("1559 1761/004/312 - 25/11/26 13:20 A2-04"))
        assertTrue(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("XXXX X X x X KKKXXXX"))

        assertFalse(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("ET DONER 250,00"))
        assertFalse(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("500 ML SU 10,00"))
        assertFalse(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("POSET 0,25"))
        assertFalse(ReceiptTextTokenizer.isBlacklistedHeaderOrFooter("% 30 % INDIRIM"))
    }

    @Test
    fun cleanItemName_preservesDiscountPercentAndStripsKdv() {
        assertEquals("% 30 % INDIRIM", ReceiptTextTokenizer.cleanItemName("% 30 % INDIRIM"))
        assertEquals("% 30 % INDIRIM", ReceiptTextTokenizer.cleanItemName("% 30 % INDIRIM X1"))
        assertEquals("MIGROS PLASTIK POSET", ReceiptTextTokenizer.cleanItemName("MIGROS PLASTIK POSET %20"))
        assertEquals("MIGROS PLASTIK POSET", ReceiptTextTokenizer.cleanItemName("MIGROS PLASTIK POSET 20"))
        assertEquals("PARLIAMENT MIDNIGHT", ReceiptTextTokenizer.cleanItemName("PARLIAMENT MIDNIGHT 0"))
        assertEquals("PARLIAMENT MIDNIGHT", ReceiptTextTokenizer.cleanItemName("PARLIAMENT MIDNIGHT X0"))
        assertEquals("%100 DANA SUCUK", ReceiptTextTokenizer.cleanItemName("%100 DANA SUCUK"))
        assertEquals("TRUFFLE", ReceiptTextTokenizer.cleanItemName("TRUFFLE $10"))
        assertEquals("SORREL", ReceiptTextTokenizer.cleanItemName("SORREL §10"))
        assertEquals("NUGGET", ReceiptTextTokenizer.cleanItemName("NUGGET s10"))
    }

    @Test
    fun isTotalLine_rejectsLoyaltyAndOcrVariantTotals() {
        assertFalse(ReceiptTextTokenizer.isTotalLine("TOPLAM MAXIPUAN : 4,48 TL"))
        assertFalse(ReceiptTextTokenizer.isTotalLine("TOPLAM MAX1PUAN 4,48"))
        assertFalse(ReceiptTextTokenizer.isTotalLine("KAZANILAN PUAN 0,50"))
        assertFalse(ReceiptTextTokenizer.isTotalLine("TOPLAM CHIPPARA 12,00"))
    }
}

