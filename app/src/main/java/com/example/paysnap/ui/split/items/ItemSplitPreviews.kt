package com.example.paysnap.ui.split.items

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.example.paysnap.domain.calculator.ItemAllocation
import com.example.paysnap.domain.people.*
import com.example.paysnap.ui.theme.PaySnapTheme
import com.example.paysnap.ui.split.adjustments.BillAdjustmentUiState

internal fun itemPreviewDirectory() = PeopleManagementState(listOf(
    ManagedPerson(Person("ahmet", "Ahmet")), ManagedPerson(Person("ayse", "Ayşe"))
), listOf(PersonGroup("masa", "Akşam yemeği", listOf("ahmet", "ayse"))))

internal fun itemPreviewDraft(directory: PeopleManagementState): ItemSplitUiState {
    var draft = ItemSplitUiState.empty()
    draft = draft.withSelection(draft.selection.withPeople(directory, listOf("ahmet", "ayse")))
        .saveProduct("pizza", "Pizza", "300", "1").saveProduct("icecek", "İçecek", "60", "1")
        .saveProduct("tatli", "Tatlı", "120", "1")
        .assign(directory, "pizza", ItemAllocation.Shared(listOf("ahmet", "ayse")))
        .assign(directory, "icecek", ItemAllocation.Whole("ahmet"))
        .assign(directory, "tatli", ItemAllocation.Whole("ayse"))
    return draft
}

@Preview(name = "Ürünler · açık", showBackground = true)
@Composable private fun ItemSplitLightPreview() {
    val directory = itemPreviewDirectory()
    PaySnapTheme(darkTheme = false) { ItemSplitScreen(directory, itemPreviewDraft(directory), {}) }
}

@Preview(name = "Ürünler · koyu · dar", widthDp = 320, fontScale = 1.4f)
@Composable private fun ItemSplitDarkPreview() {
    val directory = itemPreviewDirectory()
    PaySnapTheme(darkTheme = true) { ItemSplitScreen(directory, itemPreviewDraft(directory).calculate(directory), {}) }
}

@Preview(name = "Boş hesap", showBackground = true)
@Composable private fun ItemSplitEmptyPreview() {
    PaySnapTheme { ItemSplitContent(PeopleManagementState()) }
}

@Preview(name = "İndirim ve bahşiş · koyu", widthDp = 320, fontScale = 1.6f)
@Composable private fun ItemSplitAdjustmentsPreview() {
    val directory = itemPreviewDirectory()
    val draft = itemPreviewDraft(directory).withAdjustments(BillAdjustmentUiState("48", "24")).calculate(directory)
    PaySnapTheme(darkTheme = true) { ItemSplitScreen(directory, draft, {}) }
}
