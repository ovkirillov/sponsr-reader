package com.sponsr.reader.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sponsr.reader.data.Article
import com.sponsr.reader.data.Author
import com.sponsr.reader.data.Bookmark
import com.sponsr.reader.data.ReadingProgress
import com.sponsr.reader.data.SponsrDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SponsrViewModel(application: Application) : AndroidViewModel(application) {
    private val db = SponsrDatabase.getInstance(application)
    private val articleDao = db.articleDao()
    private val authorDao = db.authorDao()
    private val bookmarkDao = db.bookmarkDao()
    private val progressDao = db.readingProgressDao()

    private val _articles = MutableStateFlow<List<Article>>(emptyList())
    val articles: StateFlow<List<Article>> = _articles.asStateFlow()

    private val _authors = MutableStateFlow<List<Author>>(emptyList())
    val authors: StateFlow<List<Author>> = _authors.asStateFlow()

    private val _bookmarks = MutableStateFlow<List<Bookmark>>(emptyList())
    val bookmarks: StateFlow<List<Bookmark>> = _bookmarks.asStateFlow()

    private val _isLoggedIn = MutableStateFlow(false)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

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

    fun removeBookmark(bookmark: Bookmark) {
        viewModelScope.launch {
            bookmarkDao.delete(bookmark)
            loadBookmarks()
        }
    }

    fun setLoggedIn(value: Boolean) {
        _isLoggedIn.value = value
    }

    fun cleanupOlderThan(cutoffDate: String) {
        viewModelScope.launch {
            articleDao.deleteOlderThan(cutoffDate)
            bookmarkDao.deleteOlderThan(cutoffDate)
            progressDao.deleteOlderThan(cutoffDate)
            loadAll()
        }
    }
}
