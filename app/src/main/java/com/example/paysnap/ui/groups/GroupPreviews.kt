package com.example.paysnap.ui.groups

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.example.paysnap.ui.people.PersonUiModel
import com.example.paysnap.ui.theme.PaySnapTheme

/** Display-only fixtures; no database writes, ID generation or fake success feedback. */
private val samplePeople = listOf(
    PersonUiModel("preview-1", "İpek Yılmaz", true),
    PersonUiModel("preview-2", "Çağrı Demir", true),
    PersonUiModel("preview-3", "Deniz Kaya", false),
    PersonUiModel("preview-4", "Işıl Öztürk", true),
    PersonUiModel("preview-5", "Ece Aksoy", true)
)
private val sampleGroups = listOf(
    GroupUiModel("preview-school", "Okul Arkadaşları", samplePeople.map { it.id }),
    GroupUiModel("preview-home", "Ev Arkadaşları", listOf("preview-1", "preview-4")),
    GroupUiModel("preview-draft", "Hafta Sonu")
)

@Composable
private fun GroupPreview(state: GroupUiState, dark: Boolean = false) {
    PaySnapTheme(darkTheme = dark) {
        GroupManagementScreen(state, {}, { _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {})
    }
}

@Preview(name = "Gruplar · Açık", widthDp = 360, heightDp = 800)
@Composable
private fun GroupsLightPreview() = GroupPreview(GroupUiState(sampleGroups, samplePeople))

@Preview(name = "Gruplar · Koyu", widthDp = 360, heightDp = 800)
@Composable
private fun GroupsDarkPreview() = GroupPreview(GroupUiState(sampleGroups, samplePeople), dark = true)

@Preview(name = "İlk grup", widthDp = 360, heightDp = 800)
@Composable
private fun GroupsEmptyPreview() = GroupPreview(GroupUiState())

@Preview(name = "Üyesiz grup", widthDp = 360, heightDp = 800)
@Composable
private fun GroupsWithoutMembersPreview() = GroupPreview(GroupUiState(listOf(GroupUiModel("draft", "Hafta Sonu"))))

@Preview(name = "Arama sonucu yok", widthDp = 360, heightDp = 800)
@Composable
private fun GroupsSearchPreview() = GroupPreview(GroupUiState(sampleGroups, samplePeople, query = "Bulunamayan"))

@Preview(name = "Yükleniyor", widthDp = 360, heightDp = 800)
@Composable
private fun GroupsLoadingPreview() = GroupPreview(GroupUiState(isLoading = true))

@Preview(name = "Yükleme hatası", widthDp = 360, heightDp = 800)
@Composable
private fun GroupsErrorPreview() = GroupPreview(GroupUiState(loadFailed = true))

@Preview(name = "Küçük ekran · Büyük yazı", widthDp = 320, heightDp = 800, fontScale = 1.6f)
@Composable
private fun GroupsLargeTextPreview() = GroupPreview(GroupUiState(sampleGroups, samplePeople))
