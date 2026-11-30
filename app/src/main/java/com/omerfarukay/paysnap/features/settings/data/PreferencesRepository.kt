package com.omerfarukay.paysnap.features.settings.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.omerfarukay.paysnap.core.theme.AppThemeMode
import com.omerfarukay.paysnap.features.auth.domain.UserProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

private val Context.denkDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "denk_preferences"
)

@Singleton
class PreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val dataStore = context.denkDataStore

    val languageCodeFlow: Flow<String?> = dataStore.data.map { prefs ->
        prefs[KEY_LANGUAGE]?.takeIf { it.isNotBlank() }
    }

    val themeModeFlow: Flow<AppThemeMode> = dataStore.data.map { prefs ->
        AppThemeMode.fromKey(prefs[KEY_THEME_MODE])
    }

    suspend fun setLanguageCode(code: String?) {
        dataStore.edit { prefs ->
            if (code.isNullOrBlank() || code == "system") {
                prefs.remove(KEY_LANGUAGE)
            } else {
                prefs[KEY_LANGUAGE] = code.lowercase()
            }
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        dataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.storageKey
        }
    }

    suspend fun cacheUserProfile(profile: UserProfile) {
        runCatching {
            val json = JSONObject().apply {
                put("uid", profile.uid)
                put("displayName", profile.displayName)
                put("preferredCurrency", profile.preferredCurrency)
                put("languageCode", profile.languageCode)
                put("createdAt", profile.createdAt.time)
                put("updatedAt", profile.updatedAt.time)
            }.toString()
            dataStore.edit { prefs ->
                prefs[KEY_CACHED_PROFILE] = json
            }
        }
    }

    suspend fun readCachedUserProfile(): UserProfile? = runCatching {
        val raw = dataStore.data.first()[KEY_CACHED_PROFILE] ?: return@runCatching null
        if (raw.isBlank()) return@runCatching null
        val json = JSONObject(raw)
        UserProfile(
            uid = json.optString("uid", ""),
            displayName = json.optString("displayName", ""),
            preferredCurrency = json.optString("preferredCurrency", "TRY"),
            languageCode = json.optString("languageCode", "en"),
            createdAt = Date(json.optLong("createdAt", System.currentTimeMillis())),
            updatedAt = Date(json.optLong("updatedAt", System.currentTimeMillis())),
        )
    }.getOrNull()

    suspend fun clearCachedUserProfile() {
        runCatching {
            dataStore.edit { prefs ->
                prefs.remove(KEY_CACHED_PROFILE)
            }
        }
    }

    companion object {
        private val KEY_LANGUAGE = stringPreferencesKey("denk_preferred_language")
        private val KEY_THEME_MODE = stringPreferencesKey("denk_preferred_theme_mode")
        private val KEY_CACHED_PROFILE = stringPreferencesKey("denk_local_user_profile")
    }
}
