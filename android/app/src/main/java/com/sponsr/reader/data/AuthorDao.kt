package com.sponsr.reader.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface AuthorDao {
    // Upsert, not REPLACE: REPLACE deletes the row and FK CASCADE wipes the author's articles
    @Upsert
    suspend fun insertAll(authors: List<Author>)

    @Query("SELECT * FROM authors ORDER BY name ASC")
    suspend fun getAll(): List<Author>

    @Query("SELECT * FROM authors WHERE id = :id")
    suspend fun getById(id: String): Author?
}
