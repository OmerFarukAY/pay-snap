package com.omerfarukay.paysnap.features.receipts.domain.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiResultParserTest {
    @Test
    fun structuredRepairRejectsUnreadableOrPartialFinancialFields() {
        val complete = """{"merchantName":null,"currencyCode":"TRY","hasUnreadableFields":false,
            "detectedTotalText":"12,00","discountText":"3,00",
            "items":[{"name":"Tea","quantity":3,"priceText":"15,00"},{"name":"Bag","quantity":1,"priceText":"0,00"}]}"""
        val result = AiResultParser.parseStructured(complete).getOrThrow()
        assertEquals(listOf(1500L, 0L, -300L), result.items.map { it.totalPriceKurus })
        assertEquals(1200L, result.aiDetectedTotalKurus)
        assertTrue(result.items.all { it.confidenceWarning })
        assertTrue(AiResultParser.parseStructured(complete.replace("false", "true")).isFailure)
        assertTrue(AiResultParser.parseStructured(complete.replace("\"15,00\"", "null")).isFailure)
        assertTrue(AiResultParser.parseStructured(complete.replace("\"12,00\"", "null")).isFailure)
        assertTrue(AiResultParser.parseStructured(complete.replace("\"3,00\"", "\"6,00\"")).isFailure)
        assertTrue(AiResultParser.parseStructured(complete.replace("\"TRY\"", "\"USD\"")).isFailure)
        assertTrue(AiResultParser.parseStructured(complete.replace("\"15,00\"", "\"15,0\"")).isFailure)
    }


    @Test
    fun parse_validStandardJson_success() {
        val json = """
            {
                "merchantName": "Kardeşler Kebap",
                "detectedTotalText": "450,00 ₺",
                "items": [
                    { "name": "Adana Kebap", "quantity": 2, "priceText": "300,00" },
                    { "name": "Kola", "quantity": 3, "priceText": "150,00" }
                ]
            }
        """.trimIndent()

        val result = AiResultParser.parse(json)
        assertTrue(result.isSuccess)

        val data = result.getOrThrow()
        assertEquals("Kardeşler Kebap", data.merchantName)
        assertEquals(45000L, data.aiDetectedTotalKurus)
        assertEquals(2, data.items.size)

        val item1 = data.items[0]
        assertEquals("Adana Kebap", item1.name)
        assertEquals(2, item1.quantity)
        assertEquals(30000L, item1.totalPriceKurus)
        assertEquals(15000L, item1.unitPriceKurus)
        assertFalse(item1.confidenceWarning)
        assertFalse(data.items[1].confidenceWarning)

        assertEquals(45000L, data.calculatedTotalKurus)
        assertTrue(data.isAiTotalMatched)
    }

    @Test
    fun parse_markdownFencedJson_strippedAndParsed() {
        val json = """
            ```json
            {
                "merchantName": "Cafe Nero",
                "detectedTotalText": "120",
                "items": [
                    { "name": "Filtre Kahve", "quantity": 1, "priceText": "120" }
                ]
            }
            ```
        """.trimIndent()

        val result = AiResultParser.parse(json)
        assertTrue(result.isSuccess)

        val data = result.getOrThrow()
        assertEquals("Cafe Nero", data.merchantName)
        assertEquals(12000L, data.aiDetectedTotalKurus)
        assertEquals(1, data.items.size)
        assertEquals(12000L, data.items[0].totalPriceKurus)
        assertTrue(data.isAiTotalMatched)
    }

    @Test
    fun parse_extraUnexpectedFields_ignoredSafely() {
        val json = """
            {
                "merchantName": "BIM Market",
                "unexpectedField": 12345,
                "notes": "some notes",
                "items": [
                    { "name": "Süt", "quantity": 1, "priceText": "35,50", "extra": true }
                ]
            }
        """.trimIndent()

        val result = AiResultParser.parse(json)
        assertTrue(result.isSuccess)
        val data = result.getOrThrow()
        assertEquals("BIM Market", data.merchantName)
        assertEquals(1, data.items.size)
        assertEquals(3550L, data.items[0].totalPriceKurus)
    }

    @Test
    fun parse_stringLengthOver100_truncatedTo100() {
        val longName = "A".repeat(150)
        val longMerchant = "B".repeat(120)
        val json = """
            {
                "merchantName": "$longMerchant",
                "items": [
                    { "name": "$longName", "quantity": 1, "priceText": "50,00" }
                ]
            }
        """.trimIndent()

        val result = AiResultParser.parse(json)
        assertTrue(result.isSuccess)
        val data = result.getOrThrow()
        assertEquals(100, data.merchantName?.length)
        assertEquals(100, data.items[0].name.length)
    }

    @Test
    fun parse_invalidQuantities_rejectedRatherThanClamped() {
        val json = """
            {
                "items": [
                    { "name": "Geçersiz Adet 0", "quantity": 0, "priceText": "50,00" },
                    { "name": "Geçersiz Adet Eksi", "quantity": -2, "priceText": "50,00" },
                    { "name": "Geçersiz Adet Aşırı", "quantity": 150, "priceText": "50,00" },
                    { "name": "Geçerli Kalem", "quantity": 3, "priceText": "60,00" }
                ]
            }
        """.trimIndent()

        val result = AiResultParser.parse(json)
        assertTrue(result.isSuccess)
        val data = result.getOrThrow()
        assertEquals(1, data.items.size)
        assertEquals("Geçerli Kalem", data.items[0].name)
        assertEquals(3, data.items[0].quantity)
    }

    @Test
    fun parse_zeroAndHugePrices_rejected() {
        val json = """
            {
                "items": [
                    { "name": "Sıfır Fiyat 1", "quantity": 1, "priceText": "0" },
                    { "name": "Sıfır Fiyat 2", "quantity": 1, "priceText": "0,00" },
                    { "name": "Aşırı Büyük Fiyat", "quantity": 1, "priceText": "2.000.000,00" },
                    { "name": "Geçerli Fiyat", "quantity": 1, "priceText": "100,00" }
                ]
            }
        """.trimIndent()

        val result = AiResultParser.parse(json)
        assertTrue(result.isSuccess)
        val data = result.getOrThrow()
        assertEquals(1, data.items.size)
        assertEquals("Geçerli Fiyat", data.items[0].name)
        assertEquals(10000L, data.items[0].totalPriceKurus)
    }

    @Test
    fun parse_negativePrice_allowedOnlyForDiscounts() {
        val json = """
            {
                "items": [
                    { "name": "Rastgele Ürün", "quantity": 1, "priceText": "-20,00" },
                    { "name": "KAMPANYA İNDİRİMİ", "quantity": 1, "priceText": "-15,00" },
                    { "name": "Normal Lahmacun", "quantity": 1, "priceText": "100,00" }
                ]
            }
        """.trimIndent()

        val result = AiResultParser.parse(json)
        assertTrue(result.isSuccess)
        val data = result.getOrThrow()
        // Rastgele Ürün negatif olduğu için ve indirim adı taşımadığı için elenir
        // KAMPANYA İNDİRİMİ ve Normal Lahmacun kabul edilir
        assertEquals(2, data.items.size)
        assertEquals("KAMPANYA İNDİRİMİ", data.items[0].name)
        assertEquals(-1500L, data.items[0].totalPriceKurus)
        assertEquals("Normal Lahmacun", data.items[1].name)
        assertEquals(10000L, data.items[1].totalPriceKurus)
    }

    @Test
    fun parse_emptyItems_returnsFailure() {
        val json1 = """{ "items": [] }"""
        val json2 = """{ "merchantName": "Yalnızca Mekan" }"""

        assertTrue(AiResultParser.parse(json1).isFailure)
        assertTrue(AiResultParser.parse(json2).isFailure)
    }

    @Test
    fun parse_totalMismatch_parsedSuccessfullyWithMismatchFlag() {
        val json = """
            {
                "detectedTotalText": "500,00",
                "items": [
                    { "name": "Pizza", "quantity": 1, "priceText": "350,00" }
                ]
            }
        """.trimIndent()

        val result = AiResultParser.parse(json)
        assertTrue(result.isSuccess)
        val data = result.getOrThrow()
        assertEquals(50000L, data.aiDetectedTotalKurus)
        assertEquals(35000L, data.calculatedTotalKurus)
        assertFalse(data.isAiTotalMatched)
        assertTrue(data.items[0].confidenceWarning)
    }

    @Test
    fun parse_malformedAndGarbageJson_neverThrows_returnsFailure() {
        val result1 = AiResultParser.parse("Bu bir JSON değil")
        val result2 = AiResultParser.parse("{ bozuk json: }")
        val result3 = AiResultParser.parse(null)
        val result4 = AiResultParser.parse("")

        assertTrue(result1.isFailure)
        assertTrue(result2.isFailure)
        assertTrue(result3.isFailure)
        assertTrue(result4.isFailure)
    }

    @Test
    fun parse_migrosAiRepairedReceipt_withDiscountAndMatchedTotal_noConfidenceWarnings() {
        val migrosJson = """
            {
                "merchantName": "MIGROS TICARET A.Ş.",
                "detectedTotalText": "335,10 ₺",
                "items": [
                    { "name": "CALVE IKILI SET", "quantity": 1, "priceText": "149,95" },
                    { "name": "DUDOMI KORILI NOODLE", "quantity": 1, "priceText": "84,50" },
                    { "name": "% 30 % INDIRIM", "quantity": 1, "priceText": "-25,35" },
                    { "name": "MIGROS PLASTIK POSET", "quantity": 1, "priceText": "1,00" },
                    { "name": "PARLIAMENT MIDNIGHT", "quantity": 1, "priceText": "125,00" }
                ]
            }
        """.trimIndent()

        val result = AiResultParser.parse(migrosJson)
        assertTrue(result.isSuccess)

        val data = result.getOrThrow()
        assertEquals("MIGROS TICARET A.Ş.", data.merchantName)
        assertEquals(5, data.items.size)
        assertEquals(-2535L, data.items[2].totalPriceKurus)
        assertEquals(33510L, data.aiDetectedTotalKurus)
        assertEquals(33510L, data.calculatedTotalKurus)
        assertTrue(data.isAiTotalMatched)
        assertTrue("Clean AI-repaired Migros items should not be blanket-flagged", data.items.none { it.confidenceWarning })
    }

    @Test
    fun parse_genuineUncertainty_flagsConfidenceWarning() {
        // (a) OCR düzeltmeli fiyat ("1O,OO") -> warning = true, temiz kalem -> false
        val ocrPriceJson = """
            {
                "detectedTotalText": "110,00",
                "items": [
                    { "name": "Kahve", "quantity": 1, "priceText": "100,00" },
                    { "name": "Su", "quantity": 1, "priceText": "1O,OO" }
                ]
            }
        """.trimIndent()
        val ocrRes = AiResultParser.parse(ocrPriceJson).getOrThrow()
        assertFalse(ocrRes.items[0].confidenceWarning)
        assertTrue(ocrRes.items[1].confidenceWarning)

        // (b) Belirsiz/kısaltılmış/yer tutucu isimler -> warning = true
        val ambiguousJson = """
            {
                "items": [
                    { "name": "???", "quantity": 1, "priceText": "20,00" },
                    { "name": "OKUNAMADI", "quantity": 1, "priceText": "30,00" },
                    { "name": "A", "quantity": 1, "priceText": "40,00" }
                ]
            }
        """.trimIndent()
        val ambiguousRes = AiResultParser.parse(ambiguousJson).getOrThrow()
        assertTrue(ambiguousRes.items.all { it.confidenceWarning })

        // (c) >100 karakter kırpılmış ürün adı -> warning = true
        val longName = "X".repeat(120)
        val truncatedJson = """
            {
                "items": [
                    { "name": "$longName", "quantity": 1, "priceText": "50,00" }
                ]
            }
        """.trimIndent()
        val truncatedRes = AiResultParser.parse(truncatedJson).getOrThrow()
        assertTrue(truncatedRes.items[0].confidenceWarning)

        // (d) İndirim toplam brütü aştığında -> warning = true
        val excessDiscountJson = """
            {
                "items": [
                    { "name": "Çay", "quantity": 1, "priceText": "20,00" },
                    { "name": "KAMPANYA INDIRIMI", "quantity": 1, "priceText": "-50,00" }
                ]
            }
        """.trimIndent()
        val excessRes = AiResultParser.parse(excessDiscountJson).getOrThrow()
        assertFalse(excessRes.items[0].confidenceWarning)
        assertTrue(excessRes.items[1].confidenceWarning)
    }

    @Test
    fun parse_controlCharsAndBoundaryWhitespaceTruncation_sanitizedForTransfer() {
        val boundarySpaceLongName = "A".repeat(99) + " " + "B".repeat(20)
        val json = """
            {
                "merchantName": "Test",
                "detectedTotalText": "90,00",
                "items": [
                    { "name": "$boundarySpaceLongName", "quantity": 1, "priceText": "100,00" },
                    { "name": "Kupon\nİndirimi", "quantity": 1, "priceText": "-10,00" }
                ]
            }
        """.trimIndent()

        val result = AiResultParser.parse(json).getOrThrow()
        assertEquals(2, result.items.size)
        assertEquals("A".repeat(99), result.items[0].name)
        assertEquals("Kupon İndirimi", result.items[1].name)
        assertEquals(-1000L, result.items[1].totalPriceKurus)
        assertFalse(result.items[1].confidenceWarning)
    }

    @Test
    fun parse_multipleDiscountsExceedingGross_flagsBothDiscounts() {
        val json = """
            {
                "items": [
                    { "name": "Kahve", "quantity": 1, "priceText": "100,00" },
                    { "name": "Kupon 1", "quantity": 1, "priceText": "-60,00" },
                    { "name": "İndirim 2", "quantity": 1, "priceText": "-60,00" }
                ]
            }
        """.trimIndent()

        val result = AiResultParser.parse(json).getOrThrow()
        assertFalse(result.items[0].confidenceWarning)
        assertTrue(result.items[1].confidenceWarning)
        assertTrue(result.items[2].confidenceWarning)
    }

    @Test
    fun structuredRepairAcceptsNullCurrencyAndLeadingStarOnCroppedReceipts() {
        val croppedJson = """{"merchantName":null,"currencyCode":null,"hasUnreadableFields":false,
            "detectedTotalText":"*1.775,00","discountText":null,
            "items":[{"name":"Cheeseburger","quantity":1,"priceText":"*1.160,00"},{"name":"Truffle","quantity":1,"priceText":"*615,00"}]}"""
        val result = AiResultParser.parseStructured(croppedJson).getOrThrow()
        assertEquals(177500L, result.aiDetectedTotalKurus)
        assertEquals(listOf(116000L, 61500L), result.items.map { it.totalPriceKurus })
        assertTrue(AiResultParser.parseStructured(croppedJson.replace("\"currencyCode\":null", "\"currencyCode\":\"USD\"")).isFailure)
        assertTrue(AiResultParser.parseStructured(croppedJson.replace("\"*615,00\"", "\"*615,0\"")).isFailure)
    }
}
