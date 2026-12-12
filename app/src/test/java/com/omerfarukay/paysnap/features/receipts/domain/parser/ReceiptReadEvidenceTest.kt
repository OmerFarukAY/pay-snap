package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrLine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ParsedReceipt
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import org.junit.Assert.*
import org.junit.Test

class ReceiptReadEvidenceTest {
    @Test fun shortFractionStaysObservedAmountAndRequiresReview() {
        val r = scan("Pasta 782,9 TL", "TOPLAM 782,90 TL")
        assertEquals(78290L, r.products.single().totalPriceKurus)
        assertTrue(r.products.single().confidenceWarning)
        assertTrue(r.parsed.requiresOcrReview)
        assertFalse(r.complete)
    }

    @Test fun zeroFractionWithTwoDigitsIsAValidFreeItem() {
        val r = scan("Poşet 0,00", "TOPLAM 0,00")
        assertEquals(0L, r.products.single().totalPriceKurus)
        assertTrue(r.complete)
    }

    @Test fun separatedCurrencyNoiseMarksObservedPrice() {
        val r = scan("Pasta 12,34 T", "TOPLAM 12,34")
        assertTrue(r.products.single().confidenceWarning)
    }

    @Test fun ambiguousQuantityDoesNotInventARecognizedDigit() {
        val item = scan("Lx Çorba 10,00", "TOPLAM 10,00").products.single()
        assertEquals("Lx Çorba", item.name)
        assertTrue(item.confidenceWarning)
    }

    @Test fun compactMultiplicationMarkerPreservesUnicodeName() {
        val item = scan("2×Çörek 12,80", "TOPLAM 12,80").products.single()
        assertEquals(2, item.quantity)
        assertEquals("Çörek", item.name)
        assertEquals(1280L, item.totalPriceKurus)
    }

    @Test fun missingLeadingDigitIsNotRecoveredFromNet() {
        val r = scan("Pasta 82,90", "TOPLAM 782,90")
        assertEquals(8290L, r.products.single().totalPriceKurus)
        assertFalse(r.complete)
    }

    @Test fun discountLabelWithoutAmountTriggersSummaryRead() {
        val r = scan("Pasta 18,00", "ARA TOPLAM 18,00", "İndirim", "TOPLAM 16,00")
        assertEquals(1, r.missingAdjustments)
        assertTrue(r.adjustments.isEmpty())
        assertTrue(r.shouldReadSummary)
    }

    @Test fun percentOnlyOnDiscountLineIsNotAnAmount() {
        val r = scan("Pasta 18,00", "ARA TOPLAM 18,00", "İndirim % 15", "TOPLAM 17,00")
        assertEquals(1, r.missingAdjustments)
        assertTrue(r.adjustments.isEmpty())
    }

    @Test fun missingSignWithSubtotalUsesPrintedDiscountAmount() {
        val r = scan("Pasta 18,00", "ARA TOPLAM 18,00", "Kupon 2,00", "TOPLAM 16,00")
        assertEquals(-200L, r.adjustments.single().totalPriceKurus)
        assertTrue(r.parsed.isTotalMatched)
    }

    @Test fun unsignedDiscountBeforeTotalWithoutSubtotalIsFlagged() {
        val r = scan("Pasta 18,00", "İndirim 2,00", "TOPLAM 16,00")
        assertEquals(-200L, r.adjustments.single().totalPriceKurus)
        assertTrue(r.adjustments.single().confidenceWarning)
    }

    @Test fun productWithDiscountWordInNameStaysAProduct() {
        val r = scan("Kupon Defteri 18,00", "TOPLAM 18,00")
        assertEquals("Kupon Defteri", r.products.single().name)
        assertTrue(r.adjustments.isEmpty())
    }

    @Test fun subtotalCannotCreatePhantomBalancingAdjustment() {
        val r = scan("Poğaça 8,00", "ARA TOPLAM 18,00", "TOPLAM 8,00")
        assertTrue(r.subtotalMismatch)
        assertTrue(r.adjustments.isEmpty())
        assertFalse(r.complete)
    }

