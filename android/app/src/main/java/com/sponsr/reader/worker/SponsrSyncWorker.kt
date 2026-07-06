package com.sponsr.reader.worker

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.sponsr.reader.data.Article
import com.sponsr.reader.data.Author
import com.sponsr.reader.data.SponsrDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Imports collector samples from getExternalFilesDir/samples/sponsr_*.
 *
 * Layout produced by python/collect_sponsr_samples.py (all JSON keys are snake_case):
 *   samples/sponsr_YYYYMMDD_HHMMSS/
 *     authors/<slugified-author-name>/latest_article/
 *       article_candidate.json          — author/article names and URLs
 *       latest-article.html             — raw captured page
 *       latest-article.metadata.json    — captured_at timestamp
 *
 * Author directory names are slugified display names and do NOT match URL slugs,
 * so the worker scans directories instead of resolving paths from articles_index.json.
 */
class SponsrSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    private val gson = Gson()
    private val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
    private val dateOnlyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val sinceDate = inputData.getString(KEY_SINCE_DATE)?.let {
                try { dateOnlyFormat.parse(it) } catch (e: Exception) { null }
            }

            val authorFilter = inputData.getString(KEY_AUTHOR)?.ifBlank { null }

            if (inputData.getString(KEY_MODE) == MODE_LIVE) {
                return@withContext runLiveSync(sinceDate, authorFilter)
            }

            val samplesDir = getLatestSamplesDir()
                ?: return@withContext fail("No samples found. Run the collector with --push-only on the PC.")

            val db = SponsrDatabase.getInstance(applicationContext)
            var imported = 0
            var skipped = 0
            var unreadable = 0

            val parsedDir = File(samplesDir, "parsed")
            if (File(parsedDir, "index.json").isFile) {
                // Preferred path: normalized packages from python/parse_articles.py
                for (pkg in parsedDir.listFiles().orEmpty().filter { it.isDirectory }) {
                    when (importParsedPackage(db, pkg, sinceDate, authorFilter)) {
                        ImportResult.IMPORTED -> imported++
                        ImportResult.SKIPPED -> skipped++
                        ImportResult.UNREADABLE -> unreadable++
                    }
                }
                return@withContext finish(samplesDir.name, imported, skipped, unreadable)
            }

            val authorsDir = File(samplesDir, "authors")
            if (!authorsDir.isDirectory) {
                return@withContext fail("No parsed/ or authors/ folder in ${samplesDir.name}")
            }

            // Legacy path: raw captured pages (pre-parser pushes)
            for (authorDir in authorsDir.listFiles().orEmpty().filter { it.isDirectory }) {
                val articleDir = File(authorDir, "latest_article")
                val candidateFile = File(articleDir, "article_candidate.json")
                if (!candidateFile.isFile) continue

                val candidate = try {
                    gson.fromJson(candidateFile.readText(), ArticleCandidateJson::class.java)
                } catch (e: Exception) {
                    Log.w(TAG, "Bad article_candidate.json in ${authorDir.name}", e)
                    unreadable++; continue
                }
                val articleUrl = candidate?.articleUrl
                val authorUrl = candidate?.authorUrl
                if (articleUrl.isNullOrBlank() || authorUrl.isNullOrBlank()) {
                    unreadable++; continue
                }

                val htmlFile = articleDir.listFiles().orEmpty()
                    .filter { it.name.endsWith(".html") }
                    .minByOrNull { if (it.name.startsWith("latest")) 0 else 1 }
                if (htmlFile == null) {
                    unreadable++; continue
                }

                val capturedAt = readCapturedAt(File(articleDir, htmlFile.nameWithoutExtension + ".metadata.json"))
                    ?: Date()
                if (sinceDate != null && capturedAt.before(sinceDate)) {
                    skipped++; continue
                }

                val authorSlug = urlSlug(authorUrl) ?: authorDir.name
                db.authorDao().insertAll(listOf(Author(
                    id = authorSlug,
                    name = candidate.authorName ?: authorSlug,
                    url = authorUrl,
                    slug = authorSlug
                )))

                val html = htmlFile.readText()
                db.articleDao().insert(Article(
                    id = urlSlug(articleUrl) ?: htmlFile.nameWithoutExtension,
                    authorId = authorSlug,
                    title = candidate.articleTitle ?: htmlFile.nameWithoutExtension,
                    sourceUrl = articleUrl,
                    publishedAt = null,
                    capturedAt = dateOnlyFormat.format(capturedAt),
                    contentHtml = html,
                    plainText = Jsoup.parse(html).body()?.text() ?: "",
                    isRemovedLocally = false
                ))
                imported++
            }

            finish(samplesDir.name, imported, skipped, unreadable)
        } catch (e: Exception) {
            Log.e(TAG, "Sync failed", e)
            fail("Sync failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** Live mode: fetch new articles straight from sponsr.ru using the user's own session. */
    private suspend fun runLiveSync(sinceDate: Date?, authorFilter: String?): Result {
        val db = SponsrDatabase.getInstance(applicationContext)
        val result = LiveSync(db).run(sinceDate, authorFilter) { imported, fetched ->
            setProgress(workDataOf(KEY_PROGRESS_IMPORTED to imported, KEY_PROGRESS_FETCHED to fetched))
        }

        if (result.authFailed) {
            return fail("Session expired — please log in again")
        }
        if (result.imported == 0 && result.errors.isNotEmpty()) {
            return fail("Live sync failed: ${result.errors.first()}")
        }
        val message = buildString {
            append("Live sync: ${result.imported} new articles")
            if (result.paywalled > 0) append(" (${result.paywalled} paywalled)")
        }
        Log.i(TAG, "$message; fetched=${result.fetched}, skippedExisting=${result.skippedExisting}, errors=${result.errors.size}")
        return Result.success(workDataOf(KEY_MESSAGE to message, KEY_IMPORTED to result.imported))
    }

    private enum class ImportResult { IMPORTED, SKIPPED, UNREADABLE }

    /** Import one parsed package dir (article.json + content.html [+ assets/]). */
    private suspend fun importParsedPackage(
        db: SponsrDatabase,
        pkg: File,
        sinceDate: Date?,
        authorFilter: String? = null
    ): ImportResult {
        val articleJson = File(pkg, "article.json")
        val contentFile = File(pkg, "content.html")
        if (!articleJson.isFile || !contentFile.isFile) return ImportResult.UNREADABLE

        val rec = try {
            gson.fromJson(articleJson.readText(), ParsedArticleJson::class.java)
        } catch (e: Exception) {
            Log.w(TAG, "Bad article.json in ${pkg.name}", e)
            return ImportResult.UNREADABLE
        }
        val postId = rec?.postId
        val title = rec?.title
        if (postId.isNullOrBlank() || title.isNullOrBlank()) return ImportResult.UNREADABLE

        val published = parseIsoPrefix(rec.publishedAt)
        val captured = parseIsoPrefix(rec.capturedAt) ?: Date()
        if (sinceDate != null && (published ?: captured).before(sinceDate)) return ImportResult.SKIPPED

        val authorSlug = rec.authorSlug?.ifBlank { null } ?: "unknown"
        if (authorFilter != null && authorSlug != authorFilter) return ImportResult.SKIPPED

        // Author + article land atomically: a process kill mid-import leaves no partial pair
        db.withTransaction {
            db.authorDao().insertAll(listOf(Author(
                id = authorSlug,
                name = rec.authorName ?: authorSlug,
                url = rec.authorUrl ?: "",
                slug = authorSlug
            )))
            db.articleDao().insert(Article(
                id = postId,
                authorId = authorSlug,
                title = title,
                sourceUrl = rec.sourceUrl ?: "",
                publishedAt = rec.publishedAt,
                capturedAt = dateOnlyFormat.format(captured),
                contentHtml = contentFile.readText(),
                plainText = rec.plainText ?: "",
                isRemovedLocally = false,
                packageDir = pkg.absolutePath
            ))
        }
        return ImportResult.IMPORTED
    }

    private fun parseIsoPrefix(iso: String?): Date? {
        if (iso.isNullOrBlank()) return null
        return try { isoFormat.parse(iso.take(19)) } catch (e: Exception) { null }
    }

    private fun finish(dirName: String, imported: Int, skipped: Int, unreadable: Int): Result {
        if (imported == 0 && skipped == 0) {
            return fail("Found no readable articles in $dirName ($unreadable unreadable folders)")
        }
        val message = buildString {
            append("Imported $imported articles")
            if (skipped > 0) append(", $skipped older than filter")
            if (unreadable > 0) append(", $unreadable unreadable")
        }
        Log.i(TAG, message)
        return Result.success(workDataOf(KEY_MESSAGE to message, KEY_IMPORTED to imported))
    }

    private fun fail(message: String): Result {
        Log.w(TAG, message)
        return Result.failure(workDataOf(KEY_MESSAGE to message))
    }

    private fun readCapturedAt(metadataFile: File): Date? {
        if (!metadataFile.isFile) return null
        return try {
            val meta = gson.fromJson(metadataFile.readText(), CapturedPageJson::class.java)
            // captured_at is ISO with micros+offset; SimpleDateFormat needs the seconds prefix only
            meta?.capturedAt?.take(19)?.let { isoFormat.parse(it) }
        } catch (e: Exception) {
            null
        }
    }

    /** Last non-empty path segment of a URL, e.g. https://sponsr.ru/geonrgru/ -> geonrgru */
    private fun urlSlug(url: String): String? =
        url.trimEnd('/').substringAfterLast("/").take(120).ifBlank { null }

    private fun getLatestSamplesDir(): File? {
        val baseDir = File(applicationContext.getExternalFilesDir(null), "samples")
        if (!baseDir.exists()) return null
        return baseDir.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("sponsr_") }
            ?.maxByOrNull { it.name }
    }

    companion object {
        const val TAG = "SponsrSync"
        const val WORK_NAME = "sponsr_sync"
        const val AUTO_WORK_NAME = "sponsr_auto_sync"
        const val KEY_SINCE_DATE = "since_date"
        const val KEY_AUTHOR = "author_slug"
        const val KEY_MESSAGE = "message"
        const val KEY_IMPORTED = "imported"
        const val KEY_PROGRESS_IMPORTED = "progress_imported"
        const val KEY_PROGRESS_FETCHED = "progress_fetched"
        const val KEY_MODE = "mode"
        const val MODE_LIVE = "live"
        const val MODE_LOCAL = "local"
    }
}

data class ParsedArticleJson(
    @SerializedName("post_id") val postId: String?,
    @SerializedName("title") val title: String?,
    @SerializedName("published_at") val publishedAt: String?,
    @SerializedName("captured_at") val capturedAt: String?,
    @SerializedName("source_url") val sourceUrl: String?,
    @SerializedName("author_name") val authorName: String?,
    @SerializedName("author_url") val authorUrl: String?,
    @SerializedName("author_slug") val authorSlug: String?,
    @SerializedName("content_type") val contentType: String?,
    @SerializedName("available") val available: Boolean?,
    @SerializedName("cover_image") val coverImage: String?,
    @SerializedName("plain_text") val plainText: String?
)

data class ArticleCandidateJson(
    @SerializedName("author_name") val authorName: String?,
    @SerializedName("author_url") val authorUrl: String?,
    @SerializedName("article_title") val articleTitle: String?,
    @SerializedName("article_url") val articleUrl: String?,
    @SerializedName("evidence") val evidence: String?
)

data class CapturedPageJson(
    @SerializedName("captured_at") val capturedAt: String?
)
