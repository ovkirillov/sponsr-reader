package com.sponsr.reader.ui.navigation

sealed class Screen(val route: String) {
    data object Home : Screen("home")
    data object Articles : Screen("articles")
    data object Bookmarks : Screen("bookmarks")
    data object Settings : Screen("settings")
    data object Reader : Screen("reader/{articleId}") {
        fun createRoute(articleId: String) = "reader/$articleId"
    }
}
