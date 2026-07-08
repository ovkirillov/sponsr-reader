package com.sponsr.reader.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "bookmarks",
    foreignKeys = [ForeignKey(
        entity = Article::class,
        parentColumns = ["id"],
        childColumns = ["articleId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("articleId")]
)
data class Bookmark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val articleId: String,
    val pageNumber: Int,
    val text: String,
    val note: String? = null,
    val createdAt: String,
    val type: BookmarkType = BookmarkType.BOOKMARK,
    /** For quotes: position in the article as a 0..1 fraction (tap opens there). */
    val anchorFraction: Float = 0f
)

enum class BookmarkType { BOOKMARK, HIGHLIGHT, NOTE }