    @Test fun explicitDeliveryFeeSurvivesSummaryExclusion() {
        val r = scan("Pasta 18,00", "ARA TOPLAM 18,00", "Teslimat Ücreti 3,00", "TOPLAM 21,00")
        assertEquals(listOf(1800L, 300L), r.products.map { it.totalPriceKurus })
        assertTrue(r.parsed.isTotalMatched)
    }

    @Test fun vatAndPaymentAreNotProductsNearSummary() {
        val r = scan("Pasta 18,00", "ARA TOPLAM 18,00", "KDV 3,00", "TOPLAM 18,00", "KAPIDA ÖDEME 18,00")
        assertEquals(1, r.products.size)
        assertEquals(1800L, r.parsed.calculatedTotalKurus)
    }

    @Test fun differentPrintedTotalsAreAmbiguousDespiteMatchingArithmetic() {
        val r = scan("Pasta 18,00", "TOPLAM 18,00", "GENEL TOPLAM 23,00")
        assertTrue(r.ambiguousTotal)
        assertTrue(r.parsed.requiresOcrReview)
    }

    @Test fun repeatedSamePrintedTotalIsNotAmbiguous() {
        val r = scan("Pasta 18,00", "TOPLAM 18,00", "GENEL TOPLAM 18,00")
        assertFalse(r.ambiguousTotal)
    }

    @Test fun missingItemWithExplicitQuantityIsNotSilentlyIgnored() {
        val r = scan("2x Su    ??", "Kahve 18,00", "TOPLAM 18,00")
        assertEquals(1, r.unpricedProductRows)
        assertTrue(r.parsed.isTotalMatched)
        assertFalse(r.complete)
    }

    @Test fun headerlessCropHasMultipleIndependentAnchors() {
        val r = scan("EKMEK 10,00", "SÜT 20,00", "TOPLAM 30,00")
        assertNotNull(r.productRegion)
        assertTrue(r.productRegion!!.bottom < r.summaryRegion!!.bottom)
    }

    @Test fun singleHeaderlessItemIsNotUsedToGuessTableBounds() {
        assertNull(scan("EKMEK 10,00", "TOPLAM 10,00").productRegion)
    }

    @Test fun storeAndCustomerMetadataDoNotWidenAnAnchoredProductCrop() {
        val r = scan("Telefon: 0500 000 00 11", "Un 12,00", "Süt 20,00", "TOPLAM 32,00")
        assertEquals(listOf("Un", "Süt"), r.products.map { it.name })
        assertTrue(r.productRegion!!.top >= 55)
    }

    @Test fun summaryRegionIncludesMissingDiscountAndTotal() {
        val r = scan("Pasta 18,00", "ARA TOPLAM 18,00", "İndirim", "TOPLAM 16,00")
        assertTrue(r.summaryRegion!!.top <= 60)
        assertTrue(r.summaryRegion!!.bottom >= 137)
    }

    @Test fun splitNameAcceptsMultipleIndentedBoxesInNameColumn() {
        val rows = listOf(
            row("Mutfak", 0), row("ÜRÜN", 1), row("TUTAR", 1, x = 270),
            row("1 x Fırında", 2), row("18,90 TL", 2, x = 270),
            row("Sebzeli", 3, x = 27), row("Tavuk", 3, x = 79),
            row("TOPLAM 18,90", 4),
        )
        assertEquals("Fırında Sebzeli Tavuk", analyze(rows).products.single().name)
    }

    @Test fun nextPricedProductIsNeverAppendedAsContinuation() {
        val rows = listOf(
            row("Mutfak", 0), row("Kahve 18,90", 1),
            row("Çay 7,10", 2, x = 25), row("TOPLAM 26,00", 3),
        )
        assertEquals(listOf("Kahve", "Çay"), analyze(rows).products.map { it.name })
    }

    @Test fun sameNameAndPriceOnSeparateRowsAreBothKept() {
        val r = scan("Kahve 7,25", "Kahve 7,25", "TOPLAM 14,50")
        assertEquals(2, r.products.size)
    }

