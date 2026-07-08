package com.sponsr.reader.data

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Database(
    entities = [Author::class, Article::class, Bookmark::class, ReadingProgress::class],
    version = 3,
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

        // v2 -> v3 added text-anchored positions (font-size independent)
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reading_progress ADD COLUMN anchorFraction REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE bookmarks ADD COLUMN anchorFraction REAL NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): SponsrDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SponsrDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        private const val DB_NAME = "sponsr_reader.db"
        private const val TAG = "SponsrDb"

        /**
         * PRAGMA quick_check against torn writes after a crash, force-stop or reboot.
         *
         * SQLite's journal normally rolls back interrupted transactions on open, so this
         * almost always passes; when the file is genuinely corrupted the database is
         * deleted and recreated empty — articles are re-syncable, which beats Android's
         * default behavior of silently dropping the DB with no user-visible signal.
         *
         * @return true when the database is healthy; false when it had to be reset.
         */
        suspend fun verifyIntegrity(context: Context): Boolean = withContext(Dispatchers.IO) {
            val healthy = try {
                getInstance(context).openHelper.readableDatabase
                    .query("PRAGMA quick_check").use { c ->
                        c.moveToFirst() && c.getString(0).equals("ok", ignoreCase = true)
                    }
            } catch (e: Exception) {
                Log.e(TAG, "Integrity check failed to run", e)
                false
            }
            if (!healthy) {
                Log.e(TAG, "Database corrupt — recreating (content is re-syncable)")
                synchronized(this@Companion) {
                    try { INSTANCE?.close() } catch (e: Exception) { /* already broken */ }
                    INSTANCE = null
                }
                context.applicationContext.deleteDatabase(DB_NAME)
            }
            healthy
        }
    }
}
