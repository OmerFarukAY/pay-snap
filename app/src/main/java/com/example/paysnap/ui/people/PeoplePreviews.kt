package com.example.paysnap.ui.people

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.example.paysnap.ui.theme.PaySnapTheme

/** Display-only fixtures: no fake success, mutations, IDs or persistence generated here. */
private val previewPeople = listOf(
    PersonUiModel("preview-1", "İpek Yılmaz", true),
    PersonUiModel("preview-2", "Çağrı Demir", true),
    PersonUiModel("preview-3", "Deniz Kaya", true),
    PersonUiModel("preview-4", "Işıl Öztürk", false)
)

@Composable
private fun PeoplePreview(state: PeopleUiState, dark: Boolean = false) {
    PaySnapTheme(darkTheme = dark) {
        PeopleManagementScreen(state, {}, {}, {}, { _, _ -> }, { _, _ -> }, {})
    }
}

@Preview(name = "Kişiler · Açık", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun PeopleLightPreview() = PeoplePreview(PeopleUiState(previewPeople))

@Preview(name = "Kişiler · Koyu", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun PeopleDarkPreview() = PeoplePreview(PeopleUiState(previewPeople), dark = true)

@Preview(name = "İlk kişi", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun PeopleEmptyPreview() = PeoplePreview(PeopleUiState())

@Preview(name = "Arama sonucu yok", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun PeopleNoResultsPreview() = PeoplePreview(PeopleUiState(previewPeople, query = "Bulunamayan"))

@Preview(name = "Yükleniyor", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun PeopleLoadingPreview() = PeoplePreview(PeopleUiState(isLoading = true))

@Preview(name = "Yükleme hatası", showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun PeopleErrorPreview() = PeoplePreview(PeopleUiState(loadFailed = true))

@Preview(name = "Büyük metin", showBackground = true, widthDp = 320, heightDp = 800, fontScale = 1.6f)
@Composable
private fun PeopleLargeTextPreview() = PeoplePreview(PeopleUiState(previewPeople))
