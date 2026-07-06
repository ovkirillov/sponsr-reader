package com.sponsr.reader.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ReadingProgressDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: ReadingProgress)

    @Query("SELECT * FROM reading_progress WHERE articleId = :articleId")
    suspend fun getByArticle(articleId: String): ReadingProgress?

    @Query("SELECT * FROM reading_progress")
    suspend fun getAll(): List<ReadingProgress>

    @Query("DELETE FROM reading_progress WHERE lastReadAt < :cutoffDate")
    suspend fun deleteOlderThan(cutoffDate: String)
}
