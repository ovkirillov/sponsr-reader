package com.sponsr.reader.worker

import android.util.Log
import android.webkit.CookieManager
import androidx.room.withTransaction
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonSyntaxException
import com.sponsr.reader.data.Article
import com.sponsr.reader.data.Author
import com.sponsr.reader.data.SponsrDatabase
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/**
 * One live sync run against sponsr.ru using the user's own authenticated session.
 *
 * Reads only content the logged-in user is subscribed to; never touches paywalled
 * bodies (available == false posts are counted and skipped). Conservative rate
 * limiting and hard caps keep the crawl gentle on the site.
 *
 * Extraction mirrors python/parse_articles.py extract()/clean_body(): __NEXT_DATA__
 * JSON first (post.text dict/JSON-string handling), og:/JSON-LD meta fallbacks.
 *
 * Verified __NEXT_DATA__ paths (against samples/sponsr_20260518_014255):
 *   - Home subscribed projects: props.pageProps.posts[] -> {project_url, project_title,
 *     project_id}; dedup by project_id. project_url is the slug (e.g. "geonrgru").
 *   - Author post list: props.pageProps.posts.list[] -> {id, date, title, available};
 *     project slug from props.pageProps.project.project_url. Article URL is
 *     https://sponsr.ru/<slug>/<id>/.
 *   - Article: props.pageProps.post {id,title,date,content_type,image}, .project
 *     {project_url,project_title}, .available, post.text {text=full body html}.
 */
class LiveSync(private val db: SponsrDatabase) {

    data class Summary(
        val fetched: Int,
        val imported: Int,
        val skippedExisting: Int,
        val paywalled: Int,
        val errors: List<String>,
        val authFailed: Boolean
    )

    data class ProjectRef(val slug: String, val title: String)

