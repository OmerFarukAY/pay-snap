package com.example.paysnap.ui.groups

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paysnap.ui.people.PersonUiModel
import com.example.paysnap.ui.theme.PaySnapTheme
import com.example.paysnap.ui.testing.dismissDialogWithSystemBack
import com.example.paysnap.ui.testing.hideVisibleDialogIme
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Independent test Activity; callback tests do not claim Room persistence. */
class GroupManagementScreenTest {
    @get:Rule val compose = createComposeRule()
    private val state = mutableStateOf(GroupUiState())
    private val created = mutableListOf<Pair<String, List<String>>>()
    private val renamed = mutableListOf<Pair<String, String>>()
    private val memberships = mutableListOf<Pair<String, List<String>>>()
    private val deleted = mutableListOf<String>()
    private var retries = 0
    private val people = listOf(
        PersonUiModel("a", "Deniz Kaya", true), PersonUiModel("b", "Deniz Kaya", false),
        PersonUiModel("c", "İpek Yılmaz", true), PersonUiModel("d", "Çağrı Demir", true)
    )

    @Test fun emptyDirectoryShowsCountAndCreateAction() {
        show(GroupUiState())
        compose.onNodeWithTag("groups-empty").assertIsDisplayed()
        compose.onNodeWithText("0 grup").assertIsDisplayed()
        compose.onNodeWithTag("group-create").assertIsEnabled()
    }

    @Test fun listShowsEmptyGroupMemberSummaryAndInactiveWarning() {
        show(GroupUiState(listOf(GroupUiModel("g", "Okul", listOf("a", "b", "c", "d")), GroupUiModel("empty", "Hafta Sonu")), people))
        compose.onNodeWithText("4 üye").assertIsDisplayed()
        compose.onNodeWithText("+1").assertIsDisplayed()
        compose.onNodeWithTag("group-inactive-g").assertIsDisplayed()
        screenNode("group-empty").assertIsDisplayed()
        compose.onNodeWithText("Henüz üye yok").assertIsDisplayed()
    }

