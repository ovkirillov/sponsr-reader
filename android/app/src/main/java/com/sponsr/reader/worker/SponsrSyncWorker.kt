package com.sponsr.reader.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.sponsr.reader.data.Article
import com.sponsr.reader.data.Author
import com.sponsr.reader.data.SponsrRepository
import com.sponsr.reader.data.SponsrDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

class SponsrSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    private val repository = SponsrRepository(context)
    private val gson = Gson()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
    private val dateOnlyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val sinceDateStr = inputData.getString(KEY_SINCE_DATE)
            val sinceDate = sinceDateStr?.let {
                try { dateOnlyFormat.parse(it) } catch (e: Exception) { null }
            }
            if (sinceDate != null) {
                Log.i(TAG, "Sync since: ${dateOnlyFormat.format(sinceDate)}")
            }

            val samplesDir = getLatestSamplesDir()
            if (samplesDir == null) {
                Log.w(TAG, "No samples directory found")
                return@withContext Result.success()
            }

            val subscriptionsFile = File(samplesDir, "subscriptions.json")
            val articlesIndexFile = File(samplesDir, "articles_index.json")

            if (!subscriptionsFile.exists() || !articlesIndexFile.exists()) {
                Log.w(TAG, "Missing subscriptions.json or articles_index.json")
                return@withContext Result.success()
            }

            val subscriptionsJson = subscriptionsFile.readText()
            val articlesIndexJson = articlesIndexFile.readText()

            val subscriptions: List<SubscriptionJson> = gson.fromJson(
                subscriptionsJson,
                object : TypeToken<List<SubscriptionJson>>() {}.type
            )
            val articlesIndex: List<ArticleIndexJson> = gson.fromJson(
                articlesIndexJson,
                object : TypeToken<List<ArticleIndexJson>>() {}.type
            )

            val authorMap = mutableMapOf<String, Author>()
            for (sub in subscriptions) {
                val slug = sub.authorUrl
                    .trimEnd('/')
                    .substringAfterLast("/")
                    .take(80)
                val author = Author(
                    id = slug,
                    name = sub.authorName,
                    url = sub.authorUrl,
                    slug = slug
                )
                authorMap[slug] = author
            }
            SponsrDatabase.getInstance(applicationContext).authorDao()
                .insertAll(authorMap.values.toList())

            var imported = 0
            var skipped = 0
            for (idx in articlesIndex) {
                val slug = idx.authorUrl
                    .trimEnd('/')
                    .substringAfterLast("/")
                    .take(80)
                val authorDir = File(samplesDir, "authors/$slug/latest_article")

                val htmlFile = File(authorDir, "latest_article.html")
                val metadataFile = File(authorDir, "latest_article.metadata.json")

                if (!htmlFile.exists()) continue

                val html = htmlFile.readText()
                val doc = Jsoup.parse(html)
                val plainText = doc.body()?.text() ?: ""

                var articleDate: java.util.Date? = null
                if (metadataFile.exists()) {
                    try {
                        val meta = gson.fromJson(metadataFile.readText(), Map::class.java)
                        val captured = meta["captured_at"] as? String
                        if (captured != null) {
                            articleDate = dateFormat.parse(captured)
                        }
                    } catch (_: Exception) {}
                }
                if (articleDate == null) {
                    articleDate = java.util.Date()
                }

                if (sinceDate != null && articleDate.before(sinceDate)) {
                    skipped++
                    continue
                }

                val article = Article(
                    id = idx.articleUrl.trimEnd('/').substringAfterLast("/"),
                    authorId = slug,
                    title = idx.articleTitle,
                    sourceUrl = idx.articleUrl,
                    publishedAt = null,
                    capturedAt = dateOnlyFormat.format(articleDate),
                    contentHtml = html,
                    plainText = plainText,
                    isRemovedLocally = false
                )

                SponsrDatabase.getInstance(applicationContext).articleDao().insert(article)
                imported++
            }

            Log.i(TAG, "Imported $imported articles (skipped $skipped) from samples")
            Result.success()

        } catch (e: Exception) {
            Log.e(TAG, "Sync failed", e)
            Result.retry()
        }
    }

    companion object {
        const val TAG = "SponsrSync"
        const val WORK_NAME = "sponsr_sync"
        const val KEY_SINCE_DATE = "since_date"
    }

    private fun getLatestSamplesDir(): File? {
        val baseDir = File(applicationContext.getExternalFilesDir(null), "samples")
        if (!baseDir.exists()) return null
        return baseDir.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("sponsr_") }
            ?.maxByOrNull { it.name }
    }

}

data class SubscriptionJson(
    val authorName: String,
    val authorUrl: String,
    val evidence: String
)

data class ArticleIndexJson(
    val authorName: String,
    val authorUrl: String,
    val articleTitle: String,
    val articleUrl: String,
    val evidence: String
)
