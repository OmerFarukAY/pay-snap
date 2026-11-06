package com.example.paysnap.ui.people.integration

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.paysnap.data.local.room.persistence.PeopleRoomStore
import com.example.paysnap.domain.people.PeopleManagement
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.ui.people.PeopleFilter
import com.example.paysnap.ui.theme.PaySnapTheme
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

/** UI event + real coordinator + real SQLite, verified through a separate DB connection. */
class PeopleGroupsComposeIntegrationTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var fixture: PeopleGroupsRoomFixture
    private var extraCoordinator: PeopleGroupsCoordinator? = null
    @Before fun before() { fixture = PeopleGroupsRoomFixture() }
    @After fun after() { extraCoordinator?.close(); fixture.close() }

    @Test fun personAndMemberGroupCreatedFromRealScreensCommitBeforeDialogsClose() {
        val c = fixture.coordinator()
        ready(c); show(c)
        compose.onNodeWithTag("people-add").performClick()
        compose.onNodeWithTag("person-name-input").performTextInput("Ece")
        compose.onNodeWithTag("person-save").performClick()
        completed { c.state.value.peopleResult?.succeeded == true }
        compose.onNodeWithTag("person-name-dialog").assertDoesNotExist()
        val person = io { fixture.independentLoad().people.single().person }
        assertEquals("Ece", person.displayName)
        compose.onNodeWithTag("person-${person.id}").assertIsDisplayed()
        compose.onNodeWithTag("integration-groups-tab").performClick()
        compose.onNodeWithTag("group-create").performClick()
        form("group-name-input").performTextInput("Gerçek Grup")
        form("candidate-${person.id}").performClick()
        compose.onNodeWithTag("group-save").performClick()
        completed { c.state.value.groupResult?.succeeded == true }
        compose.onNodeWithTag("group-editor").assertDoesNotExist()
        val disk = io { fixture.independentLoad() }
        assertEquals(listOf(person.id), disk.groups.single().memberIds)
        compose.onNodeWithTag("group-${disk.groups.single().id}").assertIsDisplayed()
        capture("saved-group")
    }

    @Test fun sqliteFailureKeepsPersonDraftThenRealRetryCommitsAndCloses() {
        val c = fixture.coordinator(); ready(c)
        io { fixture.database.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER integration_abort_person BEFORE INSERT ON people BEGIN SELECT RAISE(ABORT, 'test failure'); END") }
        show(c)
        compose.onNodeWithTag("people-add").performClick()
        compose.onNodeWithTag("person-name-input").performTextInput("Taslak İpek")
        compose.onNodeWithTag("person-save").performClick()
        completed { c.state.value.peopleResult?.sequence == 1L }
        compose.onNodeWithTag("person-name-input").assertTextContains("Taslak İpek")
        compose.onNodeWithTag("person-save").assertIsEnabled()
        assertFalse(c.state.value.peopleResult!!.succeeded)
        assertTrue(io { fixture.independentLoad().people.isEmpty() })
        io { fixture.database.openHelper.writableDatabase.execSQL("DROP TRIGGER integration_abort_person") }
        compose.onNodeWithTag("person-save").performClick()
        completed { c.state.value.peopleResult?.sequence == 2L }
        compose.onNodeWithTag("person-name-dialog").assertDoesNotExist()
        assertEquals("Taslak İpek", io { fixture.independentLoad().people.single().person.displayName })
    }

    @Test fun deactivationFromPersonScreenUpdatesSameMembershipOnGroupScreen() {
        io { fixture.seed() }
        val c = fixture.coordinator(); ready(c); show(c)
        compose.onNodeWithTag("people-list").performScrollToNode(hasTestTag("menu-b"))
        compose.onNodeWithTag("menu-b").performClick()
        compose.onNodeWithText("Pasifleştir").performClick()
        compose.onNodeWithTag("confirm-deactivate").performClick()
        completed { c.state.value.peopleResult?.succeeded == true }
        val disk = io { fixture.independentLoad() }
        assertFalse(disk.findPerson("b")!!.isActive)
        assertTrue(disk.findPerson("a")!!.isActive)
        assertEquals(listOf("a", "b"), disk.findGroup("g")!!.memberIds)
        compose.onNodeWithTag("integration-groups-tab").performClick()
        compose.onNodeWithTag("group-inactive-g").assertIsDisplayed()
        assertFalse(c.state.value.groupsUi.people.first { it.id == "b" }.isActive)
    }

    @Test fun queriesAndFilterSurviveCommittedUpdatesReloadAndScreenSwitch() {
        io { fixture.seed() }
        val c = fixture.coordinator(); ready(c); show(c)
        compose.onNodeWithTag("people-filter-ACTIVE").performClick()
        compose.onNodeWithTag("people-search").performTextInput("Deniz")
        assertTrue(io { c.renamePerson("a", "Deniz Yeni").await().succeeded })
        compose.onNodeWithTag("people-search").assertTextContains("Deniz")
        assertEquals(PeopleFilter.ACTIVE, c.state.value.peopleFilter)
        compose.onNodeWithTag("integration-groups-tab").performClick()
        compose.onNodeWithTag("groups-search").performTextInput("Ev")
        assertTrue(io { c.renameGroup("g", "Ev Yeni").await().succeeded })
        assertTrue(io { c.reload().await().succeeded })
        compose.onNodeWithTag("groups-search").assertTextContains("Ev")
        compose.onNodeWithTag("integration-people-tab").performClick()
        compose.onNodeWithTag("people-search").assertTextContains("Deniz")
        assertEquals("Deniz Yeni", io { fixture.independentLoad().findPerson("a")!!.person.displayName })
    }

    @Test fun pendingSaveDisablesDoubleSubmitAndBothScreensUntilActualRoomCommit() {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val storage = object : PeopleGroupsStorage {
            override suspend fun load() = fixture.store.load()
            override suspend fun saveTransition(expected: PeopleManagementState, next: PeopleManagementState) {
                entered.complete(Unit)
                release.await() // Delay before the real transaction, without blocking Main.
                fixture.store.saveTransition(expected, next)
            }
        }
        val c = PeopleGroupsCoordinator(storage, fixture.scope).also { extraCoordinator = it }
        ready(c); show(c)
        try {
            compose.onNodeWithTag("people-add").performClick()
            compose.onNodeWithTag("person-name-input").performTextInput("Tek Kayıt")
            compose.onNodeWithTag("person-save").performClick()
            completed { entered.isCompleted }
            compose.onNodeWithTag("person-save").assertIsNotEnabled().performClick()
            assertTrue(c.state.value.peopleUi.isSaving && c.state.value.groupsUi.isSaving)
            assertNull(c.state.value.peopleResult)
            assertTrue(io { fixture.independentLoad().people.isEmpty() })
            release.complete(Unit)
            completed { c.state.value.peopleResult?.succeeded == true }
            compose.onNodeWithTag("person-name-dialog").assertDoesNotExist()
            assertEquals(1, io { fixture.independentLoad().people.size })
            assertEquals(1L, c.state.value.peopleResult!!.sequence)
        } finally { release.complete(Unit) }
    }

    @Test fun passiveReorderAndDeleteFromGroupUiPersistOrderThenRetirement() {
        io { fixture.seed(integrationSeed(bActive = false)) }
        val c = fixture.coordinator(); ready(c); show(c)
        compose.onNodeWithTag("integration-groups-tab").performClick()
        groupNode("group-members-g").performClick()
        form("member-up-b").performClick()
        compose.onNodeWithTag("group-save").performClick()
        completed { c.state.value.groupResult?.sequence == 1L }
        compose.onNodeWithTag("group-editor").assertDoesNotExist()
        assertEquals(listOf("b", "a"), io { fixture.independentLoad().findGroup("g")!!.memberIds })
        assertFalse(io { fixture.independentLoad().findPerson("b")!!.isActive })
        groupNode("group-menu-g").performClick()
        compose.onNodeWithText("Grubu sil").performClick()
        compose.onNodeWithTag("group-save").performClick()
        completed { c.state.value.groupResult?.sequence == 2L }
        compose.onNodeWithTag("group-delete-dialog").assertDoesNotExist()
        val disk = io { fixture.independentLoad() }
        assertNull(disk.findGroup("g"))
        assertEquals(setOf("old", "g"), disk.retiredGroupIds)
        assertEquals(3, disk.people.size)
        assertNull(c.state.value.peopleResult)
    }

    @Test fun realConflictKeepsRenameDraftAndRetryUsesRefreshedSnapshot() {
        io { fixture.seed() }
        val c = fixture.coordinator(); ready(c); show(c)
        compose.onNodeWithTag("people-list").performScrollToNode(hasTestTag("edit-a"))
        compose.onNodeWithTag("edit-a").performClick()
        compose.onNodeWithTag("person-name-input").performTextReplacement("Kullanıcı Taslağı")
        io {
            val external = PeopleRoomStore(fixture.open())
            val old = external.load()
            external.saveTransition(old, PeopleManagement().renamePerson(old, "a", "Winner"))
        }
        compose.onNodeWithTag("person-save").performClick()
        completed { c.state.value.peopleResult?.sequence == 1L }
        assertEquals(PeopleGroupsProblem.CONFLICT, c.state.value.problem)
        compose.onNodeWithTag("person-name-input").assertTextContains("Kullanıcı Taslağı")
        assertEquals("Winner", io { fixture.independentLoad().findPerson("a")!!.person.displayName })
        assertEquals("Winner", c.state.value.groupsUi.people.first().displayName)
        compose.onNodeWithTag("person-save").assertIsEnabled().performClick()
        completed { c.state.value.peopleResult?.sequence == 2L }
        compose.onNodeWithTag("person-name-dialog").assertDoesNotExist()
        assertEquals("Kullanıcı Taslağı", io { fixture.independentLoad().findPerson("a")!!.person.displayName })
    }

    @Test fun realReadFailureAndRetryAreDrivenThroughWrapper() {
        io {
            fixture.seed()
            fixture.database.openHelper.writableDatabase.execSQL("UPDATE people SET displayName = ' bad ' WHERE id = 'a'")
        }
        val c = fixture.coordinator()
        io { c.initialLoad.await() }
        show(c)
        compose.onNodeWithTag("people-load-error").assertIsDisplayed()
        compose.onNodeWithTag("people-add").assertIsNotEnabled()
        io { fixture.database.openHelper.writableDatabase.execSQL("UPDATE people SET displayName = 'Deniz' WHERE id = 'a'") }
        compose.onNodeWithTag("people-retry").performClick()
        completed { !c.state.value.loadFailed && !c.state.value.isLoading }
        compose.onNodeWithTag("person-a").assertIsDisplayed()
        assertDirectory(integrationSeed(), io { fixture.independentLoad() })
    }

    @Test fun replacementCoordinatorReloadsWithoutInheritingCancelledDialogLatch() {
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val storage = object : PeopleGroupsStorage {
            override suspend fun load() = fixture.store.load()
            override suspend fun saveTransition(expected: PeopleManagementState, next: PeopleManagementState) {
                entered.complete(Unit)
                gate.await()
                fixture.store.saveTransition(expected, next)
            }
        }
        val old = PeopleGroupsCoordinator(storage, fixture.scope).also { extraCoordinator = it }
        ready(old)
        val holder = mutableStateOf(old)
        compose.setContent { PaySnapTheme { PeopleGroupsContent(holder.value) } }
        compose.onNodeWithTag("people-add").performClick()
        compose.onNodeWithTag("person-name-input").performTextInput("İptal edilen taslak")
        compose.onNodeWithTag("person-save").performClick()
        completed { entered.isCompleted }
        compose.onNodeWithTag("person-save").assertIsNotEnabled()
        old.close()
        val replacement = fixture.coordinator()
        ready(replacement)
        compose.runOnIdle { holder.value = replacement }
        compose.onNodeWithTag("person-name-dialog").assertDoesNotExist()
        compose.onNodeWithTag("people-add").assertIsEnabled().performClick()
        compose.onNodeWithTag("person-name-input").performTextInput("Yeni oturum")
        compose.onNodeWithTag("person-save").performClick()
        completed { replacement.state.value.peopleResult?.succeeded == true }
        assertEquals(listOf("Yeni oturum"), io { fixture.independentLoad().people.map { it.person.displayName } })
    }

    private fun ready(c: PeopleGroupsCoordinator) { assertTrue(io { c.initialLoad.await().succeeded }) }
    private fun show(c: PeopleGroupsCoordinator) {
        compose.setContent { PaySnapTheme { PeopleGroupsContent(c, Modifier.fillMaxSize().testTag("integration-content")) } }
    }
    private fun completed(condition: () -> Boolean) { compose.waitUntil(15_000, condition); compose.waitForIdle() }
    private fun <T> io(block: suspend () -> T): T = runBlocking(Dispatchers.IO) { withTimeout(30_000) { block() } }
    private fun form(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("group-form-list").performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag)
    }
    private fun groupNode(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("groups-list").performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag)
    }
    private fun capture(label: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(requireNotNull(context.getExternalFilesDir("paysnap-ui-tests")), "integration-6.3-$label.png")
        file.outputStream().use {
            assertTrue(compose.onNodeWithTag("integration-content").captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}
