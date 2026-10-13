package com.sponsr.reader.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import com.sponsr.reader.data.Article
import com.sponsr.reader.data.Author
import com.sponsr.reader.data.Bookmark
import com.sponsr.reader.data.ReadingProgress
import com.sponsr.reader.data.SponsrDatabase
import com.sponsr.reader.data.UserPrefs
import com.sponsr.reader.ui.login.hasSponsrSession
import com.sponsr.reader.worker.LiveSync
import com.sponsr.reader.worker.SponsrSyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SponsrViewModel(application: Application) : AndroidViewModel(application) {
    private val db = SponsrDatabase.getInstance(application)
    private val articleDao = db.articleDao()
    private val authorDao = db.authorDao()
    private val bookmarkDao = db.bookmarkDao()
    private val progressDao = db.readingProgressDao()
    private val workManager = WorkManager.getInstance(application)
    private val userPrefs = UserPrefs(application)

    val autoDownloads: StateFlow<Boolean> =
        userPrefs.autoDownloads.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val navHints: StateFlow<Boolean> =
        userPrefs.navHints.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val language: StateFlow<String> =
        userPrefs.language.stateIn(viewModelScope, SharingStarted.Eagerly, "ru")
    val displayProfile: StateFlow<String> =
        userPrefs.displayProfile.stateIn(viewModelScope, SharingStarted.Eagerly, "LCD")
    val readerFontPct: StateFlow<Int> =
        userPrefs.readerFontPct.stateIn(viewModelScope, SharingStarted.Eagerly, 100)
    val readerDark: StateFlow<Boolean> =
        userPrefs.readerDark.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setReaderFontPct(p: Int) { viewModelScope.launch { userPrefs.setReaderFontPct(p.coerceIn(70, 200)) } }
    fun setReaderDark(d: Boolean) { viewModelScope.launch { userPrefs.setReaderDark(d) } }

    fun setLanguage(lang: String) {
        viewModelScope.launch { userPrefs.setLanguage(lang) }
    }

    /** Cycle LCD → OLED → Kaleido → LCD and persist. */
    fun cycleDisplayProfile() {
        val order = listOf("LCD", "OLED", "Kaleido")
        val next = order[(order.indexOf(displayProfile.value).coerceAtLeast(0) + 1) % order.size]
        viewModelScope.launch { userPrefs.setDisplayProfile(next) }
    }

    // ---- Articles list UI state, hoisted here so page/sort/filter/search survive
    //      navigating away (Home ⇄ Articles) and list refreshes after a sync ----
    private val _artPage = MutableStateFlow(0)
    val articlesPage: StateFlow<Int> = _artPage.asStateFlow()
    // sort + unread filter are persisted to DataStore: Onyx readers kill the app when it
    // leaves the foreground, and plain StateFlows wouldn't survive that.
    val articlesSortNewest: StateFlow<Boolean> =
        userPrefs.articlesSortNewest.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val articlesUnreadOnly: StateFlow<Boolean> =
        userPrefs.articlesUnreadOnly.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private val _artQuery = MutableStateFlow("")
    val articlesQuery: StateFlow<String> = _artQuery.asStateFlow()

    fun setArticlesPage(page: Int) { _artPage.value = page.coerceAtLeast(0) }
    // filter/sort/search changes reset to the first page
    fun setArticlesSortNewest(v: Boolean) { _artPage.value = 0; viewModelScope.launch { userPrefs.setArticlesSortNewest(v) } }
    fun setArticlesUnreadOnly(v: Boolean) { _artPage.value = 0; viewModelScope.launch { userPrefs.setArticlesUnreadOnly(v) } }
    fun setArticlesQuery(q: String) { _artQuery.value = q; _artPage.value = 0 }

    fun setAutoDownloads(enabled: Boolean) {
        viewModelScope.launch { userPrefs.setAutoDownloads(enabled) }
        reconcileAutoSync(enabled, ExistingPeriodicWorkPolicy.UPDATE)
    }

    fun setNavHints(enabled: Boolean) {
        viewModelScope.launch { userPrefs.setNavHints(enabled) }
    }

    private val _articles = MutableStateFlow<List<Article>>(emptyList())
    val articles: StateFlow<List<Article>> = _articles.asStateFlow()

    private val _authors = MutableStateFlow<List<Author>>(emptyList())
    val authors: StateFlow<List<Author>> = _authors.asStateFlow()

    private val _bookmarks = MutableStateFlow<List<Bookmark>>(emptyList())
    val bookmarks: StateFlow<List<Bookmark>> = _bookmarks.asStateFlow()

    // articleId -> reading progress percent (0..100); absent = never opened.
    private val _readProgress = MutableStateFlow<Map<String, Int>>(emptyMap())
    val readProgress: StateFlow<Map<String, Int>> = _readProgress.asStateFlow()

    // Articles actually opened, most-recently-read first (Home "Recently read").
    private val _recentlyRead = MutableStateFlow<List<Article>>(emptyList())
    val recentlyRead: StateFlow<List<Article>> = _recentlyRead.asStateFlow()

    private val _isLoggedIn = MutableStateFlow(false)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    val syncStatus: StateFlow<String> = workManager
        .getWorkInfosForUniqueWorkFlow(SponsrSyncWorker.WORK_NAME)
        .map { infos -> infos.firstOrNull()?.let { describeSync(it) } ?: "" }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

    /** Outcome of the latest manual sync, for the Sync button's status icon. */
    val syncState: StateFlow<SyncState> = workManager
        .getWorkInfosForUniqueWorkFlow(SponsrSyncWorker.WORK_NAME)
        .map { infos ->
            when (infos.firstOrNull()?.state) {
                null -> SyncState.IDLE
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED, WorkInfo.State.RUNNING -> SyncState.RUNNING
                WorkInfo.State.SUCCEEDED -> SyncState.DONE
                WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> SyncState.FAILED
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SyncState.IDLE)

    private val _dbNotice = MutableStateFlow("")
    val dbNotice: StateFlow<String> = _dbNotice.asStateFlow()

    // Subscribed authors for the sync picker: slug to display name.
    // Sourced from the live session (available right after login, before any sync)
    // unioned with authors already in the DB, so the filter works on a fresh install.
    private val _subscriptions = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val subscriptions: StateFlow<List<Pair<String, String>>> = _subscriptions.asStateFlow()

    init {
        refreshAuthState()
        refreshSubscriptions()
        // Verify the DB survived any crash/force-stop/reboot before the first reads.
        viewModelScope.launch {
            if (!SponsrDatabase.verifyIntegrity(getApplication())) {
                _dbNotice.value =
                    "Local database was reset after corruption — run Sync to re-download articles"
            }
            loadAll()
        }
        // Refresh lists when a sync finishes so new articles show up without restarting
        viewModelScope.launch {
            workManager.getWorkInfosForUniqueWorkFlow(SponsrSyncWorker.WORK_NAME).collect { infos ->
                if (infos.firstOrNull()?.state == WorkInfo.State.SUCCEEDED) loadAll()
            }
        }
        // Reconcile the periodic auto-sync with the current pref on startup.
        // KEEP: don't reschedule (and thereby trigger) the periodic work on every launch.
        viewModelScope.launch {
            reconcileAutoSync(userPrefs.autoDownloads.first(), ExistingPeriodicWorkPolicy.KEEP)
        }
    }

    /** Auth state = presence of the Sponsr SESS cookie; survives app restarts via CookieManager. */
    fun refreshAuthState() {
        _isLoggedIn.value = hasSponsrSession()
    }

    /**
     * Rebuild the sync author picker: live subscribed projects (when logged in)
     * unioned with DB authors, deduped by slug (live title wins), sorted by name.
     * One HTTP request when online; falls back to DB authors otherwise.
     */
    fun refreshSubscriptions() {
        viewModelScope.launch(Dispatchers.IO) {
            val dbAuthors = authorDao.getAll().map { it.slug to it.name }
            val live = if (hasSponsrSession()) {
                try { LiveSync(db).fetchProjectsForPicker().map { it.slug to it.title } }
                catch (e: Exception) { emptyList() }
            } else emptyList()
            // dbAuthors first so a fresher live title overrides for the same slug
            _subscriptions.value = (dbAuthors + live)
                .filter { it.first.isNotBlank() }
                .associate { it.first to it.second }
                .toList()
                .sortedBy { it.second.lowercase() }
        }
    }

    fun startSync(sinceDate: String? = null, authorSlug: String? = null) {
        // Live mode when a Sponsr session is present; otherwise fall back to local packages.
        val mode = if (hasSponsrSession()) SponsrSyncWorker.MODE_LIVE else SponsrSyncWorker.MODE_LOCAL
        val data = Data.Builder().apply {
            putString(SponsrSyncWorker.KEY_MODE, mode)
            sinceDate?.let { putString(SponsrSyncWorker.KEY_SINCE_DATE, it) }
            authorSlug?.let { putString(SponsrSyncWorker.KEY_AUTHOR, it) }
        }.build()
        val request = OneTimeWorkRequestBuilder<SponsrSyncWorker>().setInputData(data).build()
        workManager.enqueueUniqueWork(SponsrSyncWorker.WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    /** Schedule (or cancel) the daily background live sync to match the auto-downloads pref. */
    private fun reconcileAutoSync(enabled: Boolean, policy: ExistingPeriodicWorkPolicy) {
        if (enabled) {
            val data = Data.Builder()
                .putString(SponsrSyncWorker.KEY_MODE, SponsrSyncWorker.MODE_LIVE)
                .build()
            val request = PeriodicWorkRequestBuilder<SponsrSyncWorker>(24, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                // first background run a day later — "sync now" is one tap away;
                // without a delay the first periodic run fires immediately and
                // doubles a manual sync started at app launch
                .setInitialDelay(24, TimeUnit.HOURS)
                .setInputData(data)
                .build()
            workManager.enqueueUniquePeriodicWork(
                SponsrSyncWorker.AUTO_WORK_NAME,
                policy,
                request
            )
        } else {
            workManager.cancelUniqueWork(SponsrSyncWorker.AUTO_WORK_NAME)
        }
    }

    private fun describeSync(info: WorkInfo): String = when (info.state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> "Sync queued…"
        WorkInfo.State.RUNNING -> {
            val imported = info.progress.getInt(SponsrSyncWorker.KEY_PROGRESS_IMPORTED, -1)
            val fetched = info.progress.getInt(SponsrSyncWorker.KEY_PROGRESS_FETCHED, -1)
            if (imported >= 0) "Syncing… $imported new (checked $fetched)" else "Sync running…"
        }
        WorkInfo.State.SUCCEEDED ->
            info.outputData.getString(SponsrSyncWorker.KEY_MESSAGE) ?: "Sync finished"
        WorkInfo.State.FAILED ->
            info.outputData.getString(SponsrSyncWorker.KEY_MESSAGE) ?: "Sync failed"
        WorkInfo.State.CANCELLED -> "Sync cancelled"
    }

    fun loadAll() {
        viewModelScope.launch {
            val local = articleDao.getAllLocal()
            _articles.value = local
            _authors.value = authorDao.getAll()
            _bookmarks.value = bookmarkDao.getAll()
            _readProgress.value = progressDao.getAll().associate { it.articleId to it.progressPercent }
            // Recently read = opened articles, newest-read first (join progress → article)
            val byId = local.associateBy { it.id }
            _recentlyRead.value = progressDao.getRecent(10).mapNotNull { byId[it.articleId] }
        }
    }

    fun loadArticles() {
        viewModelScope.launch {
            _articles.value = articleDao.getAllLocal()
        }
    }

    fun loadAuthors() {
        viewModelScope.launch {
            _authors.value = authorDao.getAll()
        }
    }

    fun loadBookmarks() {
        viewModelScope.launch {
            _bookmarks.value = bookmarkDao.getAll()
        }
    }

    fun getArticle(id: String, callback: (Article?) -> Unit) {
        viewModelScope.launch {
            callback(articleDao.getById(id))
        }
    }

    fun getAuthor(id: String, callback: (Author?) -> Unit) {
        viewModelScope.launch {
            callback(authorDao.getById(id))
        }
    }

    fun getReadingProgress(articleId: String, callback: (ReadingProgress?) -> Unit) {
        viewModelScope.launch {
            callback(progressDao.getByArticle(articleId))
        }
    }

    fun removeArticleLocally(articleId: String) {
        viewModelScope.launch {
            articleDao.markRemovedLocally(articleId)
            loadArticles()
        }
    }

    fun restoreArticleLocally(articleId: String) {
        viewModelScope.launch {
            articleDao.restoreLocally(articleId)
            loadArticles()
        }
    }

    fun removeBookmark(bookmark: Bookmark) {
        viewModelScope.launch {
            bookmarkDao.delete(bookmark)
            loadBookmarks()
        }
    }

    fun saveProgress(articleId: String, fraction: Float, page: Int, total: Int) {
        val percent = if (total > 0) ((page + 1) * 100 / total) else 0
        // keep the in-memory read map current so the list shows the mark on back-nav
        _readProgress.value = _readProgress.value + (articleId to percent)
        // surface the article at the top of "Recently read" right away
        _articles.value.find { it.id == articleId }?.let { art ->
            _recentlyRead.value = (listOf(art) + _recentlyRead.value.filter { it.id != articleId }).take(10)
        }
        viewModelScope.launch {
            progressDao.upsert(ReadingProgress(
                articleId = articleId,
                currentPage = page,
                totalPages = total,
                progressPercent = percent,
                anchorFraction = fraction,
                lastReadAt = nowIso()
            ))
        }
    }

    /** Mark an article unread: drop its reading progress and remove it from recent reads. */
    fun markUnread(articleId: String) {
        _readProgress.value = _readProgress.value - articleId
        _recentlyRead.value = _recentlyRead.value.filter { it.id != articleId }
        viewModelScope.launch { progressDao.deleteForArticle(articleId) }
    }

    fun addBookmark(articleId: String, page: Int, fraction: Float, textPreview: String) {
        viewModelScope.launch {
            bookmarkDao.insert(Bookmark(
                articleId = articleId,
                pageNumber = page,
                text = textPreview,
                createdAt = nowIso(),
                anchorFraction = fraction
            ))
            loadBookmarks()
        }
    }

    /** Save a selected passage as a highlight/quote (shows under Bookmarks → "Цитаты"). */
    fun addQuote(articleId: String, fraction: Float, text: String) {
        val clean = text.trim().replace(Regex("\\s+"), " ").take(500)
        if (clean.isBlank()) return
        viewModelScope.launch {
            bookmarkDao.insert(Bookmark(
                articleId = articleId,
                pageNumber = 0,
                text = clean,
                createdAt = nowIso(),
                type = com.sponsr.reader.data.BookmarkType.HIGHLIGHT,
                anchorFraction = fraction
            ))
            loadBookmarks()
        }
    }

    /**
     * Merge selected quotes into one (in the given order). The result keeps the FIRST
     * quote's article + position; the originals are removed. Caller guarantees same author.
     */
    fun mergeQuotes(ids: List<Long>) {
        if (ids.size < 2) return
        viewModelScope.launch {
            val all = bookmarkDao.getAll()
            val chosen = ids.mapNotNull { id -> all.find { it.id == id } }
            if (chosen.size < 2) return@launch
            val first = chosen.first()
            val mergedText = chosen.joinToString("\n\n") { it.text }.take(2000)
            bookmarkDao.insert(Bookmark(
                articleId = first.articleId,
                pageNumber = 0,
                text = mergedText,
                createdAt = nowIso(),
                type = com.sponsr.reader.data.BookmarkType.HIGHLIGHT,
                anchorFraction = first.anchorFraction
            ))
            chosen.forEach { bookmarkDao.delete(it) }
            loadBookmarks()
        }
    }

    fun deleteBookmarkById(id: Long) {
        viewModelScope.launch {
            bookmarkDao.getAll().find { it.id == id }?.let { bookmarkDao.delete(it) }
            loadBookmarks()
        }
    }

    private fun nowIso(): String =
        java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
            .format(java.util.Date())

    /**
     * Drop every article published before [cutoffDate] EXCEPT the ones carrying a bookmark
     * or a quote — those are the user's own work and outlive a cleanup. Bookmarks and
     * progress of the deleted articles go with them through the FK cascade, so neither
     * table is swept by its own timestamp (that used to delete bookmarks of surviving
     * articles).
     */
    fun cleanupOlderThan(cutoffDate: String) {
        viewModelScope.launch {
            articleDao.deleteOlderThanKeepingMarked(cutoffDate)
            loadAll()
        }
    }
}

/** Sync lifecycle as the UI needs it: spinner while working, tick when it finished. */
enum class SyncState { IDLE, RUNNING, DONE, FAILED }
