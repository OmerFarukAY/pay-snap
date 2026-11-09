package com.example.paysnap.ui.split

import android.graphics.Bitmap
import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paysnap.domain.calculator.BillSplitCalculator
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.theme.PaySnapTheme
import java.io.File
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runners.MethodSorters

/** Independent Compose test host. No MainActivity/navigation or production DB mutation. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class BillSplitScreenTest {
    @get:Rule val compose = createComposeRule()
    private val source = mutableStateOf<PeopleManagementState?>(directory())
    private val loading = mutableStateOf(false)
    private val loadFailed = mutableStateOf(false)
    private var hostView: View? = null
    private var retries = 0

    @Test fun a_previewMatrixRendersNineRealScenesAndCapturesImages() {
        val scene = mutableIntStateOf(0)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, if (scene.intValue == 7) 1.6f else 1f)) {
                Box(if (scene.intValue == 7) Modifier.width(320.dp).fillMaxHeight() else Modifier.fillMaxSize()) {
                    key(scene.intValue) { BillSplitPreviewScene(scene.intValue) }
                }
            }
        }
        val folder = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "split-7.1-previews")
        assertTrue(folder.mkdirs() || folder.isDirectory)
        for (index in 0..8) {
            compose.runOnIdle { scene.intValue = index }
            compose.onNodeWithTag("split-screen").assertIsDisplayed()
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            assertTrue(image.width > 0 && image.height > 0)
            File(folder, "preview-${index + 1}.png").outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        }
    }

    @Test fun b_emptyDirectoryCannotCalculate() {
        source.value = PeopleManagementState()
        show()
        scroll("split-empty").assertIsDisplayed()
        compose.onNodeWithTag("split-calculate").assertIsNotEnabled()
    }

    @Test fun c_choicesOnlyIncludeActivePeopleAndSelectionCanBeRemoved() {
        show()
        scroll("split-choice-a").performClick()
        scroll("split-choice-b").performClick()
        scroll("split-count").assertTextEquals("2 kişi seçili")
        compose.onNodeWithTag("split-choice-inactive").assertDoesNotExist()
        scroll("split-choice-a").performClick()
        scroll("split-count").assertTextEquals("1 kişi seçili")
    }

    @Test fun d_sameNamesAreSelectedByExactId() {
        show()
        scroll("split-choice-b").performClick()
        amount("1")
        calculate()
        scroll("split-result-b").assertIsDisplayed()
        compose.onNodeWithTag("split-result-a").assertDoesNotExist()
        compose.onNodeWithTag("split-share-b").assertTextEquals("1,00 TL")
    }

    @Test fun e_groupUsesActualMembershipOrderAndRealRemainder() {
        show()
        scroll("split-mode-group").performClick()
        scroll("split-group-g").performClick()
        amount("100")
        calculate()
        val expected = BillSplitCalculator.splitEqually(10000L, directory().participantsForGroup("g"))
        expected.forEach { share ->
            scroll("split-result-${share.participant.id}")
            compose.onNodeWithTag("split-share-${share.participant.id}").assertTextEquals(TurkishMoney.format(share.amountKurus))
        }
        scroll("split-share-c").assertTextEquals("33,34 TL")
    }

    @Test fun f_inactiveGroupShowsExactErrorAndBlocksEngine() {
        show()
        scroll("split-mode-group").performClick()
        scroll("split-group-passive").performClick()
        amount("100")
        scroll("split-selection-error").assertTextEquals(INACTIVE_GROUP_MESSAGE)
        compose.onNodeWithTag("split-calculate").assertIsNotEnabled()
        scroll("split-count").assertTextEquals("2 kişi seçili")
    }

    @Test fun g_invalidMoneyNeverShowsResult() {
        show(selected())
        amount("100,555")
        compose.onNodeWithTag("split-calculate").assertIsNotEnabled()
        compose.onNodeWithTag("split-amount").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        compose.onNodeWithTag("split-totals").assertDoesNotExist()
        amount("-1")
        compose.onNodeWithTag("split-calculate").assertIsNotEnabled()
    }

    @Test fun h_calculationRowsAndUiTotalExactlyMatchRealEngine() {
        show(selected())
        amount("100")
        calculate()
        val expected = BillSplitCalculator.splitEqually(10000L, listOf("a", "b", "c").map { directory().participantForPerson(it) })
        var readTotal = 0L
        expected.forEach { share ->
            scroll("split-share-${share.participant.id}")
            val text = compose.onNodeWithTag("split-share-${share.participant.id}").fetchSemanticsNode()
                .config[SemanticsProperties.Text].joinToString("") { it.text }
            val value = TurkishMoney.parse(text.removeSuffix(" TL"))
            assertEquals(share.amountKurus, value)
            readTotal = Math.addExact(readTotal, value)
        }
        assertEquals(10000L, readTotal)
        scroll("split-result-identity-a").assertTextEquals("Kimlik: a")
        scroll("split-result-identity-b").assertTextEquals("Kimlik: b")
        scroll("split-distributed").assertTextEquals("Toplam dağıtılan: 100,00 TL")
        compose.onNodeWithTag("split-calculate").assertIsNotEnabled()
    }

    @Test fun i_amountChangeInvalidatesAndRecalculates() {
        show(selected())
        amount("100"); calculate()
        scroll("split-totals").assertIsDisplayed()
        amount("300")
        compose.onNodeWithTag("split-totals").assertDoesNotExist()
        calculate()
        scroll("split-share-a").assertTextEquals("100,00 TL")
    }

    @Test fun j_participantRemovalInvalidatesResultAndChangesTotalShares() {
        show(selected().withAmount("100").calculate(directory()))
        scroll("split-chooser-toggle").performClick()
        scroll("split-choice-b").performClick()
        compose.onNodeWithTag("split-totals").assertDoesNotExist()
        calculate()
        scroll("split-share-a").assertTextEquals("50,00 TL")
        scroll("split-share-c").assertTextEquals("50,00 TL")
        compose.onNodeWithTag("split-result-b").assertDoesNotExist()
    }

    @Test fun k_modeSwitchClearsRatherThanMergingSelections() {
        show(selected().withAmount("100"))
        scroll("split-mode-group").performClick()
        scroll("split-count").assertTextEquals("0 kişi seçili")
        scroll("split-group-g").performClick()
        scroll("split-mode-people").performClick()
        scroll("split-count").assertTextEquals("0 kişi seçili")
        compose.onNodeWithTag("split-calculate").assertIsNotEnabled()
    }

    @Test fun l_domainRefreshImmediatelyHidesStaleResult() {
        show(selected().withAmount("100").calculate(directory()))
        scroll("split-totals").assertIsDisplayed()
        compose.runOnIdle { source.value = directory(bActive = false) }
        compose.onNodeWithTag("split-totals").assertDoesNotExist()
        compose.onNodeWithTag("split-calculate").assertIsNotEnabled()
        scroll("split-selection-error").assertTextContains("pasif", substring = true)
    }

    @Test fun m_darkThemeWorksWithRealResult() {
        show(selected().withAmount("100").calculate(directory()), dark = true)
        scroll("split-share-a").assertTextEquals("33,34 TL")
        compose.onNodeWithTag("split-screen").captureToImage().let { assertTrue(it.width > 0) }
    }

    @Test fun n_compact320DpAndLargeFontKeepActionAndResultsAccessible() {
        show(selected().withAmount("100").calculate(directory()), compact = true)
        compose.onNodeWithTag("split-calculate").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        scroll("split-share-c").assertTextEquals("33,33 TL")
        scroll("split-mode-group").assertHeightIsAtLeast(48.dp)
    }

    @Test fun o_keyboardImeDoneAndAccessibleCheckboxHaveRealSemantics() {
        show()
        scroll("split-choice-a").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .assertHeightIsAtLeast(48.dp).performClick()
        scroll("split-amount").performClick().performTextInput("100,50")
        compose.waitUntil(10000) { ViewCompat.getRootWindowInsets(requireNotNull(hostView))?.isVisible(WindowInsetsCompat.Type.ime()) == true }
        // UX-01 puts actions in the scrollable content while the IME is visible.
        scroll("split-calculate").assertIsDisplayed().assertIsEnabled()
        scroll("split-amount").performImeAction()
        compose.waitUntil(10000) { ViewCompat.getRootWindowInsets(requireNotNull(hostView))?.isVisible(WindowInsetsCompat.Type.ime()) != true }
        calculate()
        scroll("split-share-a").assertTextEquals("100,50 TL")
    }

    @Test fun p_manyLongNamesScrollToLastStableIdentity() {
        val many = splitPreviewDirectory(many = true)
        source.value = many
        show(BillSplitUiState.empty().withPeople(many, many.activePeople.map { it.id }).withAmount("1").calculate(many))
        scroll("split-result-preview-30").assertIsDisplayed()
        compose.onNodeWithTag("split-share-preview-30").assertTextEquals("0,03 TL")
        scroll("split-result-preview-1").assertIsDisplayed()
        compose.onNodeWithTag("split-share-preview-1").assertTextEquals("0,04 TL")
    }

    @Test fun q_zeroAndOneKurusUseDomainPolicyWithoutRoundingLoss() {
        show(selected())
        amount("0"); calculate()
        scroll("split-share-a").assertTextEquals("0,00 TL")
        amount("0,01"); calculate()
        scroll("split-share-a").assertTextEquals("0,01 TL")
        scroll("split-share-b").assertTextEquals("0,00 TL")
        scroll("split-share-c").assertTextEquals("0,00 TL")
    }

    @Test fun r_emptyGroupCannotCalculate() {
        show()
        scroll("split-mode-group").performClick()
        scroll("split-group-empty").performClick()
        amount("100")
        compose.onNodeWithTag("split-calculate").assertIsNotEnabled()
        scroll("split-selection-error").assertTextContains("Bu grupta kişi yok.", substring = true)
    }

    @Test fun s_loadingAndFailedReloadBlockStaleSnapshotAndOfferRetry() {
        loading.value = true
        show(selected().withAmount("100").calculate(directory()))
        compose.onNodeWithTag("split-loading").assertIsDisplayed()
        compose.onNodeWithTag("split-calculate").assertIsNotEnabled()
        compose.runOnIdle { loading.value = false; loadFailed.value = true }
        scroll("split-retry").performClick()
        assertEquals(1, retries)
        compose.onNodeWithTag("split-calculate").assertIsNotEnabled()
        compose.onNodeWithTag("split-totals").assertDoesNotExist()
    }

    @Test fun t_longMaximumDisplaysExactAmountAndOverflowDisablesAction() {
        show(BillSplitUiState.empty().withPeople(directory(), listOf("a")))
        amount("92.233.720.368.547.758,07"); calculate()
        scroll("split-share-a").assertTextEquals("92.233.720.368.547.758,07 TL")
        amount("92.233.720.368.547.758,08")
        compose.onNodeWithTag("split-calculate").assertIsNotEnabled()
    }

    @Test fun u_savedStateRestoresDraftButRequiresFreshCalculation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { PaySnapTheme { BillSplitContent(directory(), initialState = selected()) } }
        amount("100"); calculate()
        scroll("split-totals").assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("split-totals").assertDoesNotExist()
        scroll("split-count").assertTextEquals("3 kişi seçili")
        calculate()
        scroll("split-share-a").assertTextEquals("33,34 TL")
    }

    private fun show(initial: BillSplitUiState = BillSplitUiState.empty(), dark: Boolean = false, compact: Boolean = false) {
        compose.setContent {
            hostView = LocalView.current
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, if (compact) 1.6f else 1f)) {
                PaySnapTheme(darkTheme = dark) {
                    Box(if (compact) Modifier.width(320.dp).fillMaxHeight() else Modifier.fillMaxSize()) {
                        BillSplitContent(source.value, isLoading = loading.value, loadFailed = loadFailed.value,
                            onRetry = { retries++ }, initialState = initial)
                    }
                }
            }
        }
    }

    private fun scroll(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("split-list").performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag)
    }
    private fun amount(value: String) {
        scroll("split-amount").performTextReplacement(value)
        compose.onNodeWithTag("split-amount").performImeAction()
    }
    private fun calculate() { compose.onNodeWithTag("split-calculate").assertIsEnabled().performClick() }
    private fun selected() = BillSplitUiState.empty().withPeople(directory(), listOf("a", "b", "c"))
    private fun directory(bActive: Boolean = true) = PeopleManagementState(listOf(
        ManagedPerson(Person("a", "Deniz Kaya")), ManagedPerson(Person("b", "Deniz Kaya"), bActive),
        ManagedPerson(Person("c", "İpek Öztürk")), ManagedPerson(Person("inactive", "Pasif Kişi"), false)
    ), listOf(PersonGroup("g", "Arkadaşlar", listOf("c", "a", "b")),
        PersonGroup("passive", "Eski Grup", listOf("a", "inactive")), PersonGroup("empty", "Boş Grup")))
}