    private val gson = Gson()
    private val dateOnlyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)

    private var maxRequests = MAX_REQUESTS
    private var requestCount = 0
    private var fetched = 0
    private var imported = 0
    private var skippedExisting = 0
    private var paywalled = 0
    private val errors = mutableListOf<String>()
    private var authFailed = false
    private var onProgress: suspend (Int, Int) -> Unit = { _, _ -> }

    /**
     * @param sinceDate optional lower bound on post date; posts before it are skipped.
     * @param authorSlug optional filter: sync only this project (Settings author picker).
     * @param onProgress reports (imported, fetched) after each stored article, for a live counter.
     *
     * Bulk mode (an explicit "Sync all from date", i.e. a date and/or a single author is given)
     * pages through each author's list back to sinceDate with NO per-author article cap — bounded
     * only by the date and a high global request ceiling. Routine "Sync now" (no date) stays gentle.
     */
    suspend fun run(
        sinceDate: Date?,
        authorSlug: String? = null,
        onProgress: suspend (imported: Int, fetched: Int) -> Unit = { _, _ -> }
    ): Summary {
        this.onProgress = onProgress
        val existingIds = db.articleDao().getAllIds().toMutableSet()
        val today = dateOnlyFormat.format(Date())
        val bulk = sinceDate != null || authorSlug != null
        maxRequests = if (bulk) MAX_REQUESTS_BULK else MAX_REQUESTS

        // A single-author run doesn't need the home feed at all — one request less.
        if (authorSlug != null) {
            val known = db.authorDao().getAll().find { it.slug == authorSlug }
            try {
                syncProject(ProjectRef(authorSlug, known?.name ?: authorSlug), existingIds, sinceDate, today, bulk = true)
            } catch (e: AuthException) {
                authFailed = true
            } catch (e: Exception) {
                errors.add("$authorSlug: ${short(e)}")
            }
            return summary()
        }

        val projects = try {
            fetchSubscribedProjects()
        } catch (e: AuthException) {
            authFailed = true
            return summary()
        } catch (e: Exception) {
            errors.add("home: ${short(e)}")
            emptyList()
        }

        // Fall back to authors already known in the DB if the home feed yielded nothing.
        val targets = if (projects.isNotEmpty()) projects else db.authorDao().getAll()
            .map { ProjectRef(it.slug, it.name) }

        for (project in targets) {
            if (authFailed || requestCount >= maxRequests) break
            try {
                syncProject(project, existingIds, sinceDate, today, bulk = bulk)
            } catch (e: AuthException) {
                authFailed = true
                break
            } catch (e: Exception) {
                errors.add("${project.slug}: ${short(e)}")
            }
        }
        return summary()
    }

    private fun summary() = Summary(fetched, imported, skippedExisting, paywalled, errors, authFailed)

    /**
     * One-shot fetch of the subscribed projects for the Settings author picker
     * (single home-feed request). Returns empty on auth failure or any error so
     * the UI can fall back to whatever authors are already in the DB.
     */
    suspend fun fetchProjectsForPicker(): List<ProjectRef> = try {
        fetchSubscribedProjects()
    } catch (e: Exception) {
        Log.w(TAG, "Subscription fetch failed", e)
        emptyList()
    }

    // ------------------------------------------------------------ home / projects

    private suspend fun fetchSubscribedProjects(): List<ProjectRef> {
        val html = httpGet("https://sponsr.ru/")
        val nd = extractNextData(html) ?: return emptyList()
        val posts = pageProps(nd)?.getAsJsonArray("posts") ?: return emptyList()
        val byId = LinkedHashMap<String, ProjectRef>()
        for (el in posts) {
            val o = el.asJsonObject
            val slug = o.optString("project_url") ?: continue
            val pid = o.optString("project_id") ?: slug
            val title = o.optString("project_title") ?: slug
            byId.getOrPut(pid) { ProjectRef(slug, title) }
        }
        return byId.values.toList()
    }

    // ------------------------------------------------------------ per project

    private suspend fun syncProject(
        project: ProjectRef,
        existingIds: MutableSet<String>,
        sinceDate: Date?,
        today: String,
        bulk: Boolean = false
    ) {
        // Bulk = explicit "sync all from date": no per-author cap, page back to the date.
        val perAuthorCap = if (bulk) Int.MAX_VALUE else MAX_NEW_PER_AUTHOR
        val maxPages = if (bulk) MAX_LIST_PAGES else 1
        var importedForAuthor = 0
        var prevFirstId: String? = null

        pages@ for (page in 1..maxPages) {
            if (authFailed || requestCount >= maxRequests || importedForAuthor >= perAuthorCap) break
            val listUrl = if (page == 1) "https://sponsr.ru/${project.slug}/"
                          else "https://sponsr.ru/${project.slug}/?page=$page"
            val nd = extractNextData(httpGet(listUrl)) ?: break
            val pp = pageProps(nd) ?: break
            val slug = pp.getAsJsonObject("project")?.optString("project_url") ?: project.slug
            val list = pp.getAsJsonObject("posts")?.getAsJsonArray("list") ?: break
            if (list.size() == 0) break
            // Stop if the site ignored ?page and handed back the same page again.
            val firstId = list.firstOrNull()?.asJsonObject?.optString("id")
            if (page > 1 && firstId == prevFirstId) break
            prevFirstId = firstId

            for (el in list) {
                if (authFailed || requestCount >= maxRequests || importedForAuthor >= perAuthorCap) break@pages
                val post = el.asJsonObject
                val id = post.optString("id") ?: continue
                val postDate = parseIsoPrefix(post.optString("date"))
                // Lists are newest-first: once older than sinceDate, all remaining are too.
                if (sinceDate != null && postDate != null && postDate.before(sinceDate)) break@pages
                if (id in existingIds) { skippedExisting++; continue }

                val url = "https://sponsr.ru/$slug/$id/"
                val articleHtml = httpGet(url)
                fetched++
                val extracted = extractArticle(articleHtml, url) ?: continue
                if (!extracted.available) { paywalled++; continue }

                store(extracted, today)
                existingIds.add(id)
                imported++
                importedForAuthor++
                onProgress(imported, fetched)
            }
        }
    }

    private suspend fun store(a: Extracted, today: String) = db.withTransaction {
        // Author + article land atomically: a process kill mid-store leaves no partial pair
        val authorSlug = a.authorSlug.ifBlank { "unknown" }
        db.authorDao().insertAll(listOf(Author(
            id = authorSlug,
            name = a.authorName.ifBlank { authorSlug },
            url = a.authorUrl,
            slug = authorSlug
        )))
        // packageDir = null: images stay as absolute media.sponsr.ru URLs and render online.
        // Offline image caching is a later stage.
        db.articleDao().insert(Article(
            id = a.postId,
            authorId = authorSlug,
            title = a.title,
            sourceUrl = a.sourceUrl,
            publishedAt = a.publishedAt,
            capturedAt = today,
            contentHtml = a.contentHtml,
            plainText = a.plainText,
            isRemovedLocally = false,
            packageDir = null
        ))
        Unit
    }

    // ------------------------------------------------------------ extraction

    private data class Extracted(
        val postId: String,
        val title: String,
        val publishedAt: String?,
        val sourceUrl: String,
        val authorName: String,
        val authorUrl: String,
        val authorSlug: String,
        val available: Boolean,
        val contentHtml: String,
        val plainText: String
    )

    private fun extractArticle(html: String, sourceUrl: String): Extracted? {
        val doc = Jsoup.parse(html, sourceUrl)
        val nd = extractNextData(html)
        val pp = nd?.let { pageProps(it) }

        var postId: String? = null
        var title: String? = null
        var publishedAt: String? = null
        var authorName: String? = null
        var authorUrl: String? = null
        var available = true
        var bodyHtml = ""

        if (pp != null) {
            val post = pp.getAsJsonObject("post")
            postId = post?.optString("id")
            title = post?.optString("title")
            publishedAt = post?.optString("date")
            val project = pp.getAsJsonObject("project")
            authorName = project?.optString("project_title")
            authorUrl = project?.optString("project_url")
            available = !(pp.has("available") && !pp.get("available").isJsonNull && !pp.get("available").asBoolean)

            // post.text is {post_id,text,...} (dict) or a JSON string of the same shape;
            // .text holds the COMPLETE body html incl. video embeds (primary source).
            bodyHtml = extractBodyFromPostText(post?.get("text"))
            if (bodyHtml.isBlank()) {
                pp.getAsJsonArray("formatedBreakPost")?.let { chunks ->
                    bodyHtml = chunks.filter { it.isJsonPrimitive }.joinToString("") { it.asString }
                }
            }
        }

        // Meta fallbacks
        if (postId.isNullOrBlank() && metaContent(doc, "og:type") != "article") return null
        if (title.isNullOrBlank()) metaContent(doc, "og:title")?.let { title = it.split(" | ").first().trim() }
        if (publishedAt.isNullOrBlank()) publishedAt = metaContent(doc, "article:published_time")

        if (authorName.isNullOrBlank() || authorUrl.isNullOrBlank()) {
            for (script in doc.select("script[type=application/ld+json]")) {
                val ld = try { gson.fromJson(script.data(), JsonObject::class.java) } catch (e: Exception) { null } ?: continue
                if (ld.optString("@type") == "BlogPosting") {
                    val author = ld.getAsJsonObject("author")
                    if (authorName.isNullOrBlank()) authorName = author?.optString("name")
                    if (authorUrl.isNullOrBlank()) authorUrl = author?.optString("url")
                }
            }
        }

        if (postId.isNullOrBlank()) {
            postId = Regex("""sponsr\.ru/[a-z0-9_-]+/(\d+)""").find(sourceUrl)?.groupValues?.get(1)
        }
        if (postId.isNullOrBlank() || title.isNullOrBlank()) return null

        val resolvedAuthorUrl = when {
            authorUrl.isNullOrBlank() -> ""
            authorUrl!!.startsWith("http") -> authorUrl!!
            else -> "https://sponsr.ru/${authorUrl!!.trim('/')}/"
        }
        val authorSlug = if (resolvedAuthorUrl.isNotBlank()) urlSlug(resolvedAuthorUrl) else ""

        if (!available) {
            return Extracted(postId!!, title!!, publishedAt, sourceUrl,
                authorName ?: "", resolvedAuthorUrl, authorSlug, available = false,
                contentHtml = "", plainText = "")
        }

        var cover = pp?.getAsJsonObject("post")?.optString("image")
        if (cover.isNullOrBlank()) cover = metaContent(doc, "og:image")
        val coverAbs = cover?.let { absolutizeMedia(it) }

        val cleaned = cleanBody(bodyHtml, sourceUrl, coverAbs)
        return Extracted(
            postId = postId!!,
            title = title!!,
            publishedAt = publishedAt,
            sourceUrl = sourceUrl,
            authorName = authorName ?: "",
            authorUrl = resolvedAuthorUrl,
            authorSlug = authorSlug,
            available = true,
            contentHtml = cleaned.body()?.html() ?: "",
            plainText = cleaned.body()?.text() ?: ""
        )
    }

    private fun extractBodyFromPostText(text: com.google.gson.JsonElement?): String {
        if (text == null || text.isJsonNull) return ""
        val obj: JsonObject? = when {
            text.isJsonObject -> text.asJsonObject
            text.isJsonPrimitive && text.asJsonPrimitive.isString -> {
                val s = text.asString
                if (s.isBlank()) null else try {
                    gson.fromJson(s, JsonObject::class.java)
                } catch (e: JsonSyntaxException) { null }
            }
            else -> null
        }
        return obj?.optString("text")?.takeIf { it.isNotBlank() } ?: ""
    }

    private fun absolutizeMedia(src: String): String =
        if (src.startsWith("http://") || src.startsWith("https://") || src.startsWith("data:")) src
        else "https://media.sponsr.ru/" + src.trimStart('/')

    /**
     * Sanitize body html like python clean_body(): strip scripts/handlers, absolutize media.
     * Each video iframe becomes a tappable card — poster thumbnail + "Watch video online" —
     * linking to the article page on sponsr.ru (plays there in the user's session).
     */
    private fun cleanBody(bodyHtml: String, articleUrl: String, coverUrl: String?): org.jsoup.nodes.Document {
        val doc = Jsoup.parseBodyFragment(bodyHtml)
        doc.select("script, style, link, noscript, form, input, button").remove()
        for (iframe in doc.select("iframe")) {
            val link = Element("a").addClass("video-link").attr("href", articleUrl)
            if (!coverUrl.isNullOrBlank()) link.appendChild(Element("img").attr("src", coverUrl).attr("alt", "video"))
            link.appendElement("span").addClass("video-label").text("▶ Watch video online")
            val para = Element("p").addClass("video-wrap")
            para.appendChild(link)
            val wrapper = iframe.parents().firstOrNull { it.tagName() == "div" && it.hasClass("post-video") }
            (wrapper ?: iframe).replaceWith(para)
        }
        for (tag in doc.allElements) {
            for (attr in tag.attributes().map { it.key }) {
                if (attr.startsWith("on") || attr == "contenteditable") tag.removeAttr(attr)
            }
        }
        for (img in doc.select("img[src]")) {
            val src = img.attr("src")
            if (!src.startsWith("http://") && !src.startsWith("https://") && !src.startsWith("data:")) {
                img.attr("src", "https://media.sponsr.ru/" + src.trimStart('/'))
            }
        }
        return doc
    }

    // ------------------------------------------------------------ http

    private class AuthException : Exception()

    private fun httpGet(urlStr: String): String {
        // Rate limit: pause BEFORE every request to stay gentle on the site.
        Thread.sleep(RATE_LIMIT_MS + Random.nextLong(0, RATE_JITTER_MS))
        requestCount++

        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("User-Agent",
            "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36")
        conn.setRequestProperty("Accept", "text/html")
        CookieManager.getInstance().getCookie("https://sponsr.ru")?.let {
            conn.setRequestProperty("Cookie", it)
        }
        try {
            val code = conn.responseCode
            if (code == 401 || code == 403) throw AuthException()
            // A login redirect on the home page means the session is dead.
            val finalUrl = conn.url.toString()
            if (finalUrl.contains("/auth/")) throw AuthException()
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            return stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        } finally {
            conn.disconnect()
        }
    }

    // ------------------------------------------------------------ helpers

    private fun extractNextData(html: String): JsonObject? {
        val m = NEXT_DATA_RE.find(html) ?: return null
        return try { gson.fromJson(m.groupValues[1], JsonObject::class.java) } catch (e: Exception) { null }
    }

    private fun pageProps(nextData: JsonObject): JsonObject? =
        nextData.getAsJsonObject("props")?.getAsJsonObject("pageProps")

    private fun metaContent(doc: org.jsoup.nodes.Document, property: String): String? =
        doc.selectFirst("meta[property=$property]")?.attr("content")?.ifBlank { null }

    private fun parseIsoPrefix(iso: String?): Date? {
        if (iso.isNullOrBlank()) return null
        return try { isoFormat.parse(iso.take(19)) } catch (e: Exception) { null }
    }

    private fun urlSlug(url: String): String =
        url.trimEnd('/').substringAfterLast("/").take(120)

    private fun short(e: Exception): String = e.message ?: e.javaClass.simpleName

    private fun JsonObject.optString(key: String): String? {
        val el = get(key) ?: return null
        return if (el.isJsonNull || !el.isJsonPrimitive) null else el.asString.ifBlank { null }
    }

    companion object {
        const val TAG = "SponsrLiveSync"
        private const val MAX_REQUESTS = 40
        private const val MAX_NEW_PER_AUTHOR = 5
        // Bulk "sync all from date": no article cap; only the date and this high request
        // ceiling bound the crawl (worst case ~1000 * ~1.5s ≈ 25 min, but dedup + the date
        // stop it far sooner in practice).
        private const val MAX_REQUESTS_BULK = 1000
        private const val MAX_LIST_PAGES = 200
        private const val RATE_LIMIT_MS = 1200L
        private const val RATE_JITTER_MS = 600L
        private val NEXT_DATA_RE = Regex(
            """<script id="__NEXT_DATA__" type="application/json"[^>]*>(.*?)</script>""",
            RegexOption.DOT_MATCHES_ALL
        )
    }
}
