package com.sponsr.reader.ui.bookmarks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sponsr.reader.data.BookmarkType
import com.sponsr.reader.ui.BackButton
import com.sponsr.reader.ui.LocalStrings

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun BookmarksScreen(
    bookmarks: List<BookmarkItem>,
    onBookmarkLongClick: (Long) -> Unit,
    onBackClick: () -> Unit
) {
    val s = LocalStrings.current
    // Order per design: Bookmarks, Notes, Highlights. Selection tracked by type so a
    // language switch never desyncs the filter.
    val filters = listOf(
        s.filterBookmarks to BookmarkType.BOOKMARK,
        s.filterNotes to BookmarkType.NOTE,
        s.filterHighlights to BookmarkType.HIGHLIGHT
    )
    var selectedType by rememberSaveable { mutableStateOf(BookmarkType.BOOKMARK) }
    var query by rememberSaveable { mutableStateOf("") }
    var showDeleteDialog by remember { mutableStateOf<Long?>(null) }

    val visibleBookmarks = bookmarks.filter { it.type == selectedType }.filter {
        query.isBlank() ||
            it.textPreview.contains(query, ignoreCase = true) ||
            it.articleTitle.contains(query, ignoreCase = true)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.bookmarksTitle) },
                navigationIcon = { BackButton(onBackClick) },
                actions = { Text("☷", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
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
                    FilterChip(
                        onClick = { selectedType = type },
                        selected = selectedType == type,
                        label = { Text(label) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Card {
                Column {
                    visibleBookmarks.forEach { bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {},
                                    onLongClick = { showDeleteDialog = bm.id }
                                )
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("\"${bm.textPreview}\"", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "${bm.author} · ${bm.articleTitle} · ${s.page} ${bm.pageNumber} · ${bm.statusLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            SuggestionChip(onClick = {}, label = { Text(bm.typeLabel) })
                        }
                    }
                }
            }
        }

        if (showDeleteDialog != null) {
            AlertDialog(
                onDismissRequest = { showDeleteDialog = null },
                title = { Text(s.removeBookmarkTitle) },
                text = { Text(s.removeBookmarkText) },
                confirmButton = {
                    TextButton(onClick = {
                        showDeleteDialog?.let { onBookmarkLongClick(it) }
                        showDeleteDialog = null
                    }) { Text(s.remove) }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteDialog = null }) { Text(s.cancel) }
                }
            )
        }
    }
}

data class BookmarkItem(
    val id: Long,
    val textPreview: String,
    val author: String,
    val articleTitle: String,
    val pageNumber: Int,
    val type: BookmarkType,
    val typeLabel: String,
    val statusLabel: String
)
