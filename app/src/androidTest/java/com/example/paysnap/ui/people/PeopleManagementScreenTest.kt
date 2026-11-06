package com.example.paysnap.ui.people

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paysnap.ui.theme.PaySnapTheme
import com.example.paysnap.ui.testing.dismissDialogWithSystemBack
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Test Activity hosts the independent component; never launches or changes MainActivity. */
class PeopleManagementScreenTest {
    @get:Rule val compose = createComposeRule()
    private val state = mutableStateOf(PeopleUiState())
    private val added = mutableListOf<String>()
    private val renamed = mutableListOf<Pair<String, String>>()
    private val statuses = mutableListOf<Pair<String, Boolean>>()
    private var retries = 0

    @Test fun emptyDirectoryShowsHelpfulStateAndAddAction() {
        show(PeopleUiState())
        compose.onNodeWithTag("people-empty").assertIsDisplayed()
        compose.onNodeWithTag("people-add").assertIsEnabled()
        compose.onNodeWithText("0 kişi").assertIsDisplayed()
    }

    @Test fun sameNamesRenderAsDifferentRowsAndRetainStatusSemantics() {
        show(PeopleUiState(sample()))
        compose.onAllNodesWithText("Deniz Kaya").assertCountEquals(2)
        compose.onNodeWithTag("person-a").assertIsDisplayed()
        compose.onNodeWithTag("person-b").assertIsDisplayed()
        compose.onNode(hasStateDescription("Pasif kişi")).assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Deniz Kaya kişisini düzenle").assertCountEquals(2)
    }

    @Test fun addDialogRejectsBlankAndWhitespaceOnlyNameWithoutCallback() {
        show(PeopleUiState())
        compose.onNodeWithTag("people-add").performClick()
        compose.onNodeWithTag("person-save").performClick()
        compose.onNodeWithText("Bir kişi adı yaz.").assertIsDisplayed()
        compose.onNodeWithTag("person-name-input").performTextInput("   ")
        compose.onNodeWithTag("person-save").performClick()
        compose.runOnIdle { assertTrue(added.isEmpty()) }
    }