    @Test fun regionalProductCanRecoverBeforeIndependentNetAgrees() {
        val a = read(listOf(item("Çay", 400)), total = 900)
        val b = read(listOf(item("Çay", 400), item("Poğaça", 800)), total = 900).copy(printedSubtotalKurus = 1200)
        assertSame(b, ReceiptReadSelection.regional(a, b, ReceiptRegion.PRODUCTS))
    }

    @Test fun sameNetCannotOverwriteRecognizedProductWithUnrelatedName() {
        val a = read(listOf(item("Çay", 400)), total = 400)
        val b = read(listOf(item("Simit", 400)), total = 400)
        val selected = ReceiptReadSelection.global(a, b)
        assertEquals(a.parsed, selected.parsed)
        assertTrue(selected.forReview().requiresReview)
    }

    @Test fun arithmeticMatchCannotEraseIndependentDiscountEvidence() {
        val a = read(listOf(item("Çay", 400), item("İndirim", -100)), total = 350)
        val b = read(listOf(item("Çay", 350)), total = 350)
        assertSame(a, ReceiptReadSelection.global(a, b))
    }

    @Test fun productCropCannotChangePreviouslyReadTotal() {
        val a = read(listOf(item("Çay", 400)), total = 900)
        val b = read(listOf(item("Çay", 400), item("Ekmek", 600)), total = 1000)
        assertSame(a, ReceiptReadSelection.regional(a, b, ReceiptRegion.PRODUCTS))
    }

    @Test fun summaryCropCannotChangeReadProductPrice() {
        val a = read(listOf(item("Çay", 400)), total = 300, missing = 1)
        val b = read(listOf(item("Çay", 350), item("İndirim", -50)), total = 300)
        assertSame(a, ReceiptReadSelection.regional(a, b, ReceiptRegion.SUMMARY))
    }

    @Test fun summaryCropAcceptsIndependentlyReadMissingDiscount() {
        val a = read(listOf(item("Çay", 400)), total = 300, missing = 1)
        val b = read(listOf(item("Çay", 400), item("İndirim", -100)), total = 300)
        assertSame(b, ReceiptReadSelection.regional(a, b, ReceiptRegion.SUMMARY))
        assertFalse(b.forReview().requiresReview)
    }

    @Test fun identicalRepeatedRowsAreMatchedAsMultiset() {
        val a = read(listOf(item("Çay", 400), item("Çay", 400)), total = 800)
        val b = read(listOf(item("Çay", 400)), total = 800)
        assertSame(a, ReceiptReadSelection.global(a, b))
    }

    @Test fun regionCanReplaceAnExplicitlyUncertainFraction() {
        val a = read(listOf(item("Çay", 78290, uncertain = true)), total = 78299)
        val b = read(listOf(item("Çay", 78299)), total = 78299)
        assertSame(b, ReceiptReadSelection.regional(a, b, ReceiptRegion.PRODUCTS))
    }

    @Test fun corroboratedSubtotalCanReplaceACleanButWrongFractionOnSameProduct() {
        val a = read(listOf(item("Çay", 78290)), total = 68299).copy(subtotalMismatch = true)
        val b = read(listOf(item("Çay", 78299)), total = 68299).copy(printedSubtotalKurus = 78299)
        assertSame(b, ReceiptReadSelection.regional(a, b, ReceiptRegion.PRODUCTS))
    }

    @Test fun conflictingNameCanBeRecoveredOnlyWithIndependentSubtotalAndNet() {
        val a = read(listOf(item("Çay Taklidi", 8298)), total = 68299)
        val unsupported = read(listOf(item("Çay", 68299)), total = 68299)
        assertSame(a, ReceiptReadSelection.regional(a, unsupported, ReceiptRegion.PRODUCTS))
        val supported = unsupported.copy(printedSubtotalKurus = 68299)
        assertSame(supported, ReceiptReadSelection.regional(a, supported, ReceiptRegion.PRODUCTS))
    }

