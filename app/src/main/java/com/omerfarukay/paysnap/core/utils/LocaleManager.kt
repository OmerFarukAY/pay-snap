package com.omerfarukay.paysnap.core.utils

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

object LocaleManager {
    val supportedLanguageCodes = listOf("en", "tr", "es", "fr", "it")

    fun applyLanguage(languageCode: String?) {
        val locales = if (languageCode.isNullOrBlank() || languageCode == "system") {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(languageCode.lowercase(Locale.ROOT))
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }

    fun currentEffectiveLanguageCode(): String {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        val lang = if (!appLocales.isEmpty) {
            appLocales[0]?.language
        } else {
            Locale.getDefault().language
        }?.lowercase(Locale.ROOT)
        return if (lang != null && lang in supportedLanguageCodes) lang else "en"
    }

    fun systemLocale(): Locale = Locale.getDefault()
}
