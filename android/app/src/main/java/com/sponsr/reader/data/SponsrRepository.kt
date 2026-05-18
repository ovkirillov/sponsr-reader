package com.sponsr.reader.data

import android.content.Context

class SponsrRepository(private val context: Context) {
    private val db = SponsrDatabase.getInstance(context)
    private val authorDao = db.authorDao()
    private val articleDao = db.articleDao()
    private val bookmarkDao = db.bookmarkDao()
    private val progressDao = db.readingProgressDao()

    suspend fun getAuthors() = authorDao.getAll()

    suspend fun getLocalArticles() = articleDao.getAllLocal()

    suspend fun getArticle(id: String) = articleDao.getById(id)

    suspend fun getArticlesByAuthor(authorId: String) = articleDao.getByAuthor(authorId)

    suspend fun getBookmarks() = bookmarkDao.getAll()

    suspend fun getBookmarksByArticle(articleId: String) = bookmarkDao.getByArticle(articleId)

    suspend fun addBookmark(bookmark: Bookmark) = bookmarkDao.insert(bookmark)

    suspend fun removeBookmark(bookmark: Bookmark) = bookmarkDao.delete(bookmark)

    suspend fun removeArticleLocally(articleId: String) = articleDao.markRemovedLocally(articleId)

    suspend fun getReadingProgress(articleId: String) = progressDao.getByArticle(articleId)

    suspend fun saveReadingProgress(progress: ReadingProgress) = progressDao.upsert(progress)

    suspend fun countLocalArticles() = articleDao.countLocal()

    suspend fun cleanupOlderThan(cutoffDate: String) {
        articleDao.deleteOlderThan(cutoffDate)
        bookmarkDao.deleteOlderThan(cutoffDate)
        progressDao.deleteOlderThan(cutoffDate)
    }
}