    @Test fun createValidatesNameThenDispatchesEmptyGroupOnceWithoutFakeSuccess() {
        show(GroupUiState())
        compose.onNodeWithTag("group-create").performClick()
        compose.onNodeWithTag("group-save").performClick()
        compose.onNodeWithText("Bir grup adı yaz.").assertIsDisplayed()
        formNode("group-name-input").performTextInput("Hafta Sonu")
        compose.hideVisibleDialogIme()
        compose.onNodeWithTag("group-save").performClick()
        compose.onNodeWithTag("group-save").assertIsNotEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("Hafta Sonu" to emptyList<String>()), created); assertTrue(state.value.groups.isEmpty()) }
        compose.onNodeWithTag("group-editor").assertIsDisplayed()
        compose.runOnIdle { replace(groups = listOf(GroupUiModel("new", "Hafta Sonu")), result = GroupActionResult(1, true)) }
        compose.onNodeWithTag("group-editor").assertDoesNotExist()
        compose.onNodeWithTag("group-new").assertIsDisplayed()
    }

    @Test fun createWithMembersPreservesSelectionOrderAndDistinctPersonIds() {
        show(GroupUiState(people = people))
        compose.onNodeWithTag("group-create").performClick()
        formNode("group-name-input").performTextInput("Okul")
        compose.hideVisibleDialogIme()
        formNode("candidate-c").performClick()
        formNode("candidate-a").performClick()
        compose.onNodeWithTag("group-save").performClick()
        compose.runOnIdle { assertEquals(listOf("Okul" to listOf("c", "a")), created) }
    }

    @Test fun renameSameNamedGroupUsesExactIdAndDoesNotChangeMemberships() {
        val groups = listOf(GroupUiModel("one", "Ev", listOf("a")), GroupUiModel("two", "Ev", listOf("c")))
        show(GroupUiState(groups, people))
        openMenu("two", "Adı değiştir")
        formNode("group-name-input").assertTextContains("Ev").performTextReplacement("İkinci Ev")
        compose.hideVisibleDialogIme()
        compose.onNodeWithTag("group-save").performClick()
        compose.runOnIdle {
            assertEquals(listOf("two" to "İkinci Ev"), renamed)
            assertEquals(listOf("c"), state.value.groups.last().memberIds)
        }
    }

    @Test fun memberDraftCanAddRemoveAndCancelWithoutChangingExternalState() {
        show(single(listOf("a")))
        screenNode("group-members-g").performClick()
        formNode("member-remove-a").performClick()
        formNode("candidate-c").performClick()
        compose.onNodeWithText("Vazgeç").performClick()
        compose.runOnIdle { assertTrue(memberships.isEmpty()); assertEquals(listOf("a"), state.value.groups.single().memberIds) }
    }

    @Test fun existingInactiveMemberStaysInSubmittedListAndHasStatusSemantics() {
        show(single(listOf("b", "a")))
        screenNode("group-members-g").performClick()
        formNode("selected-b").assertIsDisplayed()
        compose.onNode(hasStateDescription("Seçili, pasif")).assertIsDisplayed()
        compose.onNodeWithTag("group-save").performClick()
        compose.runOnIdle { assertEquals(listOf("g" to listOf("b", "a")), memberships) }
    }

    @Test fun removedInactiveMemberCannotBeAddedBackAndNewInactiveMemberIsDisabled() {
        show(single(listOf("b")))
        screenNode("group-members-g").performClick()
        formNode("member-remove-b").performClick()
        formNode("candidate-b").assertIsNotEnabled().performClick()
        compose.onNodeWithTag("selected-b").assertDoesNotExist()
        compose.onNodeWithTag("group-save").performClick()
        compose.runOnIdle { assertEquals(listOf("g" to emptyList<String>()), memberships) }
    }

    @Test fun newInactiveMemberCannotBeSelectedWhenCreatingGroup() {
        show(GroupUiState(people = people))
        compose.onNodeWithTag("group-create").performClick()
        formNode("candidate-b").assertIsNotEnabled()
        compose.onNode(hasStateDescription("Seçilemez, pasif")).assertIsDisplayed()
    }

    @Test fun moveButtonsSubmitOrderedIdsAndDisableBoundaryMoves() {
        show(single(listOf("a", "c")))
        screenNode("group-members-g").performClick()
        formNode("member-up-a").assertIsNotEnabled()
        formNode("member-up-c").performClick()
        formNode("selected-c").assertIsDisplayed()
        compose.onNodeWithText("1. İpek Yılmaz").assertIsDisplayed()
        formNode("member-down-a").assertIsNotEnabled()
        compose.onNodeWithTag("group-save").performClick()
        compose.runOnIdle { assertEquals(listOf("g" to listOf("c", "a")), memberships) }
    }

    @Test fun deleteSameNamedGroupRequiresConfirmationAndPreservesPeopleUntilAcknowledgement() {
        show(GroupUiState(listOf(GroupUiModel("one", "Ev"), GroupUiModel("two", "Ev")), people))
        openMenu("two", "Grubu sil")
        compose.onNodeWithTag("group-delete-dialog").assertIsDisplayed()
        compose.runOnIdle { assertTrue(deleted.isEmpty()) }
        compose.onNodeWithTag("group-save").performClick()
        compose.runOnIdle { assertEquals(listOf("two"), deleted); assertEquals(2, state.value.groups.size); assertEquals(people, state.value.people) }
        compose.onNodeWithTag("group-delete-dialog").assertIsDisplayed()
    }

    @Test fun cancelDeleteLeavesGroupAndDoesNotDispatch() {
        show(single())
        openMenu("g", "Grubu sil")
        compose.onNodeWithText("Vazgeç").performClick()
        compose.onNodeWithTag("group-delete-dialog").assertDoesNotExist()
        compose.runOnIdle { assertTrue(deleted.isEmpty()); assertEquals(1, state.value.groups.size) }
    }

    @Test fun failureKeepsDraftAndStaleCompletionCannotUnlockRetry() {
        show(GroupUiState(actionResult = GroupActionResult(5, true)))
        compose.onNodeWithTag("group-create").performClick()
        formNode("group-name-input").performTextInput("Çağrı")
        compose.hideVisibleDialogIme()
        compose.onNodeWithTag("group-save").performClick()
        // The owner may acknowledge only after the asynchronous pointer click dispatched.
        compose.waitUntil(5000) { compose.runOnUiThread { created.size == 1 } }
        compose.onNodeWithTag("group-save").assertIsNotEnabled()
        compose.runOnIdle { replace(result = GroupActionResult(6, false)) }
        compose.onNodeWithText("Grup işlemi tamamlanamadı. Değişikliklerini koruduk; yeniden deneyebilirsin.").assertIsDisplayed()
        formNode("group-name-input").assertTextContains("Çağrı")
        compose.onNodeWithTag("group-save").assertIsEnabled().performClick()
        compose.waitUntil(5000) { compose.runOnUiThread { created.size == 2 } }
        compose.runOnIdle { replace(result = GroupActionResult(5, true)) }
        compose.onNodeWithTag("group-save").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(2, created.size); replace(result = GroupActionResult(7, false)) }
        compose.onNodeWithTag("group-save").assertIsEnabled()
    }

    @Test fun turkishGroupSearchKeepsInactiveMembershipAndClears() {
        show(GroupUiState(listOf(GroupUiModel("g", "İpek", listOf("b")), GroupUiModel("other", "Işıl")), people))
        compose.onNodeWithTag("groups-search").performTextInput("İPEK")
        compose.onNodeWithTag("group-g").assertIsDisplayed()
        compose.onNodeWithTag("group-other").assertDoesNotExist()
        compose.onNodeWithTag("group-inactive-g").assertIsDisplayed()
        compose.onNodeWithTag("groups-search").performTextReplacement("Bulunamayan")
        compose.onNodeWithTag("groups-no-results").assertIsDisplayed()
        compose.onNodeWithContentDescription("Grup aramasını temizle").performClick()
        screenNode("group-other").assertIsDisplayed()
    }

    @Test fun loadingReadFailureRetryAndSavingLockAreVisible() {
        show(GroupUiState(isLoading = true))
        compose.onNodeWithTag("groups-loading").assertIsDisplayed()
        compose.onNodeWithTag("group-create").assertIsNotEnabled()
        compose.runOnIdle { replace(loading = false, failed = true) }
        compose.onNodeWithTag("groups-retry").performClick()
        compose.runOnIdle { assertEquals(1, retries); replace(groups = listOf(GroupUiModel("g", "Ev")), failed = false, saving = true) }
        compose.onNodeWithTag("group-menu-g").assertIsNotEnabled()
        compose.onNodeWithTag("group-create").assertIsNotEnabled()
    }

    @Test fun keyboardDoneAndSystemBackAreSafe() {
        show(GroupUiState())
        compose.onNodeWithTag("group-create").performClick()
        formNode("group-name-input").performTextInput("Taslak")
        compose.dismissDialogWithSystemBack("group-editor")
        compose.onNodeWithTag("group-editor").assertDoesNotExist()
        compose.runOnIdle { assertTrue(created.isEmpty()) }
        compose.onNodeWithTag("group-create").performClick()
        formNode("group-name-input").performTextInput("Ofis")
        compose.onNodeWithTag("group-name-input").performImeAction()
        compose.onNodeWithTag("group-save").assertIsNotEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf("Ofis" to emptyList<String>()), created)
            assertTrue(renamed.isEmpty())
            assertTrue(memberships.isEmpty())
            assertTrue(deleted.isEmpty())
            assertTrue(state.value.groups.isEmpty())
        }
    }

    @Test fun newlyInactiveSelectionIsRevalidatedBeforeSending() {
        show(single())
        screenNode("group-members-g").performClick()
        formNode("candidate-c").performClick()
        compose.runOnIdle { replace(persons = people.map { if (it.id == "c") it.copy(isActive = false) else it }) }
        compose.onNodeWithTag("group-save").performClick()
        compose.runOnIdle { assertTrue(memberships.isEmpty()) }
        compose.onNodeWithText("Yeni üyeler aktif olmalı. Pasif kişiyi seçimden çıkar.")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
    }

    @Test fun longListAndNamesUseStableIdsForMenus() {
        val groups = List(60) { GroupUiModel("g$it", if (it == 59) "Çok Uzun Grup Adı ".repeat(20).trim() else "Grup $it") }
        show(GroupUiState(groups))
        openMenu("g59", "Adı değiştir")
        formNode("group-name-input").assertTextContains(groups.last().name).performTextReplacement("Son grup")
        compose.hideVisibleDialogIme()
        compose.onNodeWithTag("group-save").performClick()
        compose.runOnIdle { assertEquals(listOf("g59" to "Son grup"), renamed) }
    }

    @Test fun lightListPresentationAndMenuTouchTarget() {
        show(presentation())
        val node = compose.onNodeWithTag("group-menu-g").fetchSemanticsNode().boundsInRoot
        val pixels = 48 * InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
        assertTrue("Menu target ${node.width}x${node.height}; expected $pixels", node.width >= pixels - 1 && node.height >= pixels - 1)
        capture("light")
    }

    @Test fun darkListPresentationKeepsInactiveWarningReadable() {
        show(presentation(), dark = true)
        compose.onNodeWithTag("group-inactive-g").assertIsDisplayed()
        capture("dark")
    }

    @Test fun memberDialogPresentationAndSearchPreserveSelectedOrder() {
        show(single(listOf("a", "b")))
        screenNode("group-members-g").performClick()
        capture("members", "group-editor")
        formNode("member-search").performTextInput("İPEK")
        compose.hideVisibleDialogIme()
        formNode("candidate-c").assertIsDisplayed().performClick()
        compose.onNodeWithTag("group-save").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("g" to listOf("a", "b", "c")), memberships) }
    }

    @Test fun smallScreenAndLargeTextKeepListAndDialogActionsAvailable() {
        show(GroupUiState(listOf(GroupUiModel("g", "Çok Uzun Grup Adı Olan Arkadaşlarımız", listOf("a", "b"))), people), width = 320.dp, fontScale = 1.6f)
        screenNode("group-g").assertIsDisplayed()
        capture("large-text")
        screenNode("group-members-g").performClick()
        compose.onNodeWithTag("group-save").assertIsDisplayed().assertIsEnabled()
        formNode("selected-a").assertIsDisplayed()
        val textHeight = compose.onNodeWithText("1. Deniz Kaya").fetchSemanticsNode().boundsInRoot.height
        val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
        assertTrue("Dialog must inherit enlarged text; measured ${textHeight}px", textHeight >= 24 * density)
        capture("large-dialog", "group-editor")
        formNode("member-remove-b").assertIsDisplayed().performClick()
        compose.onNodeWithTag("group-save").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("g" to listOf("a")), memberships) }
    }

    private fun show(initial: GroupUiState, dark: Boolean = false, width: Dp = 360.dp, fontScale: Float = 1f) {
        state.value = initial
        compose.setContent {
            val density = LocalDensity.current
            val config = Configuration(LocalConfiguration.current).apply { screenWidthDp = width.value.toInt() }
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale), LocalConfiguration provides config) {
                PaySnapTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.width(width).fillMaxHeight()) {
                                GroupManagementScreen(state.value, onQueryChange = { replace(query = it) },
                                    onCreateGroup = { name, ids -> created.add(name to ids) },
                                    onRenameGroup = { id, name -> renamed.add(id to name) },
                                    onSetGroupMembers = { id, ids -> memberships.add(id to ids) },
                                    onDeleteGroup = { deleted.add(it) }, onRetry = { retries++ },
                                    modifier = Modifier.fillMaxSize().testTag("groups-screen"))
                            }
                        }
                    }
                }
            }
        }
    }

    private fun replace(groups: List<GroupUiModel> = state.value.groups, persons: List<PersonUiModel> = state.value.people,
        query: String = state.value.query, loading: Boolean = state.value.isLoading, failed: Boolean = state.value.loadFailed,
        saving: Boolean = state.value.isSaving, result: GroupActionResult? = state.value.actionResult) {
        state.value = GroupUiState(groups, persons, query, loading, failed, saving, result, state.value.retiredGroupIds)
    }

    private fun single(ids: List<String> = emptyList()) = GroupUiState(listOf(GroupUiModel("g", "Okul Arkadaşları", ids)), people)
    private fun presentation() = GroupUiState(listOf(GroupUiModel("g", "Okul Arkadaşları", listOf("a", "c", "b", "d")), GroupUiModel("empty", "Hafta Sonu")), people)
    private fun screenNode(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("groups-list").performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag)
    }
    private fun formNode(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("group-form-list").performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag)
    }
    private fun openMenu(id: String, label: String) {
        screenNode("group-menu-$id").performClick()
        compose.onNodeWithText(label).performClick()
    }
    private fun capture(label: String, tag: String = "groups-screen") {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = File(requireNotNull(context.getExternalFilesDir("paysnap-ui-tests")), "groups-6.2-$label.png")
        output.outputStream().use { assertTrue(compose.onNodeWithTag(tag).captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
