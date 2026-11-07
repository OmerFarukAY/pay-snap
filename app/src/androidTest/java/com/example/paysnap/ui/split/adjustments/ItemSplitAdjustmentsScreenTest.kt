package com.example.paysnap.ui.split.adjustments

import android.graphics.Bitmap
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.paysnap.domain.calculator.*
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.split.TurkishMoney
import com.example.paysnap.ui.split.items.*
import com.example.paysnap.ui.theme.PaySnapTheme
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ItemSplitAdjustmentsScreenTest {
    @get:Rule val compose = createComposeRule()
    private var directory by mutableStateOf(itemPreviewDirectory())
    private var draft by mutableStateOf(itemPreviewDraft(directory))
    private lateinit var host: View

    @Test fun fixedDiscountAndTipUiExactlyMatchRealDomain() {
        show()
        input("adjustment-discount-input", "48")
        input("adjustment-tip-input", "24")
        compose.onNodeWithTag("item-calculate").performClick()
        val expected = BillAdjustmentCalculator.calculate(itemPreviewDraft(directory).preview(directory)!!,
            DiscountPolicy(BillAdjustment.Fixed("d", 4800)), TipPolicy(BillAdjustment.Fixed("t", 2400)))
        assertSummary(expected)
        expected.personShares.forEach { share ->
            scroll("item-share-${share.participant.id}").assertTextEquals(TurkishMoney.format(share.amounts.netKurus))
            scroll("financial-person-discount-${share.participant.id}").assertTextEquals("İndirim: −${TurkishMoney.format(share.amounts.discountKurus)}")
            scroll("financial-person-tip-${share.participant.id}").assertTextEquals("Bahşiş: +${TurkishMoney.format(share.amounts.tipKurus)}")
        }
        scroll("financial-net"); capture("01-light-financial-summary")
    }

    @Test fun changingRemovingAndRecalculatingInputsNeverAccumulatesAdjustments() {
        draft = draft.withAdjustments(BillAdjustmentUiState("48", "24")).calculate(directory)
        show()
        input("adjustment-discount-input", "96")
        compose.onNodeWithTag("financial-summary").assertDoesNotExist()
        compose.onNodeWithTag("item-calculate").performClick()
        scroll("financial-net").assertTextEquals("408,00 TL")
        scroll("adjustment-clear-discount").performClick()
        scroll("adjustment-clear-tip").performClick()
        compose.onNodeWithTag("financial-summary").assertDoesNotExist()
        compose.onNodeWithTag("item-calculate").performClick()
        scroll("financial-net").assertTextEquals("480,00 TL")
        compose.runOnIdle { draft = draft.saveProduct("pizza", "Pizza", "200", "1") }
        compose.onNodeWithTag("financial-summary").assertDoesNotExist()
        compose.onNodeWithTag("item-calculate").performClick()
        scroll("financial-net").assertTextEquals("380,00 TL")
    }

    @Test fun negativeExcessAndOverflowInputsBlockFinalResultWithText() {
        show()
        input("adjustment-discount-input", "-1")
        compose.onNodeWithTag("item-calculate").assertIsNotEnabled()
        scroll("item-validation").assertTextContains("negatif", substring = true)
        input("adjustment-discount-input", "480,01")
        scroll("item-validation").assertTextEquals("İndirim ürünler ara toplamını aşamaz.")
        compose.onNodeWithTag("financial-summary").assertDoesNotExist()
        compose.runOnIdle { draft = ItemSplitUiState.empty().let { it.withSelection(it.selection.withPeople(directory, listOf("ahmet"))) }
            .saveProduct("max", "Büyük tutar", "92.233.720.368.547.758,07", "1")
            .assign(directory, "max", ItemAllocation.Whole("ahmet")) }
        input("adjustment-tip-input", "0,01")
        scroll("item-validation").assertTextContains("sınırını", substring = true)
        compose.onNodeWithTag("item-calculate").assertIsNotEnabled()
        capture("02-overflow-warning")
    }

    @Test fun dark320DpLargeFontAndLongNamesKeepFinalAmountsReadable() {
        directory = PeopleManagementState(listOf(ManagedPerson(Person("a", "Aynı isimli çok uzun katılımcı adı")),
            ManagedPerson(Person("b", "Aynı isimli çok uzun katılımcı adı"))))
        draft = ItemSplitUiState.empty().let { it.withSelection(it.selection.withPeople(directory, listOf("a", "b"))) }
            .saveProduct("i", "Ailece paylaşılan çok uzun isimli akşam yemeği menüsü", "100", "1")
            .assign(directory, "i", ItemAllocation.Shared(listOf("a", "b")))
            .withAdjustments(BillAdjustmentUiState("10", "5"))
        show(dark = true, compact = true)
        compose.onNodeWithTag("item-calculate").assertIsDisplayed().performClick()
        scroll("financial-net").assertTextEquals("95,00 TL")
        capture("03-dark-compact-summary")
        scroll("item-share-b").assertTextEquals("47,50 TL")
        capture("04-dark-compact-person")
        scroll("adjustment-discount-input").assertIsDisplayed()
    }

    @Test fun incompleteOrPassiveDirectoryNeverShowsFinancialSummary() {
        draft = draft.clearAssignment("pizza")
        show()
        compose.onNodeWithTag("item-calculate").assertIsNotEnabled()
        compose.onNodeWithTag("financial-summary").assertDoesNotExist()
        compose.runOnIdle { draft = itemPreviewDraft(directory).calculate(directory); directory = PeopleManagementState(directory.people.map {
            if (it.person.id == "ayse") it.copy(isActive = false) else it
        }, directory.groups) }
        compose.onNodeWithTag("financial-summary").assertDoesNotExist()
        compose.onNodeWithTag("item-calculate").assertIsNotEnabled()
    }

    private fun show(dark: Boolean = false, compact: Boolean = false) { compose.setContent { PaySnapTheme(darkTheme = dark) {
        host = LocalView.current
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, if (compact) 1.6f else 1f)) {
            Box(if (compact) Modifier.width(320.dp) else Modifier) { ItemSplitScreen(directory, draft, { draft = it }) }
        }
    } } }
    private fun scroll(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("item-list").performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag)
    }
    private fun input(tag: String, value: String) {
        scroll(tag).performClick()
        compose.onNodeWithTag(tag).performTextReplacement(value)
        compose.waitUntil(10000) { imeVisible() }
        compose.onNodeWithTag(tag).performImeAction()
        compose.waitUntil(10000) { !imeVisible() }
        compose.waitForIdle()
    }
    private fun imeVisible() = compose.runOnUiThread { ViewCompat.getRootWindowInsets(host)?.isVisible(WindowInsetsCompat.Type.ime()) == true }
    private fun assertSummary(expected: FinancialSplitSummary) {
        scroll("financial-gross").assertTextEquals("Ürünler ara toplamı: ${TurkishMoney.format(expected.totals.grossKurus)}")
        scroll("financial-discount").assertTextEquals("İndirim: −${TurkishMoney.format(expected.totals.discountKurus)}")
        scroll("financial-tip").assertTextEquals("Bahşiş: +${TurkishMoney.format(expected.totals.tipKurus)}")
        scroll("financial-net").assertTextEquals(TurkishMoney.format(expected.totals.netKurus))
    }
    private fun capture(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.getExternalFilesDir(null), "adjustments-7.4").apply { mkdirs() }
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
