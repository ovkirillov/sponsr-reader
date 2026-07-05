package com.sponsr.reader.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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

        // v1 -> v2 added Article.packageDir (nullable TEXT)
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE articles ADD COLUMN packageDir TEXT")
            }
        }

        fun getInstance(context: Context): SponsrDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SponsrDatabase::class.java,
                    "sponsr_reader.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
