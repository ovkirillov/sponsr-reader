package com.sponsr.reader.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.sponsr.reader.data.Article
import com.sponsr.reader.data.Author
import com.sponsr.reader.data.Bookmark
import com.sponsr.reader.data.ReadingProgress
import com.sponsr.reader.data.SponsrDatabase
import com.sponsr.reader.data.UserPrefs
import com.sponsr.reader.ui.login.hasSponsrSession
import com.sponsr.reader.worker.SponsrSyncWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    fun setAutoDownloads(enabled: Boolean) {
        viewModelScope.launch { userPrefs.setAutoDownloads(enabled) }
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

    private val _isLoggedIn = MutableStateFlow(false)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    val syncStatus: StateFlow<String> = workManager
        .getWorkInfosForUniqueWorkFlow(SponsrSyncWorker.WORK_NAME)
        .map { infos -> infos.firstOrNull()?.let { describeSync(it) } ?: "" }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

    init {
        refreshAuthState()
        // Refresh lists when a sync finishes so new articles show up without restarting
        viewModelScope.launch {
            workManager.getWorkInfosForUniqueWorkFlow(SponsrSyncWorker.WORK_NAME).collect { infos ->
                if (infos.firstOrNull()?.state == WorkInfo.State.SUCCEEDED) loadAll()
            }
        }
    }

    /** Auth state = presence of the Sponsr SESS cookie; survives app restarts via CookieManager. */
    fun refreshAuthState() {
        _isLoggedIn.value = hasSponsrSession()
    }

    fun startSync(sinceDate: String? = null) {
        val data = Data.Builder().apply {
            sinceDate?.let { putString(SponsrSyncWorker.KEY_SINCE_DATE, it) }
        }.build()
        val request = OneTimeWorkRequestBuilder<SponsrSyncWorker>().setInputData(data).build()
        workManager.enqueueUniqueWork(SponsrSyncWorker.WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    private fun describeSync(info: WorkInfo): String = when (info.state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> "Sync queued…"
        WorkInfo.State.RUNNING -> "Sync running…"
        WorkInfo.State.SUCCEEDED ->
            info.outputData.getString(SponsrSyncWorker.KEY_MESSAGE) ?: "Sync finished"
        WorkInfo.State.FAILED ->
            info.outputData.getString(SponsrSyncWorker.KEY_MESSAGE) ?: "Sync failed"
        WorkInfo.State.CANCELLED -> "Sync cancelled"
    }

    fun loadAll() {
        viewModelScope.launch {
            _articles.value = articleDao.getAllLocal()
            _authors.value = authorDao.getAll()
            _bookmarks.value = bookmarkDao.getAll()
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

    fun saveProgress(articleId: String, page: Int, total: Int) {
        viewModelScope.launch {
            progressDao.upsert(ReadingProgress(
                articleId = articleId,
                currentPage = page,
                totalPages = total,
                progressPercent = if (total > 0) ((page + 1) * 100 / total) else 0,
                lastReadAt = nowIso()
            ))
        }
    }

    fun addBookmark(articleId: String, page: Int, textPreview: String) {
        viewModelScope.launch {
            bookmarkDao.insert(Bookmark(
                articleId = articleId,
                pageNumber = page,
                text = textPreview,
                createdAt = nowIso()
            ))
            loadBookmarks()
        }
    }

    private fun nowIso(): String =
        java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
            .format(java.util.Date())

    fun cleanupOlderThan(cutoffDate: String) {
        viewModelScope.launch {
            articleDao.deleteOlderThan(cutoffDate)
            bookmarkDao.deleteOlderThan(cutoffDate)
            progressDao.deleteOlderThan(cutoffDate)
            loadAll()
        }
    }
}
