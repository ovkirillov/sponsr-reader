package com.sponsr.reader.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Compose-native localization: a full string table per language, provided through
 * [LocalStrings]. Switching language just swaps the provided table and recomposes —
 * no Android resource qualifiers, no activity recreate, works on every API level.
 * Icons/symbols (↻ ⌂ ★ ⚙ …) stay literal and are not part of this table.
 */
data class Strings(
    // common
    val cancel: String, val remove: String, val confirm: String, val sync: String,
    val done: String, val login: String, val reLogin: String,
    // bottom nav
    val navHome: String, val navArticles: String, val navMarks: String, val navSettings: String,
    // home
    val authorized: String, val notAuthorized: String, val syncNow: String, val lcdProfile: String,
    val subscriptionUpdates: String, val storedArticles: String, val bookmarks: String,
    val recentlyRead: String, val localBadge: String, val localSuffix: String, val noArticlesYet: String,
    val subUpdatesLine: (Int, Int) -> String,
    // articles
    val articles: String, val searchArticles: String, val filterAll: String, val filterUnread: String,
    val markRead: String, val markReading: String,
    val removeArticleTitle: String, val removeArticleText: String, val articleRemoved: String, val undo: String,
    val prevPage: String, val nextPage: String,
    // reader
    val reader: String, val toc: String, val mark: String, val textBtn: String, val refresh: String,
    val articleNotFound: String,
    val hintPrevPage: String, val hintNextPage: String, val hintActions: String,
    val hintFirstPage: String, val hintLastPage: String,
    val bookmarkedPage: (Int) -> String,
    // login
    val loginTitle: String, val loginHint: String,
    // settings
    val settings: String, val account: String, val loggedIn: String, val notLoggedIn: String,
    val sessionNote: String, val loginRequiredNote: String,
    val interfaceLanguage: String, val interfaceLanguageDesc: String,
    val displayProfile: String, val displayProfileDesc: String,
    val autoDownloads: String, val autoDownloadsDesc: String,
    val pageHints: String, val pageHintsDesc: String,
    val syncAllFrom: String, val syncAllFromDesc: String,
    val author: String, val allAuthors: String, val ymd: String,
    val removeOld: String, val removeOldDesc: String, val confirmDeletion: String,
    val syncSinceTitle: (String) -> String,
    val syncSinceText: (String, String) -> String,
    val cleanupText: (String) -> String,
    // bookmarks
    val bookmarksTitle: String, val searchBookmarks: String,
    val filterHighlights: String, val filterBookmarks: String, val filterNotes: String,
    val removeBookmarkTitle: String, val removeBookmarkText: String,
    val page: String, val keptLocally: String, val hasNote: String,
    // sort / pager / help
    val sortNewest: String, val sortOldest: String,
    val toStart: String, val toEnd: String, val pickDate: String, val pickDateTitle: String, val jump: String,
    val help: String, val helpTitle: String, val versionLabel: String, val built: String,
    val tapZonesTitle: String, val aboutText: String, val zonesNote: String,
    val markUnread: String,
    // reader quote/selection
    val quote: String, val quoteSaved: String, val selectMode: String, val selectFirst: String,
    // bookmark/quote management
    val share: String, val select: String, val merge: String, val diffAuthors: String,
    // reader: image that could not be fetched
    val needNetwork: String
)

