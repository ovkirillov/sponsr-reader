package com.sponsr.reader.ui.bookmarks

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sponsr.reader.data.BookmarkType
import com.sponsr.reader.ui.BackButton
import com.sponsr.reader.ui.LocalStrings
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun BookmarksScreen(
    bookmarks: List<BookmarkItem>,
    onDeleteBookmark: (Long) -> Unit,
    onQuoteClick: (articleId: String, fraction: Float) -> Unit,
    onMergeQuotes: (List<Long>) -> Unit,
    onBackClick: () -> Unit
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    // only Закладки and Цитаты
    val filters = listOf(
        s.filterBookmarks to BookmarkType.BOOKMARK,
        s.filterHighlights to BookmarkType.HIGHLIGHT
    )
    var selectedType by remember { mutableStateOf(BookmarkType.BOOKMARK) }
    var query by remember { mutableStateOf("") }
    var deleteId by remember { mutableStateOf<Long?>(null) }
    var menuForId by remember { mutableStateOf<Long?>(null) }
    // quote multi-select
    var selecting by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<Long>() }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // leaving the Цитаты tab cancels selection
    LaunchedEffect(selectedType) {
        if (selectedType != BookmarkType.HIGHLIGHT) { selecting = false; selected.clear() }
    }

    val visible = bookmarks.filter {
        it.type == selectedType && (query.isBlank() || it.text.contains(query, true) || it.articleTitle.contains(query, true))
    }
    val selectionAuthor = selected.firstOrNull()?.let { id -> bookmarks.find { it.id == id }?.authorId }

    fun shareQuote(item: BookmarkItem) {
        val body = item.text + if (item.sourceUrl.isNotBlank()) "\n\n${item.sourceUrl}" else ""
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body)
        context.startActivity(Intent.createChooser(send, null))
    }

    fun toggleSelect(item: BookmarkItem) {
        if (selected.contains(item.id)) {
            selected.remove(item.id)
            if (selected.isEmpty()) selecting = false
        } else if (selectionAuthor != null && item.authorId != selectionAuthor) {
            scope.launch { snackbar.showSnackbar(s.diffAuthors) }
        } else {
            selected.add(item.id)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.bookmarksTitle) },
                navigationIcon = { BackButton(onBackClick) }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (selecting) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { selecting = false; selected.clear() }) { Text("✕") }
                        Text("${selected.size}", fontWeight = FontWeight.Bold)
                        Button(
                            enabled = selected.size >= 2,
                            onClick = { onMergeQuotes(selected.toList()); selecting = false; selected.clear() }
                        ) { Text(s.merge) }
                    }
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(s.searchBookmarks) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                filters.forEach { (label, type) ->
                    FilterChip(onClick = { selectedType = type }, selected = selectedType == type, label = { Text(label) })
                }
            }
            Spacer(Modifier.height(8.dp))

            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                visible.forEach { bm ->
                    val isQuote = bm.type == BookmarkType.HIGHLIGHT
                    val isSel = selected.contains(bm.id)
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSel) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Box {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {
                                            // quotes in select mode toggle; otherwise both
                                            // quotes and bookmarks open the article at their anchor
                                            if (selecting && isQuote) toggleSelect(bm)
                                            else onQuoteClick(bm.articleId, bm.anchorFraction)
                                        },
                                        onLongClick = {
                                            if (isQuote) menuForId = bm.id else deleteId = bm.id
                                        }
                                    )
                                    .padding(16.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    if (isQuote) {
                                        // quotes: text, then the author on its own line
                                        Text("«${bm.text}»", style = MaterialTheme.typography.bodyLarge)
                                        if (bm.author.isNotBlank()) {
                                            Text(
                                                bm.author,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        Text("\"${bm.text}\"", style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                                        Text(
                                            "${bm.articleTitle} · ${s.page} ${bm.pageNumber}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            // per-quote long-press menu
                            DropdownMenu(expanded = menuForId == bm.id, onDismissRequest = { menuForId = null }) {
                                DropdownMenuItem(text = { Text(s.remove) }, onClick = { menuForId = null; deleteId = bm.id })
                                DropdownMenuItem(text = { Text(s.share) }, onClick = { menuForId = null; shareQuote(bm) })
                                DropdownMenuItem(text = { Text(s.select) }, onClick = {
                                    menuForId = null; selecting = true
                                    if (!selected.contains(bm.id)) selected.add(bm.id)
                                })
                            }
                        }
                    }
                }
            }
        }

        deleteId?.let { id ->
            AlertDialog(
                onDismissRequest = { deleteId = null },
                title = { Text(s.removeBookmarkTitle) },
                text = { Text(s.removeBookmarkText) },
                confirmButton = {
                    TextButton(onClick = { onDeleteBookmark(id); selected.remove(id); deleteId = null }) { Text(s.remove) }
                },
                dismissButton = { TextButton(onClick = { deleteId = null }) { Text(s.cancel) } }
            )
        }
    }
}

data class BookmarkItem(
    val id: Long,
    val text: String,
    val articleId: String,
    val articleTitle: String,
    val author: String,
    val authorId: String,
    val sourceUrl: String,
    val anchorFraction: Float,
    val pageNumber: Int,
    val type: BookmarkType
)
