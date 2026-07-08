package com.sponsr.reader.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "reading_progress",
    foreignKeys = [ForeignKey(
        entity = Article::class,
        parentColumns = ["id"],
        childColumns = ["articleId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("articleId", unique = true)]
)
data class ReadingProgress(
    @PrimaryKey val articleId: String,
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val progressPercent: Int = 0,
    /** Position as a 0..1 fraction of the content, so it survives font-size changes. */
    val anchorFraction: Float = 0f,
    val lastReadAt: String
)
