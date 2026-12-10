package com.omerfarukay.paysnap.core

import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.core.utils.DecimalInputFilter
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.GroupAnalyticsCalculator
import com.omerfarukay.paysnap.features.expenses.domain.GroupBalanceCalculator
import com.omerfarukay.paysnap.features.expenses.domain.SplitMethod
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.InviteCodeGenerator
import com.omerfarukay.paysnap.features.groups.domain.QrInvitePayload
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.util.CoordinateTransformer
import com.omerfarukay.paysnap.features.settlements.data.GroupSummaryPdfGenerator
import com.omerfarukay.paysnap.features.settlements.domain.GroupSummaryReportBuilder
import com.omerfarukay.paysnap.features.settlements.domain.SettlementEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Date
import javax.xml.parsers.DocumentBuilderFactory

class Phase4UxPdfAndLocalizationTest {

    // ---------------------------------------------------------------
    // O9 & P3 #7: PDF filename transliteration, surrogate truncation, report cap
    // ---------------------------------------------------------------

    @Test
    fun pdfSanitizeFileName_transliteratesTurkishAndDiacritics() {
        assertEquals("istanbul_ogle_yemegi", GroupSummaryPdfGenerator.sanitizeFileName("İstanbul Öğle Yemeği"))
        assertEquals("cafe_cotes_d_azur", GroupSummaryPdfGenerator.sanitizeFileName("Café Côtes d'Azur"))
        assertEquals("group", GroupSummaryPdfGenerator.sanitizeFileName("!!!"))
        assertTrue(GroupSummaryPdfGenerator.sanitizeFileName("Çok Uzun Bir Grup Adı Denemesi 1234567890").length <= 28)
    }

    @Test
    fun pdfTruncateTextByWidth_neverSplitsUtf16SurrogatePairs() {
        val text = "AB\uD83D\uDE00CD" // surrogate pair (2 chars, 1 code point)
        val truncated = GroupSummaryPdfGenerator.truncateTextByWidth(text, maxWidth = 4f) { it.length.toFloat() }
        // Must not contain any lone high or low surrogate
        for (i in truncated.indices) {
            val ch = truncated[i]
            if (Character.isHighSurrogate(ch)) {
                assertTrue("Unpaired high surrogate at $i", i + 1 < truncated.length && Character.isLowSurrogate(truncated[i + 1]))
            }
            if (Character.isLowSurrogate(ch)) {
                assertTrue("Unpaired low surrogate at $i", i > 0 && Character.isHighSurrogate(truncated[i - 1]))
            }
        }
        assertTrue(truncated.endsWith("\u2026"))
    }

    @Test
    fun reportBuilder_tracksHasMoreExpensesAndLocalizesDeletedUser() {
        val members = listOf(
            GroupMember(uid = "u1", displayName = "Deleted User"),
            GroupMember(uid = "u2", displayName = "Ayse"),
        )
        val now = Date(1_760_000_000_000L)
        val expenses = (1..18).map { i ->
            ExpenseModel(
                id = "e$i",
                groupId = "g1",
                title = "Item $i",
                category = ExpenseCategory.FOOD,
                totalMinor = 1000L,
                currency = "TRY",
                splitMethod = SplitMethod.EQUAL,
                payers = mapOf("u1" to 1000L),
                splits = mapOf("u1" to 500L, "u2" to 500L),
                participants = listOf("u1", "u2"),
                date = Date(i * 1000L),
                createdBy = "u1",
                createdAt = now,
                updatedAt = now,
            )
        }
        val summary = GroupBalanceCalculator.calculateAll(
            expenses = expenses,
            members = members,
            defaultCurrency = "TRY",
            settlements = emptyList(),
        ).getValue("TRY")
        val data = GroupSummaryReportBuilder.buildData(
            groupName = "Tatil",
            members = members,
            expenses = expenses,
            summary = summary,
            deletedUserLabel = "Silinmiş Kullanıcı",
        )
        assertEquals(18, data.expenseCount)
        assertEquals(15, data.recentExpenses.size)
        assertTrue(data.hasMoreExpenses)
        assertTrue(data.memberRows.any { it.displayName == "Silinmiş Kullanıcı" })
        assertTrue(data.settlements.all { it.toName == "Silinmiş Kullanıcı" })
    }

    // ---------------------------------------------------------------
    // O11: InviteCodeGenerator & QrInvitePayload
    // ---------------------------------------------------------------

    @Test
    fun inviteCodeGenerator_preservesSixCharSuffixStartingWithDNK() {
        assertEquals("DNK-DNK234", InviteCodeGenerator.sanitize("DNK234"))
        assertTrue(InviteCodeGenerator.isValidFormat("DNK234"))
        assertEquals("DNK-DNK234", InviteCodeGenerator.sanitize("DNK-DNK234"))
        assertEquals("DNK-7X2K9P", InviteCodeGenerator.sanitize("dnk-7x2k9p"))
        assertEquals("DNK-7X2K9P", InviteCodeGenerator.sanitize("DNK7X2K9P"))
        assertEquals("", InviteCodeGenerator.sanitize("DNK"))
    }

    @Test
    fun qrInvitePayload_handlesUppercaseCodeParamPercentEncodingAndFragment() {
        assertEquals("DNK-7X2K9P", QrInvitePayload.extractInviteCode("https://denk.app/join?CODE=DNK%2D7X2K9P#top"))
        assertEquals("DNK-7X2K9P", QrInvitePayload.extractInviteCode("paysnap://join?CODE=DNK%2D7X2K9P#section"))
        assertEquals("DNK-DNK234", QrInvitePayload.extractInviteCode("paysnap://join?code=DNK-DNK234&utm=1#frag"))
    }

