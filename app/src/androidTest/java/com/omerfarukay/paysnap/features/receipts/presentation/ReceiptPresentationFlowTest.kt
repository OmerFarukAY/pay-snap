package com.omerfarukay.paysnap.features.receipts.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.theme.AppThemeMode
import com.omerfarukay.paysnap.core.theme.DenkTheme
import com.omerfarukay.paysnap.features.groups.domain.GuestParticipant
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.groups.domain.MemberRole
import com.omerfarukay.paysnap.features.receipts.domain.editor.ReceiptEditor
import com.omerfarukay.paysnap.features.receipts.domain.editor.ReceiptEditorState
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptItem
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSaveOperation
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSavePayload
import com.omerfarukay.paysnap.features.receipts.domain.receiptsplit.ReceiptSaveScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReceiptPresentationFlowTest {
    @get:Rule val compose = createComposeRule()

    @Test fun compactReceiptSplitsSignedDiscountWithGuestAndBuildsExactSavePayload() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val owner = GroupMember("pilot-owner", "Üye", MemberRole.OWNER)
        val guest = GroupMember(GuestParticipant.newId(), "Misafir")
        val scope = ReceiptSaveScope("local-presentation-run", "local-presentation-group", owner.uid)
        val group = GroupModel(scope.groupId, "Yerel Sunum", defaultCurrency = "TRY",
            inviteCode = "LOCAL", createdBy = owner.uid)
        val receipt = ReceiptEditor(ReceiptEditorState(
            items = listOf(
                ReceiptItem(name = "Burger", quantity = 3, totalPriceKurus = 78_299),
                ReceiptItem(name = "İndirim", totalPriceKurus = -10_000),
            ),
            detectedTotalKurus = 68_299,
        )).toConfirmedReceipt()
        val session = ReceiptSplitSaveSession(
            scope, group, listOf(owner, guest), "TRY", receipt, null,
            ReceiptSaveOperation(scope, { true }, { error("Cloud write outside local fixture") },
                { _, _ -> error("Archive write outside local fixture") }),
        )
        var submitted: ReceiptSavePayload? = null
        compose.setContent {
            val device = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(device.density, 1.6f)) {
                Box(Modifier.width(320.dp)) {
                    DenkTheme(themeMode = AppThemeMode.LIGHT) {
                        ReceiptItemSplitScreen(session, onBack = {}, onSave = { submitted = it }, onSaved = { false })
                    }
                }
            }
        }

        val label = app.getString(R.string.receipt_split_save_expense)
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(label, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertFalse(layouts.single().hasVisualOverflow)
        compose.onNodeWithText(label).assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle {
            val result = checkNotNull(submitted)
            assertEquals(68_299L, result.expense.totalMinor)
            assertEquals(68_299L, result.archive.finalTotalMinor)
            assertEquals(listOf(34_149L, 34_150L), result.expense.splits.values.sorted())
            assertEquals(setOf(owner.uid, guest.uid), result.expense.splits.keys)
            assertEquals(listOf(78_299L), result.archive.items.map { it.totalMinor })
        }
    }
}
