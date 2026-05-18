package com.sponsr.reader.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface BookmarkDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: Bookmark)

    @Delete
    suspend fun delete(bookmark: Bookmark)

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    suspend fun getAll(): List<Bookmark>

    @Query("SELECT * FROM bookmarks WHERE articleId = :articleId ORDER BY pageNumber ASC")
    suspend fun getByArticle(articleId: String): List<Bookmark>

    @Query("DELETE FROM bookmarks WHERE createdAt < :cutoffDate")
    suspend fun deleteOlderThan(cutoffDate: String)
}