    // ---------------------------------------------------------------
    // O15: GroupAnalyticsCalculator percentages sum to 100%
    // ---------------------------------------------------------------

    @Test
    fun analyticsCategoryPercentages_alwaysSumTo100() {
        val now = Date(1_760_000_000_000L)
        val expenses = listOf(
            ExpenseModel(
                id = "1", groupId = "g1", title = "A", totalMinor = 100L, currency = "TRY",
                category = ExpenseCategory.FOOD, date = now, splitMethod = SplitMethod.EQUAL,
                payers = mapOf("u1" to 100L), splits = mapOf("u1" to 100L),
                participants = listOf("u1"), createdBy = "u1", createdAt = now, updatedAt = now,
            ),
            ExpenseModel(
                id = "2", groupId = "g1", title = "B", totalMinor = 100L, currency = "TRY",
                category = ExpenseCategory.TRANSPORT, date = now, splitMethod = SplitMethod.EQUAL,
                payers = mapOf("u1" to 100L), splits = mapOf("u1" to 100L),
                participants = listOf("u1"), createdBy = "u1", createdAt = now, updatedAt = now,
            ),
            ExpenseModel(
                id = "3", groupId = "g1", title = "C", totalMinor = 100L, currency = "TRY",
                category = ExpenseCategory.OTHER, date = now, splitMethod = SplitMethod.EQUAL,
                payers = mapOf("u1" to 100L), splits = mapOf("u1" to 100L),
                participants = listOf("u1"), createdBy = "u1", createdAt = now, updatedAt = now,
            ),
        )
        val snapshot = GroupAnalyticsCalculator.calculate(expenses, "TRY")
        assertEquals(3, snapshot.categorySlices.size)
        assertEquals(100, snapshot.categorySlices.sumOf { it.percentage })
    }

    // ---------------------------------------------------------------
    // O17: Currencies locale defaults & DecimalInputFilter JPY switch
    // ---------------------------------------------------------------

    @Test
    fun currencies_localeDefaultsAndUnknownDecimalDigits() {
        assertEquals("CHF", Currency.getDefaultCurrencyForLocale("fr", "CH").code)
        assertEquals("CHF", Currency.getDefaultCurrencyForLocale("it", "CH").code)
        assertEquals("CAD", Currency.getDefaultCurrencyForLocale("fr", "CA").code)
        assertEquals("JPY", Currency.getDefaultCurrencyForLocale("ja", "JP").code)
        assertEquals("USD", Currency.fromCode("").code)
        assertEquals(0, Currency.fromCode("KRW").minorUnitDigits)
        assertEquals(3, Currency.fromCode("KWD").minorUnitDigits)
    }

    @Test
    fun decimalInputFilter_doesNotLockWhenSwitchingToZeroDecimalCurrency() {
        assertEquals("12", DecimalInputFilter.filter(oldText = "12.50", newText = "12.5", decimalRange = 0))
        assertEquals("125", DecimalInputFilter.filter(oldText = "12.50", newText = "125", decimalRange = 0))
    }

    // ---------------------------------------------------------------
    // P3 #10: Edge-case guards (Long.MIN_VALUE & NaN/Infinity)
    // ---------------------------------------------------------------

    @Test
    fun settlementEngine_handlesLongMinValueWithoutInfiniteLoop() {
        val txs = SettlementEngine.simplifyDebts(
            netBalances = mapOf("debtor" to Long.MIN_VALUE, "creditor" to 1000L),
            memberNames = mapOf("debtor" to "D", "creditor" to "C"),
            currency = "TRY",
        )
        assertEquals(1, txs.size)
        assertEquals(1000L, txs.first().amountMinor)
    }

    @Test
    fun coordinateTransformer_rejectsNaNAndInfinity() {
        val box = OcrBox(left = 0, top = 0, right = 10, bottom = 10)
        assertNull(CoordinateTransformer.transform(box, 100, 100, Float.NaN, 100f))
        assertNull(CoordinateTransformer.transform(box, 100, 100, 100f, Float.POSITIVE_INFINITY))
        assertNotNull(CoordinateTransformer.transform(box, 100, 100, 200f, 200f))
    }

    // ---------------------------------------------------------------
    // Plurals parity across all 5 locales
    // ---------------------------------------------------------------

    @Test
    fun allFiveLocalesHaveIdenticalPluralsKeys() {
        val locales = listOf("values", "values-tr", "values-es", "values-fr", "values-it")
        val projectRoot = File(System.getProperty("user.dir") ?: ".")
        val resDir = File(projectRoot, "src/main/res")

        fun parsePluralNames(file: File): Set<String> {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val nodes = doc.getElementsByTagName("plurals")
            val names = LinkedHashSet<String>()
            for (i in 0 until nodes.length) {
                val name = nodes.item(i).attributes?.getNamedItem("name")?.nodeValue ?: continue
                names.add(name)
            }
            return names
        }

        val basePlurals = parsePluralNames(File(resDir, "values/strings.xml"))
        assertTrue("Expected at least 4 plurals resources", basePlurals.size >= 4)

        for (localeDir in locales) {
            val localized = parsePluralNames(File(resDir, "$localeDir/strings.xml"))
            assertEquals("Plurals parity mismatch in $localeDir", basePlurals, localized)
        }

        // Also confirm brand strings no longer say "PaySnap" in any locale
        for (localeDir in locales) {
            val content = File(resDir, "$localeDir/strings.xml").readText()
            assertFalse("Found stale PaySnap brand text in $localeDir/strings.xml", content.contains("PaySnap"))
        }
    }
}
