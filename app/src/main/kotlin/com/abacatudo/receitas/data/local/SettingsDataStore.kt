package com.abacatudo.receitas.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.abacatudo.receitas.BuildConfig
import com.abacatudo.receitas.core.security.AndroidKeyStoreApiKeyCipher
import com.abacatudo.receitas.core.security.ApiKeyCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Preferência de tema visual do aplicativo. */
enum class ThemePreference {
    SYSTEM,
    LIGHT,
    DARK,
}

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "abacatudo_settings",
)

/** Armazenamento reativo de preferências do aplicativo via Jetpack DataStore com cifragem de chave API. */
class SettingsDataStore(
    private val dataStore: DataStore<Preferences>,
    private val apiKeyCipher: ApiKeyCipher = AndroidKeyStoreApiKeyCipher(),
) {
    constructor(
        context: Context,
        apiKeyCipher: ApiKeyCipher = AndroidKeyStoreApiKeyCipher(),
    ) : this(context.settingsDataStore, apiKeyCipher)

    val geminiApiKeyFlow: Flow<String> = dataStore.data.map { preferences ->
        val encrypted = preferences[GEMINI_API_KEY_ENC]
        val decrypted = when {
            !encrypted.isNullOrBlank() -> runCatching { apiKeyCipher.decrypt(encrypted) }.getOrNull()
            else -> preferences[LEGACY_GEMINI_API_KEY]?.takeIf { it.isNotBlank() }
        }
        decrypted?.takeIf { it.isNotBlank() } ?: BuildConfig.DEFAULT_GEMINI_API_KEY
    }

    val isApiKeyStoredFlow: Flow<Boolean> = dataStore.data.map { preferences ->
        val encrypted = preferences[GEMINI_API_KEY_ENC]
        val decrypted = when {
            !encrypted.isNullOrBlank() -> runCatching { apiKeyCipher.decrypt(encrypted) }.getOrNull()
            else -> preferences[LEGACY_GEMINI_API_KEY]?.takeIf { it.isNotBlank() }
        }
        !decrypted.isNullOrBlank()
    }

    val themePreferenceFlow: Flow<ThemePreference> = dataStore.data.map { preferences ->
        val raw = preferences[THEME_PREFERENCE]
        ThemePreference.entries.firstOrNull { it.name == raw } ?: ThemePreference.SYSTEM
    }

    val catalogVersionFlow: Flow<Int> = dataStore.data.map { preferences ->
        preferences[CATALOG_VERSION] ?: DEFAULT_CATALOG_VERSION
    }

    suspend fun migrateLegacyApiKeyIfNeeded() {
        dataStore.edit { preferences ->
            val legacy = preferences[LEGACY_GEMINI_API_KEY]
            val hasEncrypted = !preferences[GEMINI_API_KEY_ENC].isNullOrBlank()
            if (!legacy.isNullOrBlank() && !hasEncrypted) {
                val clean = legacy.trim()
                if (clean.isNotEmpty()) {
                    preferences[GEMINI_API_KEY_ENC] = apiKeyCipher.encrypt(clean)
                }
                preferences.remove(LEGACY_GEMINI_API_KEY)
            } else if (legacy != null && hasEncrypted) {
                preferences.remove(LEGACY_GEMINI_API_KEY)
            }
        }
    }

    suspend fun saveGeminiApiKey(key: String) {
        val trimmed = key.trim()
        dataStore.edit { preferences ->
            preferences.remove(LEGACY_GEMINI_API_KEY)
            if (trimmed.isEmpty()) {
                preferences.remove(GEMINI_API_KEY_ENC)
            } else {
                preferences[GEMINI_API_KEY_ENC] = apiKeyCipher.encrypt(trimmed)
            }
        }
    }

    suspend fun saveThemePreference(pref: ThemePreference) {
        dataStore.edit { preferences ->
            preferences[THEME_PREFERENCE] = pref.name
        }
    }

    suspend fun saveCatalogVersion(version: Int) {
        dataStore.edit { preferences ->
            preferences[CATALOG_VERSION] = version
        }
    }

    private companion object {
        const val DEFAULT_CATALOG_VERSION = 1
        val GEMINI_API_KEY_ENC = stringPreferencesKey("gemini_api_key_enc")
        val LEGACY_GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val THEME_PREFERENCE = stringPreferencesKey("theme_preference")
        val CATALOG_VERSION = intPreferencesKey("catalog_version")
    }
}
