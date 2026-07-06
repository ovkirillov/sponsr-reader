package com.sponsr.reader.ui.articles

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sponsr.reader.ui.LocalStrings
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
    val s = LocalStrings.current
    var currentPage by remember { mutableStateOf(0) }
    var unreadOnly by remember { mutableStateOf(false) }
    var showRemoveDialog by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val visible = if (unreadOnly) articles.filter { !it.isRead } else articles
    val pageCount = if (visible.isEmpty()) 1 else (visible.size + PAGE_SIZE - 1) / PAGE_SIZE
    // Keep the page in range if the list shrinks (removal, or switching to Unread)
    if (currentPage > pageCount - 1) currentPage = pageCount - 1
    val pageItems = visible.drop(currentPage * PAGE_SIZE).take(PAGE_SIZE)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.articles) },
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
                placeholder = { Text(s.searchArticles) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    onClick = { unreadOnly = false; currentPage = 0 },
                    selected = !unreadOnly,
                    label = { Text(s.filterAll) }
                )
                FilterChip(
                    onClick = { unreadOnly = true; currentPage = 0 },
                    selected = unreadOnly,
                    label = { Text(s.filterUnread) }
                )
            }

            Spacer(Modifier.height(8.dp))

            // The Box (not the Card) is weighted so the card keeps its natural height
            // and the pagination row stays pinned at the bottom
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Card(
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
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
                                    // read titles are lighter so unread ones stand out
                                    color = if (item.isRead) MaterialTheme.colorScheme.onSurfaceVariant
                                            else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                                Text(
                                    buildString {
                                        append("${item.author} · ${item.date}")
                                        when (item.readLabel) {
                                            "read" -> append(" · ${s.markRead}")
                                            "reading" -> append(" · ${s.markReading}")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                            if (item.readLabel == "read") {
                                Text("✓", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            }
            }

            // Prominent bottom pager: two large buttons + a bold page counter.
            // Flat (no elevation/shadow) with a hairline border — soft shadows read
            // as ugly gradients on the Kaleido e-ink panel.
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                    ) { Text(s.prevPage, style = MaterialTheme.typography.titleMedium) }
                    Text(
                        "${currentPage + 1} / $pageCount",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Button(
                        onClick = { if (currentPage < pageCount - 1) currentPage++ },
                        enabled = currentPage < pageCount - 1,
                        modifier = Modifier.weight(1f).height(52.dp)
                    ) { Text(s.nextPage, style = MaterialTheme.typography.titleMedium) }
                }
            }
        }

        showRemoveDialog?.let { articleId ->
            AlertDialog(
                onDismissRequest = { showRemoveDialog = null },
                title = { Text(s.removeArticleTitle) },
                text = { Text(s.removeArticleText) },
                confirmButton = {
                    TextButton(onClick = {
                        showRemoveDialog = null
                        onArticleLongClick(articleId)
                        scope.launch {
                            val result = snackbarHostState.showSnackbar(
                                message = s.articleRemoved,
                                actionLabel = s.undo
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                onRestoreArticle(articleId)
                            }
                        }
                    }) { Text(s.remove) }
                },
                dismissButton = {
                    TextButton(onClick = { showRemoveDialog = null }) { Text(s.cancel) }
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
    val isLocal: Boolean,
    /** null = never opened, "read" = finished, "reading" = opened but not finished */
    val readLabel: String? = null
) {
    val isRead: Boolean get() = readLabel == "read"
}
