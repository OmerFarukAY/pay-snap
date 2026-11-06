package com.example.paysnap.ui.split

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.example.paysnap.domain.people.ManagedPerson
import com.example.paysnap.domain.people.PeopleManagementState
import com.example.paysnap.domain.people.Person
import com.example.paysnap.domain.people.PersonGroup
import com.example.paysnap.ui.theme.PaySnapTheme

/** Static preview fixtures only: no IDs are generated and no database is opened or written. */
internal fun splitPreviewDirectory(many: Boolean = false): PeopleManagementState {
    val people = if (many) (1..30).map {
        ManagedPerson(Person("preview-$it", "Şule Çağla Öztürk Uzun Türkçe Katılımcı Adı $it"))
    } else listOf(
        ManagedPerson(Person("preview-a", "Gökmen Bayar")),
        ManagedPerson(Person("preview-b", "İpek Öztürk")),
        ManagedPerson(Person("preview-c", "Ömer Faruk")),
        ManagedPerson(Person("preview-inactive", "Çağrı Yılmaz"), isActive = false)
    )
    return PeopleManagementState(people, if (many) emptyList() else listOf(
        PersonGroup("preview-group", "Birlikte Akşam Yemeği", listOf("preview-c", "preview-a", "preview-b")),
        PersonGroup("preview-passive", "Eski Arkadaş Grubu", listOf("preview-a", "preview-inactive"))
    ))
}

/** Shared by previews and rendering tests; result fixtures also call the real calculator. */
@Composable
internal fun BillSplitPreviewScene(scene: Int) {
    val directory = if (scene == 2) PeopleManagementState() else splitPreviewDirectory(scene == 8)
    var draft = BillSplitUiState.empty().withAmount("100")
    draft = when (scene) {
        0, 1, 7, 8 -> draft.withPeople(directory, directory.activePeople.map { it.id }).calculate(directory)
        4 -> draft.withMode(SplitSelectionMode.GROUP).withGroup(directory, "preview-group")
        5 -> draft.withMode(SplitSelectionMode.GROUP).withGroup(directory, "preview-passive")
        6 -> draft.withPeople(directory, listOf("preview-a")).withAmount("100,555")
        else -> draft
    }
    PaySnapTheme(darkTheme = scene == 1) { BillSplitContent(directory, initialState = draft) }
}

@Preview(name = "01 Açık tema — 3 kişi", showBackground = true)
@Composable private fun SplitLightPreview() = BillSplitPreviewScene(0)
@Preview(name = "02 Koyu tema — 3 kişi", showBackground = true)
@Composable private fun SplitDarkPreview() = BillSplitPreviewScene(1)
@Preview(name = "03 Kişi yok", showBackground = true)
@Composable private fun SplitEmptyPreview() = BillSplitPreviewScene(2)
@Preview(name = "04 Kişi seçimi", showBackground = true)
@Composable private fun SplitChooserPreview() = BillSplitPreviewScene(3)
@Preview(name = "05 Grup seçimi", showBackground = true)
@Composable private fun SplitGroupPreview() = BillSplitPreviewScene(4)
@Preview(name = "06 Pasif grup", showBackground = true)
@Composable private fun SplitInactivePreview() = BillSplitPreviewScene(5)
@Preview(name = "07 Geçersiz tutar", showBackground = true)
@Composable private fun SplitInvalidPreview() = BillSplitPreviewScene(6)
@Preview(name = "08 Küçük ekran büyük yazı", widthDp = 320, fontScale = 1.6f, showBackground = true)
@Composable private fun SplitCompactPreview() = BillSplitPreviewScene(7)
@Preview(name = "09 Uzun adlar çok katılımcı", showBackground = true)
@Composable private fun SplitManyPreview() = BillSplitPreviewScene(8)
