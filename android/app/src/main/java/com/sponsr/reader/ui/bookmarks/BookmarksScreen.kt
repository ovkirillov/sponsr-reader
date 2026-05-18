package com.sponsr.reader.ui.bookmarks

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun BookmarksScreen(
    bookmarks: List<BookmarkItem>,
    onBookmarkLongClick: (Long) -> Unit,
    onBackClick: () -> Unit
) {
    var selectedFilter by remember { mutableStateOf("Highlights") }
    var showDeleteDialog by remember { mutableStateOf<Long?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bookmarks") },
                navigationIcon = { TextButton(onClick = onBackClick) { Text("‹") } },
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
                value = "",
                onValueChange = {},
                placeholder = { Text("Search bookmark text, note, date") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Highlights", "Bookmarks", "Notes").forEach { filter ->
                    FilterChip(
                        onClick = { selectedFilter = filter },
                        selected = selectedFilter == filter,
                        label = { Text(filter) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Card {
                Column {
                    bookmarks.forEach { bm ->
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
                                    "${bm.author} · ${bm.articleTitle} · page ${bm.pageNumber} · ${bm.statusLabel}",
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
                title = { Text("Remove bookmark") },
                text = { Text("Delete this bookmark/highlight? This cannot be undone.") },
                confirmButton = {
                    TextButton(onClick = {
                        showDeleteDialog?.let { onBookmarkLongClick(it) }
                        showDeleteDialog = null
                    }) { Text("Remove") }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteDialog = null }) { Text("Cancel") }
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
    val typeLabel: String,
    val statusLabel: String
)
