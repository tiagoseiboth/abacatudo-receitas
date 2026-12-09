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
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Preferência de tema visual do aplicativo. */
enum class ThemePreference {
    SYSTEM,
    LIGHT,
    DARK,
}

/** Sessão autenticada do Supabase persistida localmente com cifragem Android Keystore. */
@Serializable
data class StoredSupabaseSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSec: Long,
    val userId: String,
    val email: String,
)

/** Configuração ativa de conexão com o projeto Supabase (BuildConfig ou override local cifrado). */
data class SupabaseRuntimeConfig(
    val url: String,
    val anonKey: String,
    val isFromBuildConfig: Boolean,
) {
    val isConfigured: Boolean
        get() = url.isNotBlank() && anonKey.isNotBlank()
}

/** Normaliza a URL base do projeto Supabase, removendo barra final e sufixos de endpoint (`/rest/v1`, `/auth/v1`, etc.). */
fun normalizeSupabaseProjectUrl(raw: String): String {
    var cleaned = raw.trim().trimEnd('/')
    val lower = cleaned.lowercase()
    val suffixes = listOf("/rest/v1", "/auth/v1", "/storage/v1", "/realtime/v1", "/functions/v1")
    for (suffix in suffixes) {
        if (lower.endsWith(suffix)) {
            cleaned = cleaned.dropLast(suffix.length).trimEnd('/')
            break
        }
    }
    return cleaned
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

    val supabaseSessionFlow: Flow<StoredSupabaseSession?> = dataStore.data.map { preferences ->
        val encrypted = preferences[SUPABASE_SESSION_ENC] ?: return@map null
        val decrypted = runCatching { apiKeyCipher.decrypt(encrypted) }.getOrNull() ?: return@map null
        if (decrypted.isBlank()) return@map null
        runCatching { sessionJson.decodeFromString<StoredSupabaseSession>(decrypted) }.getOrNull()
    }

    val supabaseConfigFlow: Flow<SupabaseRuntimeConfig> = dataStore.data.map { preferences ->
        val overrideUrl = preferences[SUPABASE_URL_OVERRIDE]?.trim().orEmpty()
        val encryptedKey = preferences[SUPABASE_ANON_KEY_ENC]
        val overrideKey = if (!encryptedKey.isNullOrBlank()) {
            runCatching { apiKeyCipher.decrypt(encryptedKey) }.getOrNull()?.trim().orEmpty()
        } else {
            ""
        }
        if (overrideUrl.isNotBlank() && overrideKey.isNotBlank()) {
            SupabaseRuntimeConfig(
                url = normalizeSupabaseProjectUrl(overrideUrl),
                anonKey = overrideKey,
                isFromBuildConfig = false,
            )
        } else {
            SupabaseRuntimeConfig(
                url = normalizeSupabaseProjectUrl(BuildConfig.SUPABASE_URL),
                anonKey = BuildConfig.SUPABASE_ANON_KEY.trim(),
                isFromBuildConfig = true,
            )
        }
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

    suspend fun saveSupabaseSession(session: StoredSupabaseSession) {
        val rawJson = sessionJson.encodeToString(session)
        dataStore.edit { preferences ->
            preferences[SUPABASE_SESSION_ENC] = apiKeyCipher.encrypt(rawJson)
        }
    }

    suspend fun clearSupabaseSession() {
        dataStore.edit { preferences ->
            preferences.remove(SUPABASE_SESSION_ENC)
        }
    }

    suspend fun saveSupabaseConfigOverride(url: String, anonKey: String) {
        val cleanUrl = normalizeSupabaseProjectUrl(url)
        val cleanKey = anonKey.trim()
        dataStore.edit { preferences ->
            if (cleanUrl.isBlank() || cleanKey.isBlank()) {
                preferences.remove(SUPABASE_URL_OVERRIDE)
                preferences.remove(SUPABASE_ANON_KEY_ENC)
            } else {
                preferences[SUPABASE_URL_OVERRIDE] = cleanUrl
                preferences[SUPABASE_ANON_KEY_ENC] = apiKeyCipher.encrypt(cleanKey)
            }
        }
    }

    suspend fun clearSupabaseConfigOverride() {
        dataStore.edit { preferences ->
            preferences.remove(SUPABASE_URL_OVERRIDE)
            preferences.remove(SUPABASE_ANON_KEY_ENC)
        }
    }

    private companion object {
        const val DEFAULT_CATALOG_VERSION = 1
        val GEMINI_API_KEY_ENC = stringPreferencesKey("gemini_api_key_enc")
        val LEGACY_GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val THEME_PREFERENCE = stringPreferencesKey("theme_preference")
        val CATALOG_VERSION = intPreferencesKey("catalog_version")
        val SUPABASE_SESSION_ENC = stringPreferencesKey("supabase_session_enc")
        val SUPABASE_URL_OVERRIDE = stringPreferencesKey("supabase_url_override")
        val SUPABASE_ANON_KEY_ENC = stringPreferencesKey("supabase_anon_key_enc")
        val sessionJson = Json { ignoreUnknownKeys = true }
    }
}
