package com.sentinel.detector.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.sentinel.detector.domain.model.AppSettings
import com.sentinel.detector.domain.model.ScanSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.sentinelDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sentinel_local_store"
)

class LocalPreferencesRepository(
    private val context: Context
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val settingsKey = stringPreferencesKey("app_settings_json")
    private val historyKey = stringPreferencesKey("scan_history_json")

    val settingsFlow: Flow<AppSettings> = context.sentinelDataStore.data.map { prefs ->
        val raw = prefs[settingsKey]
        if (raw.isNullOrBlank()) {
            AppSettings()
        } else {
            runCatching { json.decodeFromString<AppSettings>(raw) }.getOrDefault(AppSettings())
        }
    }

    val historyFlow: Flow<List<ScanSession>> = context.sentinelDataStore.data.map { prefs ->
        val raw = prefs[historyKey]
        if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<ScanSession>>(raw) }
                .getOrDefault(emptyList())
                .sortedByDescending { it.completedAtMillis }
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.sentinelDataStore.edit { prefs ->
            val current = prefs[settingsKey]
                ?.let { runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull() }
                ?: AppSettings()
            val updated = transform(current)
            prefs[settingsKey] = json.encodeToString(updated)
        }
    }

    suspend fun addScanSession(session: ScanSession) {
        context.sentinelDataStore.edit { prefs ->
            val existing = prefs[historyKey]
                ?.let { runCatching { json.decodeFromString<List<ScanSession>>(it) }.getOrNull() }
                ?: emptyList()
            val updated = (listOf(session) + existing).take(100)
            prefs[historyKey] = json.encodeToString(updated)
        }
    }

    suspend fun deleteScanSession(sessionId: String) {
        context.sentinelDataStore.edit { prefs ->
            val existing = prefs[historyKey]
                ?.let { runCatching { json.decodeFromString<List<ScanSession>>(it) }.getOrNull() }
                ?: emptyList()
            val updated = existing.filterNot { it.id == sessionId }
            prefs[historyKey] = json.encodeToString(updated)
        }
    }

    suspend fun clearAllHistory() {
        context.sentinelDataStore.edit { prefs ->
            prefs.remove(historyKey)
        }
    }
}
