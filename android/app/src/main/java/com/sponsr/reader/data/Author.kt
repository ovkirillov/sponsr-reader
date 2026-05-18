package com.sponsr.reader.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "authors")
data class Author(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val slug: String
)