val enStrings = Strings(
    cancel = "Cancel", remove = "Remove", confirm = "Confirm", sync = "Sync",
    done = "Done", login = "Login", reLogin = "Re-login",
    navHome = "Home", navArticles = "Articles", navMarks = "Marks", navSettings = "Settings",
    authorized = "Authorized", notAuthorized = "Not authorized", syncNow = "Sync now", lcdProfile = "LCD profile",
    subscriptionUpdates = "Subscription updates", storedArticles = "stored articles", bookmarks = "bookmarks",
    recentlyRead = "Recently read", localBadge = "LOCAL", localSuffix = "local",
    noArticlesYet = "No articles yet. Go to Settings → Sync to load articles.",
    subUpdatesLine = { n, a -> "$n new articles from $a authors downloaded locally" },
    articles = "Articles", searchArticles = "Search text, author, or YYYY-MM-DD",
    filterAll = "All", filterUnread = "Unread", markRead = "read", markReading = "reading",
    removeArticleTitle = "Remove article", removeArticleText = "Remove this article from local storage?",
    articleRemoved = "Article removed", undo = "Undo", prevPage = "‹ Prev", nextPage = "Next ›",
    reader = "Reader", toc = "TOC", mark = "Mark", textBtn = "Text", refresh = "Refresh",
    articleNotFound = "Article not found",
    hintPrevPage = "Previous page", hintNextPage = "Next page", hintActions = "Actions",
    hintFirstPage = "First page", hintLastPage = "Last page",
    bookmarkedPage = { p -> "Bookmarked page $p" },
    loginTitle = "Login to Sponsr",
    loginHint = "Log in manually in the browser below, then tap Done if this screen doesn't close itself.",
    settings = "Settings", account = "Sponsr.ru account", loggedIn = "Logged in", notLoggedIn = "Not logged in",
    sessionNote = "Session cookies stored securely. Sync to download articles.",
    loginRequiredNote = "Login required to sync articles from Sponsr.ru.",
    interfaceLanguage = "Interface language", interfaceLanguageDesc = "Application UI language",
    displayProfile = "Display profile", displayProfileDesc = "LCD / OLED / Kaleido 3",
    autoDownloads = "Automatic downloads", autoDownloadsDesc = "Required: all new articles saved locally",
    pageHints = "Page navigation hints", pageHintsDesc = "Show temporary tap-zone overlays",
    syncAllFrom = "Sync all from date...",
    syncAllFromDesc = "Sync uses your online session when logged in, and local packages otherwise. Only imports articles on or after this date.",
    author = "Author", allAuthors = "All authors", ymd = "YYYY-MM-DD",
    removeOld = "Remove old articles",
    removeOldDesc = "Choose a cutoff date. Older articles are removed after confirmation; the ones you bookmarked or quoted are kept.",
    confirmDeletion = "Confirm deletion",
    syncSinceTitle = { d -> "Sync since $d" },
    syncSinceText = { a, d -> "Import articles from $a on or after $d?" },
    cleanupText = { d -> "Remove all articles older than $d? Articles with bookmarks or quotes are kept. This cannot be undone." },
    bookmarksTitle = "Bookmarks", searchBookmarks = "Search bookmark text, note, date",
    filterHighlights = "Highlights", filterBookmarks = "Bookmarks", filterNotes = "Notes",
    removeBookmarkTitle = "Remove bookmark", removeBookmarkText = "Delete this bookmark/highlight? This cannot be undone.",
    page = "page", keptLocally = "kept locally", hasNote = "has note",
    sortNewest = "Newest first", sortOldest = "Oldest first",
    toStart = "⏮ Start", toEnd = "End ⏭", pickDate = "Pick date", pickDateTitle = "Jump to date", jump = "Go",
    help = "Help", helpTitle = "Help & About",
    versionLabel = "Version", built = "Built",
    tapZonesTitle = "Reading page — tap zones",
    aboutText = "Offline-first reader for your sponsr.ru subscriptions.",
    zonesNote = "On the reading page the screen is split into invisible horizontal bands:",
    markUnread = "new",
    quote = "Quote", quoteSaved = "Quote saved",
    selectMode = "Selecting", selectFirst = "Select text first",
    share = "Share", select = "Select", merge = "Merge", diffAuthors = "Quotes must be from the same author",
    needNetwork = "Network needed"
)