    @Test fun summaryCanCorroborateProductReadThatInitiallyConflictsWithSubtotal() {
        val before = read(listOf(item("Çay", 8298, true), item("İndirim", -10000)), total = 68299)
            .copy(subtotalMismatch = true, printedSubtotalKurus = 7299)
        val products = read(listOf(item("Çay", 78299), item("İndirim", -10000)), total = 68299)
            .copy(subtotalMismatch = true, printedSubtotalKurus = 7299)
        assertSame(before, ReceiptReadSelection.regional(before, products, ReceiptRegion.PRODUCTS))
        val both = products.copy(subtotalMismatch = false, printedSubtotalKurus = 78299)
        assertSame(both, ReceiptReadSelection.regional(before, both, ReceiptRegion.PRODUCTS_AND_SUMMARY))
    }

    @Test fun newSubtotalCanDisproveSeveralUncertainProducts() {
        val before = read(listOf(item("Çay", 900, true), item("Bağlam", 18290, true)), total = 68299)
        val after = read(listOf(item("Çay", 78299)), total = 68299).copy(printedSubtotalKurus = 78299)
        assertSame(after, ReceiptReadSelection.regional(before, after, ReceiptRegion.PRODUCTS))
    }

    @Test fun reviewFlagRemainsAttachedWhenReparsingSelectedGeometry() {
        val r = scan("Pasta 18,00", "TOPLAM 18,00")
        assertTrue(ReceiptGeometryParser.parse(r.ocr.copy(requiresReview = true)).requiresOcrReview)
    }

    @Test fun completeSummaryRestoresAnObservedDiscountEvenWhenNoEarlierLabelWasFound() {
        val original = read(listOf(item("Kahve", 1800)), total = 1600)
        val improved = read(listOf(item("Kahve", 1800), item("İndirim", -200)), total = 1600)
        assertSame(improved, ReceiptReadSelection.regional(original, improved, ReceiptRegion.SUMMARY))
    }

    @Test fun unclearDiscountLabelRequiresANegativeAmountInTheSeparateColumn() {
        val header = listOf(row("Market", 0), row("Kahve 18,00", 1), row("ARA TOPLAM 18,00", 2))
        val end = listOf(row("TOPLAM 16,00", 4))
        val signed = analyze(header + listOf(row("Indirin", 3), row("-2,00 TL", 3, 270)) + end)
        val unsigned = analyze(header + listOf(row("Indirin", 3), row("2,00 TL", 3, 270)) + end)
        assertEquals(-200L, signed.adjustments.single().totalPriceKurus)
        assertTrue(signed.adjustments.single().confidenceWarning)
        assertTrue(unsigned.adjustments.isEmpty())
    }

    @Test fun corroboratedSubtotalReplacesOnlyTheMisreadPhysicalSummaryRow() {
        val start = listOf(row("Market", 0), row("Kahve 5,00", 1), row("Ekmek 3,00", 2))
        val end = listOf(row("Service 1,00", 4), row("TOPLAM 9,00", 5))
        val original = analyze(start + listOf(row("SuhTotal 8,00", 3)) + end)
        val evidence = analyze(start + listOf(row("Subtotal 8,00", 3)) + end)
        val distantEvidence = analyze(start + listOf(row("Subtotal 8,00", 3, 70)) + end)
        val updated = ReceiptGeometryParser.corroborateSubtotal(original, evidence)
        assertNotNull(updated)
        assertEquals(listOf("Kahve", "Ekmek"), ReceiptGeometryParser.inspect(updated!!).products.map { it.name })
        assertNull(ReceiptGeometryParser.corroborateSubtotal(original, distantEvidence))
    }

    @Test fun aCorrectSumDoesNotHideAnIncompletePrintedFraction() {
        val result = scan("Tea 10,00", "TOPLAM 10,0")
        assertEquals(1000L, result.parsed.detectedTotalKurus)
        assertTrue(result.parsed.isTotalMatched)
        assertTrue(result.parsed.requiresOcrReview)
        assertTrue(result.ambiguousTotal)
    }

    @Test fun explicitCurrencyAllowsLargeWholeAmountWithoutExpandingProductCodes() {
        val result = analyze(listOf(
            row("Tea", 0), row("$12000", 0, 270),
            row("SKU 90001", 1),
            row("Total", 2), row("$12000", 2, 270),
        ))
        assertEquals(listOf("Tea"), result.products.map { it.name })
        assertEquals(1200000L, result.products.single().totalPriceKurus)
        assertEquals(1200000L, result.parsed.detectedTotalKurus)
    }

