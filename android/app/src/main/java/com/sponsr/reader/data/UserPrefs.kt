package com.sponsr.reader.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_prefs")

/** Persistent user settings backed by DataStore. Defaults: both on. */
class UserPrefs(context: Context) {
    private val store = context.applicationContext.dataStore

    val autoDownloads: Flow<Boolean> = store.data.map { it[KEY_AUTO_DOWNLOADS] ?: true }
    val navHints: Flow<Boolean> = store.data.map { it[KEY_NAV_HINTS] ?: true }
    /** UI language: "ru" or "en". Default Russian. */
    val language: Flow<String> = store.data.map { it[KEY_LANGUAGE] ?: "ru" }
    /** Display profile: "LCD", "OLED" or "Kaleido". Default LCD. */
    val displayProfile: Flow<String> = store.data.map { it[KEY_DISPLAY_PROFILE] ?: "LCD" }

    // Article list filter/sort — persisted so they survive the process death that
    // Onyx readers trigger when the app leaves the foreground.
    val articlesSortNewest: Flow<Boolean> = store.data.map { it[KEY_ART_SORT_NEWEST] ?: true }
    val articlesUnreadOnly: Flow<Boolean> = store.data.map { it[KEY_ART_UNREAD] ?: false }

    /** Reader font size percent (70..200) and dark theme. */
    val readerFontPct: Flow<Int> = store.data.map { it[KEY_READER_FONT] ?: 100 }
    val readerDark: Flow<Boolean> = store.data.map { it[KEY_READER_DARK] ?: false }

    suspend fun setAutoDownloads(enabled: Boolean) {
        store.edit { it[KEY_AUTO_DOWNLOADS] = enabled }
    }

    suspend fun setNavHints(enabled: Boolean) {
        store.edit { it[KEY_NAV_HINTS] = enabled }
    }

    suspend fun setLanguage(lang: String) {
        store.edit { it[KEY_LANGUAGE] = lang }
    }

    suspend fun setDisplayProfile(profile: String) {
        store.edit { it[KEY_DISPLAY_PROFILE] = profile }
    }

    suspend fun setArticlesSortNewest(v: Boolean) { store.edit { it[KEY_ART_SORT_NEWEST] = v } }
    suspend fun setArticlesUnreadOnly(v: Boolean) { store.edit { it[KEY_ART_UNREAD] = v } }
    suspend fun setReaderFontPct(p: Int) { store.edit { it[KEY_READER_FONT] = p } }
    suspend fun setReaderDark(d: Boolean) { store.edit { it[KEY_READER_DARK] = d } }

    private companion object {
        val KEY_AUTO_DOWNLOADS = booleanPreferencesKey("auto_downloads")
        val KEY_NAV_HINTS = booleanPreferencesKey("nav_hints")
        val KEY_LANGUAGE = stringPreferencesKey("language")
        val KEY_DISPLAY_PROFILE = stringPreferencesKey("display_profile")
        val KEY_ART_SORT_NEWEST = booleanPreferencesKey("art_sort_newest")
        val KEY_ART_UNREAD = booleanPreferencesKey("art_unread")
        val KEY_READER_FONT = intPreferencesKey("reader_font_pct")
        val KEY_READER_DARK = booleanPreferencesKey("reader_dark")
    }
}
