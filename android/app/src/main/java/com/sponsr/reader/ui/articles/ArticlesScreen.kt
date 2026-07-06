package com.sponsr.reader.ui.articles

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

// 4 two-line rows always fit above the pagination controls on small phones (design: no scrolling)
private const val PAGE_SIZE = 4

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ArticlesScreen(
    articles: List<ArticleListItem>,
    onArticleClick: (String) -> Unit,
    onArticleLongClick: (String) -> Unit,
    onRestoreArticle: (String) -> Unit,
    onBackClick: () -> Unit
) {
    var currentPage by remember { mutableStateOf(0) }
    var showRemoveDialog by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val pageCount = if (articles.isEmpty()) 1 else (articles.size + PAGE_SIZE - 1) / PAGE_SIZE
    // Keep the page in range if the list shrinks (e.g. after a removal)
    if (currentPage > pageCount - 1) currentPage = pageCount - 1
    val pageItems = articles.drop(currentPage * PAGE_SIZE).take(PAGE_SIZE)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Articles") },
                navigationIcon = { TextButton(onClick = onBackClick) { Text("‹") } },
                actions = { Text("⇅", style = MaterialTheme.typography.titleLarge) }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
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
                placeholder = { Text("Search text, author, or YYYY-MM-DD") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(onClick = {}, selected = true, label = { Text("All authors") })
                FilterChip(onClick = {}, selected = false, label = { Text("Unread") })
                FilterChip(onClick = {}, selected = false, label = { Text("Recently updated") })
            }

            Spacer(Modifier.height(8.dp))

            // The Box (not the Card) is weighted so the card keeps its natural height
            // and the pagination row stays pinned at the bottom
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Card {
                Column {
                    pageItems.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = { onArticleClick(item.id) },
                                    onLongClick = { showRemoveDialog = item.id }
                                )
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    item.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 2,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                                Text(
                                    "${item.author} · ${item.date}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                            SuggestionChip(
                                onClick = {},
                                label = { Text(if (item.isLocal) "LOCAL" else "REMOVED") }
                            )
                        }
                    }
                }
            }
            }

            // Prominent bottom pager: two large buttons + a bold page counter,
            // easy to find and tap on a big e-ink screen.
            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 3.dp,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { if (currentPage > 0) currentPage-- },
                        enabled = currentPage > 0,
                        modifier = Modifier.weight(1f).height(52.dp)
                    ) { Text("‹ Prev", style = MaterialTheme.typography.titleMedium) }
                    Text(
                        "${currentPage + 1} / $pageCount",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Button(
                        onClick = { if (currentPage < pageCount - 1) currentPage++ },
                        enabled = currentPage < pageCount - 1,
                        modifier = Modifier.weight(1f).height(52.dp)
                    ) { Text("Next ›", style = MaterialTheme.typography.titleMedium) }
                }
            }
        }

        showRemoveDialog?.let { articleId ->
            AlertDialog(
                onDismissRequest = { showRemoveDialog = null },
                title = { Text("Remove article") },
                text = { Text("Remove this article from local storage?") },
                confirmButton = {
                    TextButton(onClick = {
                        showRemoveDialog = null
                        onArticleLongClick(articleId)
                        scope.launch {
                            val result = snackbarHostState.showSnackbar(
                                message = "Article removed",
                                actionLabel = "Undo"
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                onRestoreArticle(articleId)
                            }
                        }
                    }) { Text("Remove") }
                },
                dismissButton = {
                    TextButton(onClick = { showRemoveDialog = null }) { Text("Cancel") }
                }
            )
        }
    }
}

data class ArticleListItem(
    val id: String,
    val title: String,
    val author: String,
    val date: String,
    val isLocal: Boolean
)