    @Test fun aSeparatedPriceCellPreventsJoiningAnAdjacentIndentedProductName() {
        val result = analyze(listOf(
            row("Tea 2,00", 0),
            row("Cake", 1, 20), row("3", 1, 270),
            row("TOPLAM 5,00", 2),
        ))
        assertEquals(listOf("Tea", "Cake"), result.products.map { it.name })
        assertEquals(listOf(200L, 300L), result.products.map { it.totalPriceKurus })
    }

    @Test fun disagreeingUnitPriceDoesNotReplaceTheObservedLineTotal() {
        val result = scan("2 x 5,00 = 9,00 Tea", "TOPLAM 9,00")
        val product = result.products.single()
        assertEquals(2, product.quantity)
        assertEquals(900L, product.totalPriceKurus)
        assertTrue(product.confidenceWarning)
        assertTrue(result.parsed.requiresOcrReview)
    }

    @Test fun positionedQuantityIsNotFlattenedIntoProductNameOrReappliedToPrice() {
        val lines = listOf(
            row("Ürün", 0), row("Adet", 0, 122), row("Birim Fiyat", 0, 183), row("Tutar", 0, 315),
            row("Filtre Kahve", 1), row("2", 1, 131), row("45,00", 1, 204), row("90,00", 1, 310),
            row("TOPLAM", 2), row("90,00", 2, 310),
        )
        val receipt = analyze(lines).parsed
        assertEquals("Filtre Kahve", receipt.items.single().name)
        assertEquals(2, receipt.items.single().quantity)
        assertEquals(9000L, receipt.items.single().totalPriceKurus)
        assertTrue(receipt.isTotalMatched)
    }

    @Test fun printedWeightKeepsLineAmountAndRequestsReview() {
        val read = analyze(listOf(
            row("Elma", 0), row("0,570 kg", 0, 140), row("32,18", 0, 294),
            row("TOPLAM", 1), row("32,18", 1, 294),
        ))
        assertEquals("Elma", read.products.single().name)
        assertEquals(3218L, read.products.single().totalPriceKurus)
        assertTrue(read.products.single().confidenceWarning)
    }

    @Test fun unlabelledNumberInProductNameIsNotStrippedByColumnReader() {
        val read = analyze(listOf(
            row("Kola", 0), row("2", 0, 145), row("35,00", 0, 280),
            row("TOPLAM", 1), row("35,00", 1, 280),
        ))
        assertEquals("Kola 2", read.products.single().name)
        assertEquals(3500L, read.products.single().totalPriceKurus)
    }

    @Test fun paddedRepeatedTaxColumnDoesNotPolluteNamesOrChangePrices() {
        val read = analyze(listOf(
            row("Kola 2", 0), row("020", 0, 145), row("*35,00", 0, 280),
            row("Ayran", 1), row("008", 1, 145), row("*10,00", 1, 280),
            row("TOPLAM", 2), row("45,00", 2, 280),
        ))
        assertEquals(listOf("Kola 2", "Ayran"), read.products.map { it.name })
        assertEquals(listOf(3500L, 1000L), read.products.map { it.totalPriceKurus })
    }

    private fun scan(vararg values: String) =
        analyze(listOf(row("Örnek işletme", 0)) + values.mapIndexed { i, value -> row(value, i + 1) })

    private fun analyze(lines: List<OcrLine>) = ReceiptGeometryParser.inspect(
        OcrResult(lines.joinToString("\n") { it.text }, emptyList(), lines, 400, 450)
    )

    private fun row(text: String, index: Int, x: Int = 10): OcrLine {
        val top = index * 30
        return OcrLine(text, OcrBox(x, top, x + text.length * 7, top + 17))
    }

    private fun item(name: String, value: Long, uncertain: Boolean = false) =
        ReceiptItem(name = name, totalPriceKurus = value, confidenceWarning = uncertain)

    private fun read(items: List<ReceiptItem>, total: Long, missing: Int = 0) = ReceiptRead(
        OcrResult("", emptyList(), emptyList(), 400, 450),
        ParsedReceipt(items = items, detectedTotalKurus = total),
        missingAdjustments = missing,
    )
}
