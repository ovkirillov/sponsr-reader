package com.sponsr.reader.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "articles",
    foreignKeys = [ForeignKey(
        entity = Author::class,
        parentColumns = ["id"],
        childColumns = ["authorId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("authorId")]
)
data class Article(
    @PrimaryKey val id: String,
    val authorId: String,
    val title: String,
    val sourceUrl: String,
    val publishedAt: String?,
    val capturedAt: String,
    val contentHtml: String,
    val plainText: String,
    val isRemovedLocally: Boolean = false,
    /** Absolute path of the imported parsed package dir; base for relative assets/ image srcs. */
    val packageDir: String? = null
)
