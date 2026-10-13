package com.sponsr.reader.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert

@Dao
interface ArticleDao {
    // Upsert, not REPLACE: REPLACE deletes the row and FK CASCADE wipes bookmarks/progress,
    // breaking the "bookmarks survive re-download" rule
    @Upsert
    suspend fun insertAll(articles: List<Article>)

    @Upsert
    suspend fun insert(article: Article)

    @Update
    suspend fun update(article: Article)

    @Query("SELECT * FROM articles WHERE isRemovedLocally = 0 ORDER BY capturedAt DESC")
    suspend fun getAllLocal(): List<Article>

    @Query("SELECT * FROM articles WHERE id = :id")
    suspend fun getById(id: String): Article?

    @Query("SELECT id FROM articles")
    suspend fun getAllIds(): List<String>

    @Query("SELECT * FROM articles WHERE authorId = :authorId AND isRemovedLocally = 0 ORDER BY capturedAt DESC")
    suspend fun getByAuthor(authorId: String): List<Article>

    @Query("UPDATE articles SET isRemovedLocally = 1 WHERE id = :id")
    suspend fun markRemovedLocally(id: String)

    @Query("UPDATE articles SET isRemovedLocally = 0 WHERE id = :id")
    suspend fun restoreLocally(id: String)

    @Query("DELETE FROM articles WHERE capturedAt < :cutoffDate")
    suspend fun deleteOlderThan(cutoffDate: String)

    /**
     * Cleanup delete. The cutoff is compared against the article's OWN date (the one the
     * list shows) rather than capturedAt, so a freshly synced back-catalogue is still old.
     * Articles referenced by a bookmark or a quote are never touched.
     */
    @Query(
        """DELETE FROM articles
           WHERE substr(COALESCE(publishedAt, capturedAt), 1, 10) < :cutoffDate
             AND id NOT IN (SELECT articleId FROM bookmarks)"""
    )
    suspend fun deleteOlderThanKeepingMarked(cutoffDate: String)

    @Query("SELECT COUNT(*) FROM articles WHERE isRemovedLocally = 0")
    suspend fun countLocal(): Int
}
