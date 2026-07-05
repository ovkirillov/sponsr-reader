package com.sponsr.reader.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_prefs")

/** Persistent user settings backed by DataStore. Defaults: both on. */
class UserPrefs(context: Context) {
    private val store = context.applicationContext.dataStore

    val autoDownloads: Flow<Boolean> = store.data.map { it[KEY_AUTO_DOWNLOADS] ?: true }
    val navHints: Flow<Boolean> = store.data.map { it[KEY_NAV_HINTS] ?: true }

    suspend fun setAutoDownloads(enabled: Boolean) {
        store.edit { it[KEY_AUTO_DOWNLOADS] = enabled }
    }

    suspend fun setNavHints(enabled: Boolean) {
        store.edit { it[KEY_NAV_HINTS] = enabled }
    }

    private companion object {
        val KEY_AUTO_DOWNLOADS = booleanPreferencesKey("auto_downloads")
        val KEY_NAV_HINTS = booleanPreferencesKey("nav_hints")
    }
}
