package com.abacatudo.receitas.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.abacatudo.receitas.BuildConfig
import com.abacatudo.receitas.core.security.ApiKeyCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class SettingsDataStoreSecurityTest {

    private class InMemoryDataStore(
        initial: Preferences = emptyPreferences(),
    ) : DataStore<Preferences> {
        private val state = MutableStateFlow(initial)
        private val mutex = Mutex()

        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            mutex.withLock {
                val updated = transform(state.value)
                state.value = updated
                updated
            }
    }

    private class DeterministicTestCipher(
        private val failDecrypt: Boolean = false,
    ) : ApiKeyCipher {
        override fun encrypt(plainText: String): String {
            if (plainText.isBlank()) return ""
            val encoded = Base64.getEncoder().encodeToString(plainText.reversed().toByteArray(Charsets.UTF_8))
            return "test:$encoded"
        }

        override fun decrypt(cipherText: String): String? {
            if (failDecrypt) return null
            if (cipherText.isBlank()) return ""
            if (!cipherText.startsWith("test:")) return null
            return runCatching {
                val decoded = Base64.getDecoder().decode(cipherText.removePrefix("test:"))
                String(decoded, Charsets.UTF_8).reversed()
            }.getOrNull()
        }
    }

    @Test
    fun `saveGeminiApiKey stores encrypted value and returns decrypted key`() = runTest {
        val dataStore = InMemoryDataStore()
        val settings = SettingsDataStore(dataStore = dataStore, apiKeyCipher = DeterministicTestCipher())

        settings.saveGeminiApiKey("  AIza-test-123  ")

        val rawPrefs = dataStore.data.first()
        val rawEnc = rawPrefs[stringPreferencesKey("gemini_api_key_enc")]
        val rawLegacy = rawPrefs[stringPreferencesKey("gemini_api_key")]

        assertTrue(!rawEnc.isNullOrBlank())
        assertFalse(rawEnc!!.contains("AIza-test-123"))
        assertNull(rawLegacy)
        assertEquals("AIza-test-123", settings.geminiApiKeyFlow.first())
        assertTrue(settings.isApiKeyStoredFlow.first())

        settings.saveGeminiApiKey("   ")
        assertEquals(BuildConfig.DEFAULT_GEMINI_API_KEY, settings.geminiApiKeyFlow.first())
        assertFalse(settings.isApiKeyStoredFlow.first())
    }

    @Test
    fun `legacy plaintext key is readable and migrated to encrypted preference`() = runTest {
        val dataStore = InMemoryDataStore()
        val legacyKey = stringPreferencesKey("gemini_api_key")
        dataStore.edit { prefs ->
            prefs[legacyKey] = "AIza-legacy-v1"
        }

        val settings = SettingsDataStore(dataStore = dataStore, apiKeyCipher = DeterministicTestCipher())
        assertEquals("AIza-legacy-v1", settings.geminiApiKeyFlow.first())

        settings.migrateLegacyApiKeyIfNeeded()

        val rawPrefs = dataStore.data.first()
        assertNull(rawPrefs[legacyKey])
        assertTrue(!rawPrefs[stringPreferencesKey("gemini_api_key_enc")].isNullOrBlank())
        assertEquals("AIza-legacy-v1", settings.geminiApiKeyFlow.first())
    }

    @Test
    fun `corrupted ciphertext returns fallback without throwing`() = runTest {
        val dataStore = InMemoryDataStore()
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey("gemini_api_key_enc")] = "corrupted-blob"
        }

        val settings = SettingsDataStore(
            dataStore = dataStore,
            apiKeyCipher = DeterministicTestCipher(failDecrypt = true),
        )
        assertEquals(BuildConfig.DEFAULT_GEMINI_API_KEY, settings.geminiApiKeyFlow.first())
        assertFalse(settings.isApiKeyStoredFlow.first())
    }

    @Test
    fun `catalogVersion defaults to 1 and persists updates`() = runTest {
        val dataStore = InMemoryDataStore()
        val settings = SettingsDataStore(dataStore = dataStore, apiKeyCipher = DeterministicTestCipher())

        assertEquals(1, settings.catalogVersionFlow.first())
        settings.saveCatalogVersion(2)
        assertEquals(2, settings.catalogVersionFlow.first())
    }
}
