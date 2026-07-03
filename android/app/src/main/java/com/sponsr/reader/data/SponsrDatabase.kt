package com.sponsr.reader.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [Author::class, Article::class, Bookmark::class, ReadingProgress::class],
    version = 2,
    exportSchema = false
)
abstract class SponsrDatabase : RoomDatabase() {
    abstract fun authorDao(): AuthorDao
    abstract fun articleDao(): ArticleDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun readingProgressDao(): ReadingProgressDao

    companion object {
        @Volatile
        private var INSTANCE: SponsrDatabase? = null

        fun getInstance(context: Context): SponsrDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SponsrDatabase::class.java,
                    "sponsr_reader.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