    @Test fun addDispatchesOnceAndWaitsForExternalCompletionInsteadOfClaimingPersistence() {
        show(PeopleUiState())
        compose.onNodeWithTag("people-add").performClick()
        compose.onNodeWithTag("person-name-input").performTextInput("İpek Öztürk")
        compose.onNodeWithTag("person-save").performClick()
        compose.onNodeWithTag("person-save").assertIsNotEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("İpek Öztürk"), added) }
        compose.onNodeWithTag("person-name-dialog").assertIsDisplayed()
        compose.onNodeWithTag("people-add").assertIsNotEnabled()
        compose.runOnIdle { replace(people = listOf(PersonUiModel("new-id", "İpek Öztürk", true)), result = PeopleActionResult(1, true)) }
        compose.onNodeWithTag("person-name-dialog").assertDoesNotExist()
        compose.onNodeWithTag("person-new-id").assertIsDisplayed()
    }

    @Test fun failedRequestKeepsDraftAllowsRetryAndIgnoresStaleCompletion() {
        show(PeopleUiState(actionResult = PeopleActionResult(5, true)))
        compose.onNodeWithTag("people-add").performClick()
        compose.onNodeWithTag("person-name-input").performTextInput("Çağrı")
        compose.onNodeWithTag("person-save").performClick()
        compose.onNodeWithTag("person-save").assertIsNotEnabled()
        compose.runOnIdle { replace(result = PeopleActionResult(6, false)) }
        compose.onNodeWithText("İşlem tamamlanamadı. Adı kontrol edip yeniden dene.").assertIsDisplayed()
        compose.onNodeWithTag("person-name-input").assertTextContains("Çağrı")
        compose.onNodeWithTag("person-save").performClick()
        compose.runOnIdle { assertEquals(listOf("Çağrı", "Çağrı"), added) }
        compose.onNodeWithTag("person-save").assertIsNotEnabled()
    }

    @Test fun editSameNamedPersonDispatchesExactIdAndPreservesOtherRow() {
        show(PeopleUiState(sample()))
        compose.onNodeWithTag("edit-b").performClick()
        compose.onNodeWithTag("person-name-input").assertTextContains("Deniz Kaya").performTextReplacement("Işıl")
        compose.onNodeWithTag("person-save").performClick()
        compose.runOnIdle {
            assertEquals(listOf("b" to "Işıl"), renamed)
            replace(people = sample().map { if (it.id == "b") it.copy(displayName = "Işıl") else it }, result = PeopleActionResult(1, true))
        }
        compose.onNodeWithTag("person-b").assertIsDisplayed()
        compose.onNodeWithText("Işıl").assertIsDisplayed()
        compose.onNodeWithText("Deniz Kaya").assertIsDisplayed()
    }

    @Test fun dismissAndSystemBackDoNotSendMutations() {
        show(PeopleUiState())
        compose.onNodeWithTag("people-add").performClick()
        compose.onNodeWithTag("person-name-input").performTextInput("Draft")
        compose.onNodeWithText("Vazgeç").performClick()
        compose.onNodeWithTag("person-name-dialog").assertDoesNotExist()
        compose.onNodeWithTag("people-add").performClick()
        compose.onNodeWithTag("person-name-input").performTextInput("Geri ile vazgeçilen taslak")
        compose.dismissDialogWithSystemBack("person-name-dialog")
        compose.onNodeWithTag("person-name-dialog").assertDoesNotExist()
        compose.runOnIdle {
            assertTrue(added.isEmpty())
            assertTrue(renamed.isEmpty())
            assertTrue(statuses.isEmpty())
            assertTrue(state.value.people.isEmpty())
        }
    }

    @Test fun keyboardDoneSubmitsValidNameOnlyOnce() {
        show(PeopleUiState())
        compose.onNodeWithTag("people-add").performClick()
        compose.onNodeWithTag("person-name-input").performTextInput("İpek")
        compose.onNodeWithTag("person-name-input").performImeAction()
        compose.runOnIdle { assertEquals(listOf("İpek"), added) }
        compose.onNodeWithTag("person-save").assertIsNotEnabled()
    }

    @Test fun deactivateRequiresConfirmationAndDoesNotDeleteOrMutateLocally() {
        show(PeopleUiState(sample().take(1)))
        compose.onNodeWithTag("menu-a").performClick()
        compose.onNodeWithText("Pasifleştir").performClick()
        compose.onNodeWithTag("person-deactivate-dialog").assertIsDisplayed()
        compose.runOnIdle { assertTrue(statuses.isEmpty()) }
        compose.onNodeWithTag("confirm-deactivate").performClick()
        compose.runOnIdle {
            assertEquals(listOf("a" to false), statuses)
            assertTrue(state.value.people.single().isActive)
        }
    }

    @Test fun inactivePersonReactivationDispatchesTrueToCorrectId() {
        show(PeopleUiState(sample().drop(1)))
        compose.onNodeWithTag("menu-b").performClick()
        compose.onNodeWithText("Yeniden etkinleştir").performClick()
        compose.runOnIdle { assertEquals(listOf("b" to true), statuses) }
        compose.onNodeWithTag("people-add").assertIsNotEnabled()
    }

    @Test fun searchUsesTurkishActiveOnlyPolicyAndCanBeCleared() {
        show(PeopleUiState(listOf(PersonUiModel("a", "İpek", true), PersonUiModel("b", "İpek", false), PersonUiModel("c", "Işıl", true))))
        compose.onNodeWithTag("people-search").performTextInput("İPEK")
        compose.onNodeWithTag("person-a").assertIsDisplayed()
        compose.onNodeWithTag("person-b").assertDoesNotExist()
        compose.onNodeWithTag("person-c").assertDoesNotExist()
        compose.onNodeWithText("Arama sonuçları · Aktif kişiler").assertIsDisplayed()
        compose.onNodeWithContentDescription("Aramayı temizle").performClick()
        compose.onNodeWithTag("person-b").assertIsDisplayed()
    }

    @Test fun statusFiltersAndNoResultsAreDistinctFromEmptyDirectory() {
        show(PeopleUiState(sample()))
        compose.onNodeWithTag("people-filter-INACTIVE").performClick()
        compose.onNodeWithTag("person-a").assertDoesNotExist()
        compose.onNodeWithTag("person-b").assertIsDisplayed()
        compose.onNodeWithTag("people-search").performTextInput("Bulunamayan")
        compose.onNodeWithTag("people-no-results").assertIsDisplayed()
        compose.onNodeWithTag("people-empty").assertDoesNotExist()
    }

    @Test fun loadingAndReadFailureAreAccessibleAndRetryDispatches() {
        show(PeopleUiState(isLoading = true))
        compose.onNodeWithTag("people-loading").assertIsDisplayed()
        compose.onNodeWithTag("people-add").assertIsNotEnabled()
        compose.runOnIdle { replace(loading = false, loadFailed = true) }
        compose.onNodeWithTag("people-load-error").assertIsDisplayed()
        compose.onNodeWithTag("people-retry").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test fun processingDisablesWritesAndFieldErrorsHaveErrorSemantics() {
        show(PeopleUiState(sample(), isSaving = true))
        compose.onNodeWithTag("edit-a").assertIsNotEnabled()
        compose.onNodeWithTag("menu-a").assertIsNotEnabled()
        compose.onNodeWithTag("people-add").assertIsNotEnabled()
        compose.runOnIdle { replace(saving = false) }
        compose.onNodeWithTag("people-add").performClick()
        compose.onNodeWithTag("person-name-input").performTextInput(" Name ")
        compose.onNodeWithTag("person-save").performClick()
        compose.onNodeWithText("Adın başındaki ve sonundaki boşlukları kaldır.")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error)).assertIsDisplayed()
    }

    @Test fun lazyListHandlesLongNamesAndStableKeysWithoutLosingIdentity() {
        val people = List(60) { PersonUiModel("id-$it", if (it == 59) "Çok Uzun Bir Kişi Adı ".repeat(20).trim() else "Person $it", true) }
        show(PeopleUiState(people))
        compose.onNodeWithTag("people-list").performScrollToNode(hasTestTag("person-id-59"))
        compose.onNodeWithTag("person-id-59").assertIsDisplayed()
        compose.onNodeWithTag("edit-id-59").performClick()
        compose.onNodeWithTag("person-name-input").assertTextContains(people.last().displayName)
    }

    @Test fun lightPresentationUsesExistingThemeAndAdequateEditTouchTarget() {
        show(PeopleUiState(presentation()), width = 360.dp)
        compose.onNodeWithTag("person-a").assertIsDisplayed()
        val bounds = compose.onNodeWithTag("edit-a").fetchSemanticsNode().boundsInRoot
        val minimumPixels = 48 * InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
        compose.runOnIdle { assertTrue("Edit target ${bounds.width}x${bounds.height}px; expected at least ${minimumPixels}px",
            bounds.height >= minimumPixels - 1 && bounds.width >= minimumPixels - 1) }
        capture("light")
    }

    @Test fun darkPresentationKeepsExplicitStatusAndReadableThemePairs() {
        show(PeopleUiState(presentation()), dark = true)
        compose.onNode(hasStateDescription("Pasif kişi")).assertIsDisplayed()
        capture("dark")
    }

    @Test fun smallWidthAndLargeTextKeepActionsAndLongNameAvailable() {
        show(PeopleUiState(listOf(PersonUiModel("a", "Çağrı Çok Uzun Bir Kişi Adı Öztürk", true))), fontScale = 1.6f, width = 320.dp)
        compose.onNodeWithTag("people-list").performScrollToNode(hasTestTag("person-a"))
        compose.onNodeWithTag("edit-a").assertIsDisplayed().assertIsEnabled()
        capture("large-text")
        compose.onNodeWithTag("edit-a").performClick()
        compose.onNodeWithTag("person-name-input").assertIsDisplayed()
    }

    private fun show(initial: PeopleUiState, dark: Boolean = false, fontScale: Float = 1f, width: Dp = 360.dp) {
        state.value = initial
        compose.setContent {
            val currentDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(currentDensity.density, fontScale)) {
                PaySnapTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.width(width).fillMaxHeight()) {
                                PeopleManagementScreen(state.value,
                                    onQueryChange = { replace(query = it) }, onFilterChange = { replace(filter = it) },
                                    onAddPerson = { added.add(it) }, onRenamePerson = { id, name -> renamed.add(id to name) },
                                    onSetPersonActive = { id, active -> statuses.add(id to active) }, onRetry = { retries++ },
                                    modifier = Modifier.fillMaxSize().testTag("people-screen"))
                            }
                        }
                    }
                }
            }
        }
    }

    private fun replace(people: List<PersonUiModel> = state.value.people, query: String = state.value.query,
        filter: PeopleFilter = state.value.filter, loading: Boolean = state.value.isLoading,
        loadFailed: Boolean = state.value.loadFailed, saving: Boolean = state.value.isSaving,
        result: PeopleActionResult? = state.value.actionResult) {
        state.value = PeopleUiState(people, query, filter, loading, loadFailed, saving, result)
    }

    private fun capture(label: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = requireNotNull(context.getExternalFilesDir("paysnap-ui-tests"))
        val output = File(directory, "people-6.1-$label.png")
        val bitmap = compose.onNodeWithTag("people-screen").captureToImage().asAndroidBitmap()
        output.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    private fun sample() = listOf(PersonUiModel("a", "Deniz Kaya", true), PersonUiModel("b", "Deniz Kaya", false))
    private fun presentation() = listOf(PersonUiModel("a", "İpek Yılmaz", true), PersonUiModel("c", "Çağrı Demir", true),
        PersonUiModel("d", "Deniz Kaya", true), PersonUiModel("b", "Işıl Öztürk", false))
}
