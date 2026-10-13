package com.sponsr.reader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.sponsr.reader.ui.articles.ArticleListItem
import com.sponsr.reader.ui.articles.ArticlesScreen
import com.sponsr.reader.ui.bookmarks.BookmarkItem
import com.sponsr.reader.ui.bookmarks.BookmarksScreen
import com.sponsr.reader.ui.help.HelpScreen
import com.sponsr.reader.ui.home.HomeScreen
import com.sponsr.reader.ui.login.LoginScreen
import com.sponsr.reader.ui.reader.ReaderScreen
import com.sponsr.reader.ui.settings.SettingsScreen
import com.sponsr.reader.ui.theme.SponsrReaderTheme
import com.sponsr.reader.viewmodel.SponsrViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SponsrReaderTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppNavigation()
                }
            }
        }
    }

    @Composable
    private fun AppNavigation() {
        val navController = rememberNavController()
        val vm: SponsrViewModel = viewModel()

        val articles by vm.articles.collectAsState()
        val authors by vm.authors.collectAsState()
        val bookmarks by vm.bookmarks.collectAsState()
        val isLoggedIn by vm.isLoggedIn.collectAsState()
        val syncStatus by vm.syncStatus.collectAsState()
        val syncState by vm.syncState.collectAsState()
        val autoDownloads by vm.autoDownloads.collectAsState()
        val navHints by vm.navHints.collectAsState()
        val dbNotice by vm.dbNotice.collectAsState()
        val subscriptions by vm.subscriptions.collectAsState()
        val readProgress by vm.readProgress.collectAsState()
        val recentlyRead by vm.recentlyRead.collectAsState()
        val displayProfile by vm.displayProfile.collectAsState()
        val readerFontPct by vm.readerFontPct.collectAsState()
        val readerDark by vm.readerDark.collectAsState()
        val artPage by vm.articlesPage.collectAsState()
        val artSortNewest by vm.articlesSortNewest.collectAsState()
        val artUnread by vm.articlesUnreadOnly.collectAsState()
        val artQuery by vm.articlesQuery.collectAsState()
        val language by vm.language.collectAsState()
        val s = if (language == "en") com.sponsr.reader.ui.enStrings else com.sponsr.reader.ui.ruStrings

        androidx.compose.runtime.CompositionLocalProvider(com.sponsr.reader.ui.LocalStrings provides s) {
        NavHost(navController = navController, startDestination = "home") {

            composable("home") {
                val recentItems = recentlyRead.map { art ->
                    val author = authors.find { it.id == art.authorId }
                    com.sponsr.reader.ui.home.RecentItem(
                        id = art.id,
                        title = art.title,
                        author = author?.name ?: "?",
                        date = (art.publishedAt ?: art.capturedAt).take(10)
                    )
                }
                HomeScreen(
                    storedArticles = articles.size,
                    bookmarksCount = bookmarks.size,
                    newArticles = articles.size,
                    newAuthors = authors.size,
                    recentlyRead = recentItems,
                    syncStatus = listOf(dbNotice, syncStatus).filter { it.isNotEmpty() }.joinToString("\n"),
                    syncState = syncState,
                    isLoggedIn = isLoggedIn,
                    onArticleClick = { navController.navigate("reader/$it") },
                    onArticlesClick = { navController.navigate("articles") },
                    onBookmarksClick = { navController.navigate("bookmarks") },
                    onSettingsClick = { navController.navigate("settings") },
                    onSyncClick = { vm.startSync() }
                )
            }

            composable("articles") {
                val items = articles.map { art ->
                    val author = authors.find { it.id == art.authorId }
                    val pct = readProgress[art.id]
                    ArticleListItem(
                        id = art.id,
                        title = art.title,
                        author = author?.name ?: "?",
                        date = (art.publishedAt ?: art.capturedAt).take(10),
                        isLocal = !art.isRemovedLocally,
                        readLabel = when {
                            pct == null -> null
                            pct >= 90 -> "read"
                            else -> "reading"
                        }
                    )
                }
                ArticlesScreen(
                    articles = items,
                    page = artPage,
                    onPageChange = { vm.setArticlesPage(it) },
                    sortNewest = artSortNewest,
                    onSortChange = { vm.setArticlesSortNewest(it) },
                    unreadOnly = artUnread,
                    onUnreadChange = { vm.setArticlesUnreadOnly(it) },
                    query = artQuery,
                    onQueryChange = { vm.setArticlesQuery(it) },
                    onArticleClick = { navController.navigate("reader/$it") },
                    onArticleLongClick = { artId -> vm.removeArticleLocally(artId) },
                    onRestoreArticle = { artId -> vm.restoreArticleLocally(artId) },
                    onBackClick = { navController.popBackStack() }
                )
            }

            composable("bookmarks") {
                val items = bookmarks.map { bm ->
                    val article = articles.find { it.id == bm.articleId }
                    BookmarkItem(
                        id = bm.id,
                        text = bm.text,
                        articleId = bm.articleId,
                        articleTitle = article?.title ?: bm.articleId,
                        author = article?.let { a -> authors.find { it.id == a.authorId }?.name } ?: "",
                        authorId = article?.authorId ?: "",
                        sourceUrl = article?.sourceUrl ?: "",
                        anchorFraction = bm.anchorFraction,
                        pageNumber = bm.pageNumber + 1,
                        type = bm.type
                    )
                }
                BookmarksScreen(
                    bookmarks = items,
                    onDeleteBookmark = { id -> vm.deleteBookmarkById(id) },
                    onQuoteClick = { articleId, frac -> navController.navigate("reader/$articleId?anchor=$frac") },
                    onMergeQuotes = { ids -> vm.mergeQuotes(ids) },
                    onBackClick = { navController.popBackStack() }
                )
            }

            composable("settings") {
                // Refresh the subscription list each time Settings opens (1 request when online)
                LaunchedEffect(Unit) { vm.refreshSubscriptions() }
                SettingsScreen(
                    onBackClick = { navController.popBackStack() },
                    onCleanup = { cutoffDate -> vm.cleanupOlderThan(cutoffDate) },
                    onSyncSince = { sinceDate, authorSlug -> vm.startSync(sinceDate, authorSlug) },
                    onLoginClick = { navController.navigate("login") },
                    isLoggedIn = isLoggedIn,
                    syncStatus = syncStatus,
                    authors = subscriptions,
                    autoDownloads = autoDownloads,
                    onAutoDownloadsChange = { vm.setAutoDownloads(it) },
                    navHints = navHints,
                    onNavHintsChange = { vm.setNavHints(it) },
                    language = language,
                    onLanguageChange = { vm.setLanguage(it) },
                    displayProfile = displayProfile,
                    onProfileClick = { vm.cycleDisplayProfile() },
                    onHelpClick = { navController.navigate("help") }
                )
            }

            composable("help") {
                HelpScreen(onBackClick = { navController.popBackStack() })
            }

            composable("login") {
                LoginScreen(
                    onClose = {
                        vm.refreshAuthState()
                        navController.popBackStack()
                    }
                )
            }

            composable(
                route = "reader/{articleId}?anchor={anchor}",
                arguments = listOf(
                    navArgument("articleId") { type = NavType.StringType },
                    navArgument("anchor") { type = NavType.StringType; defaultValue = "" }
                )
            ) { backStackEntry ->
                val articleId = backStackEntry.arguments?.getString("articleId") ?: ""
                val anchorArg = backStackEntry.arguments?.getString("anchor")?.toFloatOrNull()
                var article by remember { mutableStateOf<com.sponsr.reader.data.Article?>(null) }
                var author by remember { mutableStateOf<com.sponsr.reader.data.Author?>(null) }
                var progress by remember { mutableStateOf<com.sponsr.reader.data.ReadingProgress?>(null) }
                var loaded by remember { mutableStateOf(false) }
                LaunchedEffect(articleId) {
                    vm.getArticle(articleId) { art ->
                        if (art == null) { loaded = true; return@getArticle }
                        vm.getAuthor(art.authorId) { author = it }
                        // progress must be known before the reader composes so it can restore the page
                        vm.getReadingProgress(art.id) { p ->
                            progress = p
                            article = art
                            loaded = true
                        }
                    }
                }
                val art = article
                if (!loaded || art == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                        if (loaded) Text(s.articleNotFound) else CircularProgressIndicator()
                    }
                } else {
                    ReaderScreen(
                        articleTitle = art.title,
                        articleAuthor = author?.name ?: "",
                        articleHtml = art.contentHtml,
                        publishedDate = art.publishedAt ?: art.capturedAt,
                        packageDir = art.packageDir,
                        initialFraction = anchorArg ?: (progress?.anchorFraction ?: 0f),
                        showHints = navHints,
                        initialFontPct = readerFontPct,
                        initialDark = readerDark,
                        onBackClick = { navController.popBackStack() },
                        onCloseUnread = { vm.markUnread(art.id); navController.popBackStack() },
                        onProgressChange = { frac, page, total -> vm.saveProgress(art.id, frac, page, total) },
                        onAddBookmark = { page, frac ->
                            vm.addBookmark(art.id, page, frac, "${art.title} — page ${page + 1}")
                        },
                        onAddQuote = { frac, text -> vm.addQuote(art.id, frac, text) },
                        onFontChange = { vm.setReaderFontPct(it) },
                        onThemeChange = { vm.setReaderDark(it) }
                    )
                }
            }
        }
        }
    }
}
