package com.omerfarukay.paysnap.features.groups.presentation

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.errors.AppException
import com.omerfarukay.paysnap.core.theme.AppThemeMode
import com.omerfarukay.paysnap.core.theme.DenkTheme
import com.omerfarukay.paysnap.features.groups.domain.GuestParticipant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GroupGuestsCardTest {
    @get:Rule
    val compose = createComposeRule()

    private val guest = GuestParticipant("guest:12345678-0000-4000-8000-000000000001", "Ada", archived = true)
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun restoreUsesTheExistingIdAndWaitsForTheRefreshedRoster() {
        val guests = mutableStateOf(listOf(guest))
        var requestedId: String? = null
        compose.setContent {
            DenkTheme(themeMode = AppThemeMode.LIGHT) {
                GroupGuestsCard(
                    guests = guests.value,
                    canManage = true,
                    onSave = { _, _ -> error("Unexpected save") },
                    onArchive = { error("Unexpected archive") },
                    onRestore = { requestedId = it },
                )
            }
        }

        val restore = compose.onNodeWithContentDescription(context.getString(R.string.guest_restore))
        restore.performClick()
        compose.runOnIdle { assertEquals(guest.id, requestedId) }
        compose.onNodeWithText(context.getString(R.string.guest_archived)).assertIsDisplayed()

        compose.runOnIdle { guests.value = listOf(guest.copy(archived = false)) }
        restore.assertDoesNotExist()
        compose.onNodeWithText(guest.name).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.guest_label)).assertIsDisplayed()
    }

    @Test
    fun rejectedRestoreLeavesTheGuestArchivedAndOnlyManagersSeeTheAction() {
        val canManage = mutableStateOf(false)
        var attempts = 0
        compose.setContent {
            DenkTheme(themeMode = AppThemeMode.LIGHT) {
                GroupGuestsCard(
                    guests = listOf(guest),
                    canManage = canManage.value,
                    onSave = { _, _ -> error("Unexpected save") },
                    onArchive = { error("Unexpected archive") },
                    onRestore = {
                        attempts++
                        throw AppException("Restore rejected", "permission-denied")
                    },
                )
            }
        }

        val restore = compose.onNodeWithContentDescription(context.getString(R.string.guest_restore))
        restore.assertDoesNotExist()
        compose.runOnIdle { canManage.value = true }
        restore.performClick()
        compose.runOnIdle { assertEquals(1, attempts) }
        compose.onNodeWithText(context.getString(R.string.guest_archived)).assertIsDisplayed()
        restore.assertIsEnabled()
    }
}