val ruStrings = Strings(
    cancel = "Отмена", remove = "Удалить", confirm = "Подтвердить", sync = "Синхр.",
    done = "Готово", login = "Войти", reLogin = "Войти заново",
    navHome = "Главная", navArticles = "Статьи", navMarks = "Заметки", navSettings = "Настройки",
    authorized = "Авторизован", notAuthorized = "Не авторизован", syncNow = "Синхронизация", lcdProfile = "Профиль LCD",
    subscriptionUpdates = "Обновления подписок", storedArticles = "статей в памяти", bookmarks = "закладок",
    recentlyRead = "Недавно читали", localBadge = "ЛОКАЛЬНО", localSuffix = "локально",
    noArticlesYet = "Пока нет статей. Откройте «Настройки» → «Синхронизация», чтобы загрузить.",
    subUpdatesLine = { n, a -> "$n новых статей от $a авторов загружено локально" },
    articles = "Статьи", searchArticles = "Поиск: текст, автор или ГГГГ-ММ-ДД",
    filterAll = "Все", filterUnread = "Непрочитанные", markRead = "прочитано", markReading = "читается",
    removeArticleTitle = "Удалить статью", removeArticleText = "Удалить эту статью из локального хранилища?",
    articleRemoved = "Статья удалена", undo = "Отменить", prevPage = "‹ Назад", nextPage = "Вперёд ›",
    reader = "Чтение", toc = "Содерж.", mark = "Закладка", textBtn = "Шрифт", refresh = "Обновить",
    articleNotFound = "Статья не найдена",
    hintPrevPage = "Предыдущая страница", hintNextPage = "Следующая страница", hintActions = "Действия",
    hintFirstPage = "Первая страница", hintLastPage = "Последняя страница",
    bookmarkedPage = { p -> "Закладка на странице $p" },
    loginTitle = "Вход в Sponsr",
    loginHint = "Войдите вручную в браузере ниже, затем нажмите «Готово», если экран не закрылся сам.",
    settings = "Настройки", account = "Аккаунт Sponsr.ru", loggedIn = "Выполнен вход", notLoggedIn = "Вход не выполнен",
    sessionNote = "Cookie сессии хранятся безопасно. Синхронизируйте, чтобы загрузить статьи.",
    loginRequiredNote = "Для синхронизации статей нужен вход в Sponsr.ru.",
    interfaceLanguage = "Язык интерфейса", interfaceLanguageDesc = "Язык интерфейса приложения",
    displayProfile = "Профиль экрана", displayProfileDesc = "LCD / OLED / Kaleido 3",
    autoDownloads = "Автозагрузка", autoDownloadsDesc = "Все новые статьи сохраняются локально",
    pageHints = "Подсказки навигации", pageHintsDesc = "Показывать временные зоны нажатий",
    syncAllFrom = "Синхронизировать с даты…",
    syncAllFromDesc = "При выполненном входе синхронизация идёт через онлайн-сессию, иначе — из локальных пакетов. Загружаются статьи не раньше указанной даты.",
    author = "Автор", allAuthors = "Все авторы", ymd = "ГГГГ-ММ-ДД",
    removeOld = "Удалить старые статьи",
    removeOldDesc = "Выберите дату. Статьи старше неё будут удалены после подтверждения; статьи с закладками и цитатами сохранятся.",
    confirmDeletion = "Подтвердите удаление",
    syncSinceTitle = { d -> "Синхронизация с $d" },
    syncSinceText = { a, d -> "Загрузить статьи от «$a» не раньше $d?" },
    cleanupText = { d -> "Удалить все статьи старше $d? Статьи с закладками и цитатами сохранятся. Это действие необратимо." },
    bookmarksTitle = "Закладки", searchBookmarks = "Поиск по тексту, заметке, дате",
    filterHighlights = "Цитаты", filterBookmarks = "Закладки", filterNotes = "Заметки",
    removeBookmarkTitle = "Удалить закладку", removeBookmarkText = "Удалить эту закладку/цитату? Это действие необратимо.",
    page = "стр.", keptLocally = "сохранено локально", hasNote = "есть заметка",
    sortNewest = "Сначала новые", sortOldest = "Сначала старые",
    toStart = "⏮ В начало", toEnd = "В конец ⏭", pickDate = "Выбрать дату", pickDateTitle = "Перейти к дате", jump = "Перейти",
    help = "Справка", helpTitle = "Справка и о приложении",
    versionLabel = "Версия", built = "Собрано",
    tapZonesTitle = "Страница чтения — зоны нажатий",
    aboutText = "Офлайн-читалка ваших подписок sponsr.ru.",
    zonesNote = "На странице чтения экран разбит на невидимые горизонтальные полосы:",
    markUnread = "новое",
    quote = "Цитата", quoteSaved = "Цитата сохранена",
    selectMode = "Выделение", selectFirst = "Сначала выделите текст",
    share = "Поделиться", select = "Выбрать", merge = "Слить", diffAuthors = "Цитаты должны быть одного автора",
    needNetwork = "Нужна сеть"
)

/** Current UI string table. Default English; MainActivity overrides from the language pref. */
val LocalStrings = staticCompositionLocalOf { enStrings }
