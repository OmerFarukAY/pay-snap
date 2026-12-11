package com.omerfarukay.paysnap.features.receipts.domain.parser

import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import com.omerfarukay.paysnap.features.receipts.data.local.ArchivedReceiptItem
import com.omerfarukay.paysnap.features.receipts.data.local.ArchivedReceiptRecord
import com.omerfarukay.paysnap.features.receipts.domain.calculator.BillAdjustment
import com.omerfarukay.paysnap.features.receipts.domain.calculator.BillAdjustmentCalculator
import com.omerfarukay.paysnap.features.receipts.domain.calculator.DiscountPolicy
import com.omerfarukay.paysnap.features.receipts.domain.calculator.ItemAllocation
import com.omerfarukay.paysnap.features.receipts.domain.calculator.ItemAssignmentState
import com.omerfarukay.paysnap.features.receipts.domain.calculator.SplitParticipant
import com.omerfarukay.paysnap.features.receipts.domain.editor.ReceiptEditor
import com.omerfarukay.paysnap.features.receipts.domain.editor.ReceiptEditorState
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrLine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ConfirmedReceiptSplitAdapter
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSaveOperation
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSavePayload
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSavePhase
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSaveScope
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.scaleSnapshotForCurrency
import kotlinx.coroutines.test.runTest
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptProductRegionTest {
    @Test
    fun deliveryReceiptSeparatesMetadataAndTransfersDiscountExactlyOnce() = runTest {
        val receipt = parse(
            line("Yemek Platformu", 0),
            line("Örnek Burger &amp; Cajun", 1),
            line("PAKET SİPARİŞ", 2),
            line("Platform Sipariş No: 201", 3),
            line("Ödeme Tarihi 11.12 17 46", 4),
            line("MÜŞTERİ", 5),
            line("Adres: Örnek Sokak, Bina No: 3", 6),
            line("Kat: 3; Daire: 9", 7),
            line("Telefon: 0500 000 00 11", 8),
            line("QR işlem kodu: 654 321", 9),
            line("Müşteri Notu: Servis istiyorum 4", 10),
            line("ÜRÜN", 11), price("TUTAR", 11),
            line("1 x Double Smoky Burger & Patates", 12), price("782,99 TL", 12),
            line("Kızartması", 13, x = 36),
            line("Ara Toplam", 14), price("782,99 TL", 14),
            line("İndirim", 15), price("-100 TL", 15),
            line("TOPLAM", 16), price("682,99 TL", 16),
            line("KAPIDA TAHSİLAT", 17),
        )
        assertEquals("Örnek Burger & Cajun", receipt.merchantName)
        assertEquals(listOf(78299L, -10000L), receipt.items.map { it.totalPriceKurus })
        assertEquals("Double Smoky Burger & Patates Kızartması", receipt.items.first().name)
        assertEquals(1, receipt.items.first().quantity)
        assertEquals(68299L, receipt.detectedTotalKurus)
        assertTrue(receipt.isTotalMatched)

        val confirmed = ReceiptEditor(ReceiptEditorState(
            items = receipt.items, detectedTotalKurus = receipt.detectedTotalKurus,
        )).toConfirmedReceipt()
        val split = ConfirmedReceiptSplitAdapter.adapt(confirmed)
        assertEquals(1, split.lineItems.size)
        assertEquals(78299L, split.grossTotalKurus)
        assertEquals(10000L, split.discountKurus)
        assertEquals(68299L, split.totalKurus)

        val currency = scaleSnapshotForCurrency(split, Currency.tryCurrency)
        val product = currency.lineItems.single()
        val participants = listOf(SplitParticipant("a"), SplitParticipant("b"))
        val allocation = ItemAssignmentState(
            participants = participants,
            lineItems = currency.lineItems,
            allocations = mapOf(product.id to ItemAllocation.Shared(participants.map { it.id })),
        )
        val summary = BillAdjustmentCalculator.calculate(
            allocation, discount = DiscountPolicy(adjustment = BillAdjustment.Fixed("receipt-discount", currency.discountMinor)),
        )
        val shares = summary.personShares.associate { it.participant.id to it.amounts.netKurus }
        assertEquals(listOf(34149L, 34150L), shares.values.sorted())
        assertEquals(68299L, summary.totals.netKurus)

        val scope = ReceiptSaveScope("example", "synthetic", "a")
        val written = mutableListOf<Long>()
        val saveOperation = ReceiptSaveOperation(
            scope = scope,
            isActive = { true },
            createCloud = {
                assertEquals(shares, it.splits)
                written += it.totalMinor
                true
            },
            createArchive = { archive, _ ->
                assertEquals(78299L, archive.items.single().totalMinor)
                assertEquals(10000L, archive.discountMinor)
                written += archive.finalTotalMinor
                true
            },
        )
        val now = Date(1000)
        val net = summary.totals.netKurus
        saveOperation.save(scope, ReceiptSavePayload(
            expense = ExpenseModel(
                id = scope.sessionId, groupId = scope.groupId, title = "Fixture",
                category = ExpenseCategory.FOOD, currency = "TRY", totalMinor = net,
                date = now, splitMethod = SplitMethod.CUSTOM, payers = mapOf("a" to net),
                participants = shares.keys.toList(), splits = shares, createdBy = scope.ownerUid,
                createdAt = now, updatedAt = now,
            ),
            archive = ArchivedReceiptRecord(
                expenseId = scope.sessionId, groupId = scope.groupId, merchantName = "Fixture",
                currencyCode = "TRY", grossTotalMinor = currency.grossMinor, discountMinor = currency.discountMinor,
                discountLabel = currency.discountLabel, adjustmentMinor = 0, adjustmentLabel = null,
                finalTotalMinor = net, detectedTotalMinor = currency.detectedTotalMinor,
                imagePath = null, aiInsightNote = null, createdAtEpochMs = now.time,
                items = listOf(ArchivedReceiptItem(
                    product.id, product.name, product.quantity, product.totalPriceKurus,
                    participants.map { it.id }, listOf("A", "B"),
                )),
            ),
            sourceImageUri = null,
        ))
        assertEquals(listOf(68299L, 68299L), written)
        assertEquals(ReceiptSavePhase.COMPLETE, saveOperation.state.value.phase)
    }

    @Test
    fun headlessReceiptRejectsContactAndBareNumbersButKeepsExplicitPrices() {
        val receipt = parse(
            line("Örnek Market", 0),
            line("İşlem No: 201", 1),
            line("Adres: Örnek Sokak, Bina No: 3", 2),
            line("Kat: 3; Daire: 9", 3),
            line("Tarih: 11.12 Saat 17:46", 4),
            line("Telefon: 0500 000 00 11", 5),
            line("Müşteri Notu: 45,00", 6),
            line("Açıklaması Belirsiz 23", 7),
            line("Adres Defteri 100 TL", 8),
            line("Saat Temizleyici 100 TL", 9),
            line("Poşet 0,00", 10),
            line("Servis Bedeli 5,00", 11),
            line("TOPLAM 205,00", 12),
        )
        assertEquals(listOf("Adres Defteri", "Saat Temizleyici", "Poşet", "Servis Bedeli"), receipt.items.map { it.name })
        assertEquals(listOf(10000L, 10000L, 0L, 500L), receipt.items.map { it.totalPriceKurus })
        assertTrue(receipt.isTotalMatched)
    }

    @Test
    fun acceptsAlignedIntegerPricesAndSeparatesRepeatedProductsFromTax() {
        val receipt = parse(
            line("Kitchen", 0),
            line("ITEM", 1), price("AMOUNT", 1),
            line("2 x Item One", 2), price("50", 2),
            line("Item Two", 3), price("50", 3),
            line("Item Missing", 4), line("20", 4, x = 125),
            line("Subtotal", 5), price("100.00", 5),
            line("VAT", 6), price("10.00", 6),
            line("Total", 7), price("100.00", 7),
        )
        assertEquals(listOf("Item One", "Item Two"), receipt.items.map { it.name })
        assertEquals(listOf(2, 1), receipt.items.map { it.quantity })
        assertEquals(listOf(5000L, 5000L), receipt.items.map { it.totalPriceKurus })
        assertTrue(receipt.isTotalMatched)
    }

    @Test
    fun italianTableKeepsDiscountSeparateFromProductAndTax() {
        val receipt = parse(
            line("Esempio", 0),
            line("ARTICOLO", 1), price("IMPORTO", 1),
            line("Caffè", 2), price("€10,00", 2),
            line("Subtotale", 3), price("€10,00", 3),
            line("Sconto", 4), price("€2,00", 4),
            line("IVA", 5), price("€0,91", 5),
            line("TOTALE", 6), price("€8,00", 6),
        )
        assertEquals(listOf(1000L, -200L), receipt.items.map { it.totalPriceKurus })
        assertEquals(800L, receipt.detectedTotalKurus)
        assertTrue(receipt.isTotalMatched)
    }

    @Test
    fun noProductStaysEmptyEvenWhenAPrintedTotalExists() {
        val receipt = parse(
            line("Örnek Market", 0), line("Adres: Örnek Sokak, Bina No: 3", 1),
            line("ÜRÜN", 2), price("TUTAR", 2), line("Ürün adı yok", 3),
            line("TOPLAM", 4), price("15.00", 4),
        )
        assertTrue(receipt.items.isEmpty())
        assertEquals(1500L, receipt.detectedTotalKurus)
        assertEquals(false, receipt.isTotalMatched)
    }

    private fun line(text: String, row: Int, x: Int = 10, width: Int = text.length * 6): OcrLine {
        val y = 20 * row
        return OcrLine(text, OcrBox(x, y, x + width, y + 13))
    }

    private fun price(text: String, row: Int) = line(text, row, x = 330 - text.length * 6)

    private fun parse(vararg lines: OcrLine) = ReceiptGeometryParser.parse(
        OcrResult(lines.joinToString("\n") { it.text }, emptyList(), lines.toList(), 360, 420)
    )
}
