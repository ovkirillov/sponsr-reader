package com.sponsr.reader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.sponsr.reader.ui.articles.ArticleListItem
import com.sponsr.reader.ui.articles.ArticlesScreen
import com.sponsr.reader.ui.bookmarks.BookmarkItem
import com.sponsr.reader.ui.bookmarks.BookmarksScreen
import com.sponsr.reader.ui.home.HomeScreen
import com.sponsr.reader.ui.login.LoginScreen
import com.sponsr.reader.ui.reader.ReaderScreen
import com.sponsr.reader.ui.settings.SettingsScreen
import com.sponsr.reader.ui.theme.SponsrReaderTheme
import com.sponsr.reader.viewmodel.SponsrViewModel
import com.sponsr.reader.worker.SponsrSyncWorker
import kotlinx.coroutines.launch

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
        val scope = rememberCoroutineScope()
        val vm: SponsrViewModel = viewModel()

        val articles by vm.articles.collectAsState()
        val authors by vm.authors.collectAsState()
        val bookmarks by vm.bookmarks.collectAsState()
        val isLoggedIn by vm.isLoggedIn.collectAsState()

        LaunchedEffect(Unit) { vm.loadAll() }

        NavHost(navController = navController, startDestination = "home") {

            composable("home") {
                val readItems = articles.take(3).map { art ->
                    val author = authors.find { it.id == art.authorId }
                    art.title to "${author?.name ?: "?"} · local"
                }
                HomeScreen(
                    storedArticles = articles.size,
                    bookmarksCount = bookmarks.size,
                    newArticles = articles.size,
                    newAuthors = authors.size,
                    recentlyRead = readItems,
                    onArticleClick = { navController.navigate("reader/$it") },
                    onArticlesClick = { navController.navigate("articles") },
                    onBookmarksClick = { navController.navigate("bookmarks") },
                    onSettingsClick = { navController.navigate("settings") },
                    onSyncClick = {
                        val work = OneTimeWorkRequestBuilder<SponsrSyncWorker>().build()
                        WorkManager.getInstance(this@MainActivity).enqueue(work)
                    }
                )
            }

            composable("articles") {
                val items = articles.map { art ->
                    val author = authors.find { it.id == art.authorId }
                    ArticleListItem(
                        id = art.id,
                        title = art.title,
                        author = author?.name ?: "?",
                        date = art.capturedAt.take(10),
                        isLocal = !art.isRemovedLocally
                    )
                }
                ArticlesScreen(
                    articles = items,
                    onArticleClick = { navController.navigate("reader/$it") },
                    onArticleLongClick = { artId -> vm.removeArticleLocally(artId) },
                    onBackClick = { navController.popBackStack() }
                )
            }

            composable("bookmarks") {
                val items = bookmarks.map { bm ->
                    BookmarkItem(
                        id = bm.id,
                        textPreview = bm.text.take(60),
                        author = "",
                        articleTitle = bm.articleId,
                        pageNumber = bm.pageNumber,
                        typeLabel = bm.type.name.take(4),
                        statusLabel = if (bm.note != null) "has note" else "kept locally"
                    )
                }
                BookmarksScreen(
                    bookmarks = items,
                    onBookmarkLongClick = { id ->
                        val bm = bookmarks.find { it.id == id }
                        if (bm != null) vm.removeBookmark(bm)
                    },
                    onBackClick = { navController.popBackStack() }
                )
            }

            composable("settings") {
                SettingsScreen(
                    onBackClick = { navController.popBackStack() },
                    onCleanup = { cutoffDate -> vm.cleanupOlderThan(cutoffDate) },
                    onSyncSince = { sinceDate ->
                        val inputData = Data.Builder()
                            .putString(SponsrSyncWorker.KEY_SINCE_DATE, sinceDate).build()
                        val work = OneTimeWorkRequestBuilder<SponsrSyncWorker>()
                            .setInputData(inputData).build()
                        WorkManager.getInstance(this@MainActivity).enqueue(work)
                    },
                    onLoginClick = { navController.navigate("login") },
                    isLoggedIn = isLoggedIn
                )
            }

            composable("login") {
                LoginScreen(
                    onBackClick = { navController.popBackStack() },
                    onLoginSuccess = {
                        vm.setLoggedIn(true)
                        navController.popBackStack()
                    }
                )
            }

            composable(
                route = "reader/{articleId}",
                arguments = listOf(navArgument("articleId") { type = NavType.StringType })
            ) { backStackEntry ->
                val articleId = backStackEntry.arguments?.getString("articleId") ?: ""
                var article by remember { mutableStateOf<com.sponsr.reader.data.Article?>(null) }
                var author by remember { mutableStateOf<com.sponsr.reader.data.Author?>(null) }
                var progress by remember { mutableStateOf<com.sponsr.reader.data.ReadingProgress?>(null) }
                LaunchedEffect(articleId) {
                    vm.getArticle(articleId) { article = it }
                    article?.let { vm.getAuthor(it.authorId) { author = it } }
                    article?.let { vm.getReadingProgress(it.id) { progress = it } }
                }
                ReaderScreen(
                    articleTitle = article?.title ?: "Loading...",
                    articleAuthor = author?.name ?: "",
                    articleHtml = article?.contentHtml ?: "",
                    currentPage = progress?.currentPage ?: 0,
                    totalPages = progress?.totalPages ?: 1,
                    onBackClick = { navController.popBackStack() },
                    onPrevPage = {},
                    onNextPage = {},
                    onMenuToggle = {}
                )
            }
        }
    }
}
