package com.sponsr.reader.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface AuthorDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(authors: List<Author>)

    @Query("SELECT * FROM authors ORDER BY name ASC")
    suspend fun getAll(): List<Author>

    @Query("SELECT * FROM authors WHERE id = :id")
    suspend fun getById(id: String): Author?
}
