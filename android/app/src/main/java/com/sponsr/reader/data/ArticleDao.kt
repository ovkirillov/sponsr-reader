package com.sponsr.reader.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface ArticleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(articles: List<Article>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(article: Article)

    @Update
    suspend fun update(article: Article)

    @Query("SELECT * FROM articles WHERE isRemovedLocally = 0 ORDER BY capturedAt DESC")
    suspend fun getAllLocal(): List<Article>

    @Query("SELECT * FROM articles WHERE id = :id")
    suspend fun getById(id: String): Article?

    @Query("SELECT * FROM articles WHERE authorId = :authorId AND isRemovedLocally = 0 ORDER BY capturedAt DESC")
    suspend fun getByAuthor(authorId: String): List<Article>

    @Query("UPDATE articles SET isRemovedLocally = 1 WHERE id = :id")
    suspend fun markRemovedLocally(id: String)

    @Query("DELETE FROM articles WHERE capturedAt < :cutoffDate")
    suspend fun deleteOlderThan(cutoffDate: String)

    @Query("SELECT COUNT(*) FROM articles WHERE isRemovedLocally = 0")
    suspend fun countLocal(): Int
}
