package com.example.paysnap.ui.split.items

import android.graphics.Bitmap
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.pressBack
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.platform.app.InstrumentationRegistry
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.paysnap.domain.calculator.*
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.split.TurkishMoney
import com.example.paysnap.ui.testing.hideVisibleDialogIme
import com.example.paysnap.ui.theme.PaySnapTheme
import java.io.File
import org.hamcrest.Matcher
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runners.MethodSorters

@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ItemSplitScreenTest {
    @get:Rule val compose = createComposeRule()
    private var directory by mutableStateOf(itemPreviewDirectory())
    private var draft by mutableStateOf(ItemSplitUiState.empty())
    private var dark by mutableStateOf(false)
    private var compact by mutableStateOf(false)

    @Test fun a_visualMatrixHasLightDarkPartialEmptyAndStaleScenes() {
        draft = itemPreviewDraft(directory)
        show()
        capture("01-light-products")
        compose.runOnIdle { draft = draft.calculate(directory); dark = true; compact = true }
        scroll("item-share-ayse").assertTextEquals("270,00 TL")
        capture("02-dark-compact-results")
        compose.runOnIdle { draft = selected().saveProduct("i", "Uzun isimli ortak yemek ve içecek menüsü", "100", "3")
            .assign(directory, "i", ItemAllocation.Quantities(mapOf("ahmet" to 1))); dark = false }
        scroll("item-validation").assertTextContains("Atanmamış", substring = true)
        capture("03-partial-quantities")
        compose.runOnIdle { draft = ItemSplitUiState.empty() }
        scroll("item-add").assertIsEnabled()
        capture("04-empty")
        compose.runOnIdle { draft = itemPreviewDraft(directory); directory = PeopleManagementState(directory.people.map {
            if (it.person.id == "ayse") it.copy(isActive = false) else it
        }, directory.groups) }
        scroll("item-assign-pizza").assertIsNotEnabled()
        capture("05-stale-passive")
    }

    @Test fun b_addProductThroughRealFieldsUsesLineTotal() {
        show()
        scroll("item-add").performClick()
        fillProduct("Çay", "12,50", "2")
        compose.onNodeWithTag("item-save").performClick()
        val id = compose.runOnIdle { draft.items.single().id }
        scroll("item-card-$id").assertIsDisplayed()
        compose.onNodeWithText("2 adet · Satır toplamı 12,50 TL").assertIsDisplayed()
        assertEquals(1250L, compose.runOnIdle { draft.items.single().totalPriceKurus })
    }

    @Test fun c_priceIsLineTotalAndCrudPreservesIdentity() {
        draft = selected().saveProduct("i", "Çay", "12,50", "2")
        show()
        scroll("item-edit-i").performClick()
        fillProduct("Büyük çay", "15,75", "3")
        compose.onNodeWithTag("item-save").performClick()
        assertEquals("i", compose.runOnIdle { draft.items.single().id })
        assertEquals(1575L, compose.runOnIdle { draft.items.single().totalPriceKurus })
        scroll("item-delete-i").performClick()
        compose.onNodeWithTag("item-delete-confirm").performClick()
        assertTrue(compose.runOnIdle { draft.items.isEmpty() })
    }

    @Test fun d_selectPeopleThenAssignWholeLine() {
        draft = ItemSplitUiState.empty().saveProduct("i", "İçecek", "60", "1")
        show()
        scroll("item-people").performClick()
        compose.onNodeWithTag("split-choice-ahmet").performScrollTo().performClick()
        compose.onNodeWithTag("item-selection-save").performClick()
        scroll("item-assign-i").performClick()
        compose.onNodeWithTag("split-choice-ahmet").performScrollTo().performClick()
        compose.onNodeWithTag("item-allocation-save").performClick()
        compose.onNodeWithTag("item-calculate").performClick()
        scroll("item-share-ahmet").assertTextEquals("60,00 TL")
    }

    @Test fun e_sharedPizzaUiResultEqualsRealDomainEngine() {
        draft = itemPreviewDraft(directory).clearAssignment("pizza")
        show()
        scroll("item-assign-pizza").performClick()
        compose.onNodeWithTag("item-allocation-SHARED").performScrollTo().performClick()
        compose.onNodeWithTag("split-choice-ayse").performScrollTo().performClick()
        compose.onNodeWithTag("split-choice-ahmet").performScrollTo().performClick()
        compose.onNodeWithTag("item-allocation-save").performClick()
        compose.onNodeWithTag("item-calculate").performClick()
        val engine = ItemAssignmentState(listOf(SplitParticipant("ahmet"), SplitParticipant("ayse")),
            listOf(SplitLineItem("pizza", "Pizza", 30000), SplitLineItem("icecek", "İçecek", 6000), SplitLineItem("tatli", "Tatlı", 12000)),
            allocations = mapOf("pizza" to ItemAllocation.Shared(listOf("ahmet", "ayse")),
                "icecek" to ItemAllocation.Whole("ahmet"), "tatli" to ItemAllocation.Whole("ayse")))
        engine.personShares.forEach { share -> scroll("item-share-${share.participant.id}").assertTextEquals(TurkishMoney.format(share.amountKurus)) }
        scroll("item-total").assertTextEquals("Ürün toplamı: ${TurkishMoney.format(engine.totalKurus)}")
        scroll("item-distributed").assertTextEquals("Dağıtılan: ${TurkishMoney.format(engine.assignedTotalKurus)}")
    }

    @Test fun f_invalidPriceAndQuantityKeepDialogAndDraftSafe() {
        show()
        scroll("item-add").performClick()
        fillProduct("Çay", "-1", "1")
        compose.onNodeWithTag("item-save").performClick()
        compose.onNodeWithTag("item-dialog-error").performScrollTo().assertTextContains("negatif", substring = true)
        compose.onNodeWithTag("item-price").performScrollTo().performClick().performTextReplacement("100")
        compose.onNodeWithTag("item-quantity").performScrollTo().performTextReplacement("1,5")
        compose.hideVisibleDialogIme()
        compose.onNodeWithTag("item-save").performClick()
        compose.onNodeWithTag("item-dialog-error").performScrollTo().assertTextContains("tam sayı", substring = true)
        assertTrue(compose.runOnIdle { draft.items.isEmpty() })
    }

    @Test fun g_quantityUiTracksPartialThenCompleteDistribution() {
        draft = selected().saveProduct("i", "Üçlü menü", "100", "3")
        show()
        scroll("item-assign-i").performClick()
        compose.onNodeWithTag("item-allocation-QUANTITIES").performScrollTo().performClick()
        compose.onNodeWithTag("item-count-ahmet").performScrollTo().performClick().performTextReplacement("1")
        compose.hideVisibleDialogIme()
        compose.onNodeWithTag("item-allocation-save").performClick()
        compose.onNodeWithTag("item-calculate").assertIsNotEnabled()
        scroll("item-assign-i").performClick()
        compose.onNodeWithTag("item-count-ayse").performScrollTo().performClick().performTextReplacement("2")
        compose.hideVisibleDialogIme()
        compose.onNodeWithTag("item-allocation-save").performClick()
        compose.onNodeWithTag("item-calculate").performClick()
        scroll("item-share-ahmet").assertTextEquals("33,34 TL")
        scroll("item-share-ayse").assertTextEquals("66,66 TL")
    }

    @Test fun h_editAndExternalDirectoryChangeHideOldResults() {
        draft = itemPreviewDraft(directory).calculate(directory)
        show()
        scroll("item-share-ahmet").assertExists()
        compose.runOnIdle { directory = PeopleManagementState(directory.people.map {
            if (it.person.id == "ahmet") ManagedPerson(Person("ahmet", "Yeni ad")) else it
        }, directory.groups) }
        compose.onNodeWithTag("item-result").assertDoesNotExist()
        compose.onNodeWithTag("item-calculate").assertIsEnabled().performClick()
        scroll("item-reset-pizza").performClick()
        compose.onNodeWithTag("item-result").assertDoesNotExist()
        compose.onNodeWithTag("item-calculate").assertIsNotEnabled()
    }

    @Test fun i_darkNarrowLargeFontKeepsActionsAccessible() {
        dark = true; compact = true
        directory = PeopleManagementState(listOf(ManagedPerson(Person("a", "Aynı isimli çok uzun bir katılımcı adı")),
            ManagedPerson(Person("b", "Aynı isimli çok uzun bir katılımcı adı"))))
        draft = ItemSplitUiState.empty().let { it.withSelection(it.selection.withPeople(directory, listOf("a", "b"))) }
            .saveProduct("long", "Ailece paylaşılan çok uzun isimli akşam yemeği menüsü", "0,01", "1")
            .assign(directory, "long", ItemAllocation.Shared(listOf("a", "b")))
        show()
        compose.onNodeWithTag("item-calculate").assertIsDisplayed().performClick()
        scroll("item-share-a").assertTextEquals("0,01 TL")
        scroll("item-share-b").assertTextEquals("0,00 TL")
        scroll("item-edit-long").assertIsDisplayed()
        capture("06-long-names-compact")
    }

    @Test fun j_realKeyboardBackCancelsUnappliedProduct() {
        show()
        scroll("item-add").performClick()
        compose.onNodeWithTag("item-name").performClick().performTextInput("Kaydedilmemiş ürün")
        waitForDialogIme(true)
        onView(isRoot()).inRoot(isDialog()).perform(pressBack())
        waitForDialogIme(false)
        compose.onNodeWithTag("item-save").assertExists()
        onView(isRoot()).inRoot(isDialog()).perform(pressBack())
        compose.onNodeWithTag("item-save").assertDoesNotExist()
        assertTrue(compose.runOnIdle { draft.items.isEmpty() })
        scroll("item-add").assertIsDisplayed()
    }

    @Test fun k_savedStateRestoresDraftAndRequiresFreshCalculation() {
        val restorer = StateRestorationTester(compose)
        restorer.setContent { PaySnapTheme { ItemSplitContent(directory) } }
        scroll("item-add").performClick()
        fillProduct("Saklanan taslak", "0", "2")
        compose.onNodeWithTag("item-save").performClick()
        restorer.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("item-list").performScrollToNode(hasText("Saklanan taslak"))
        compose.onNodeWithText("Saklanan taslak").assertIsDisplayed()
        compose.onNodeWithTag("item-calculate").assertIsNotEnabled()
        compose.onNodeWithTag("item-result").assertDoesNotExist()
    }

    private fun selected() = ItemSplitUiState.empty().let { it.withSelection(it.selection.withPeople(directory, listOf("ahmet", "ayse"))) }
    private fun show() { compose.setContent { PaySnapTheme(darkTheme = dark) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, if (compact) 1.6f else 1f)) {
            Box(if (compact) Modifier.width(320.dp) else Modifier) { ItemSplitScreen(directory, draft, { draft = it }) }
        }
    } } }
    private fun scroll(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("item-list").performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag)
    }
    private fun fillProduct(name: String, price: String, count: String) {
        compose.onNodeWithTag("item-name").performScrollTo().performClick().performTextReplacement(name)
        compose.onNodeWithTag("item-price").performScrollTo().performTextReplacement(price)
        compose.onNodeWithTag("item-quantity").performScrollTo().performTextReplacement(count)
        compose.hideVisibleDialogIme()
    }
    private fun capture(name: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.getExternalFilesDir(null), "item-split-7.3").apply { mkdirs() }
        val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        image.recycle()
    }
    private fun waitForDialogIme(visible: Boolean) {
        lateinit var root: View
        onView(isRoot()).inRoot(isDialog()).perform(object : ViewAction {
            override fun getConstraints(): Matcher<View> = isRoot()
            override fun getDescription() = "Observe dialog keyboard visibility"
            override fun perform(uiController: UiController, view: View) { root = view }
        })
        compose.waitUntil(5000) { compose.runOnUiThread {
            root.hasWindowFocus() && ViewCompat.getRootWindowInsets(root)?.isVisible(WindowInsetsCompat.Type.ime()) == visible
        } }
    }
}
