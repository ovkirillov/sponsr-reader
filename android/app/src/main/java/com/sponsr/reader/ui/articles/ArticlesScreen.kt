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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sponsr.reader.ui.BackButton
import com.sponsr.reader.ui.LocalStrings
import kotlinx.coroutines.launch

// Initial guess only — the real per-page count is measured from the available height
private const val DEFAULT_PAGE_SIZE = 4

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ArticlesScreen(
    articles: List<ArticleListItem>,
    // page/sort/filter/search are hoisted (kept in the ViewModel) so they persist
    // across Home ⇄ Articles navigation and list refreshes after a sync
    page: Int,
    onPageChange: (Int) -> Unit,
    sortNewest: Boolean,
    onSortChange: (Boolean) -> Unit,
    unreadOnly: Boolean,
    onUnreadChange: (Boolean) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onArticleClick: (String) -> Unit,
    onArticleLongClick: (String) -> Unit,
    onRestoreArticle: (String) -> Unit,
    onBackClick: () -> Unit
) {
    val s = LocalStrings.current
    var showRemoveDialog by remember { mutableStateOf<String?>(null) }
    var showDateDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // measured below from the available list height so whole rows always fit
    var pageSize by remember { mutableStateOf(DEFAULT_PAGE_SIZE) }
    val rowH = com.sponsr.reader.ui.listRowHeight()

    val searched = if (query.isBlank()) articles else articles.filter {
        it.title.contains(query, true) || it.author.contains(query, true) || it.date.contains(query, true)
    }
    val filtered = if (unreadOnly) searched.filter { !it.isRead } else searched
    // dates are yyyy-MM-dd strings, so lexicographic order == chronological order
    val visible = if (sortNewest) filtered.sortedByDescending { it.date } else filtered.sortedBy { it.date }
    val pageCount = if (visible.isEmpty()) 1 else (visible.size + pageSize - 1) / pageSize
    val curPage = page.coerceIn(0, pageCount - 1)
    val pageItems = visible.drop(curPage * pageSize).take(pageSize)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.articles) },
                navigationIcon = { BackButton(onBackClick) },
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
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text(s.searchArticles) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(onClick = { onUnreadChange(false) }, selected = !unreadOnly, label = { Text(s.filterAll) })
                FilterChip(onClick = { onUnreadChange(true) }, selected = unreadOnly, label = { Text(s.filterUnread) })
                Spacer(Modifier.weight(1f))
                // newest/oldest sort toggle
                FilterChip(
                    onClick = { onSortChange(!sortNewest) },
                    selected = true,
                    label = { Text(if (sortNewest) s.sortNewest else s.sortOldest) }
                )
            }

            Spacer(Modifier.height(8.dp))

            // Measure the available height, fit a whole number of rows, then distribute them
            // evenly to fill the card (each row weighted, capped so a short last page doesn't
            // stretch into giant rows).
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val fit = maxOf(1, (maxHeight.value / rowH.value).toInt())
                LaunchedEffect(fit) { if (fit != pageSize) pageSize = fit }
                Card(
                    modifier = Modifier.fillMaxSize(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        pageItems.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .heightIn(max = rowH * 2)
                                    .combinedClickable(
                                        onClick = { onArticleClick(item.id) },
                                        onLongClick = { showRemoveDialog = item.id }
                                    )
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Read status marker: ● new (never opened), ◐ reading, ✓ read
                                val (marker, markerColor) = when (item.readLabel) {
                                    "read" -> "✓" to MaterialTheme.colorScheme.secondary
                                    "reading" -> "◐" to MaterialTheme.colorScheme.primary
                                    else -> "●" to MaterialTheme.colorScheme.primary
                                }
                                Text(
                                    marker,
                                    color = markerColor,
                                    style = MaterialTheme.typography.titleMedium,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.width(26.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        item.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = if (item.isRead) MaterialTheme.colorScheme.onSurfaceVariant
                                                else MaterialTheme.colorScheme.onSurface,
                                        fontWeight = if (item.readLabel == null) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        buildString {
                                            append("${item.author} · ${item.date}")
                                            when (item.readLabel) {
                                                "read" -> append(" · ${s.markRead}")
                                                "reading" -> append(" · ${s.markReading}")
                                                else -> append(" · ${s.markUnread}")
                                            }
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Single-row icon pager: first · prev · N/M · next · last · pick-date.
            // Flat (hairline border, no shadow) — shadows look like gradients on Kaleido e-ink.
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PagerIcon("⏮", enabled = curPage > 0) { onPageChange(0) }
                    PagerIcon("◀", enabled = curPage > 0) { onPageChange(curPage - 1) }
                    Text(
                        "${curPage + 1}/$pageCount",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    PagerIcon("▶", enabled = curPage < pageCount - 1) { onPageChange(curPage + 1) }
                    PagerIcon("⏭", enabled = curPage < pageCount - 1) { onPageChange(pageCount - 1) }
                    PagerIcon("📅", enabled = true) { showDateDialog = true }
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
                            if (result == SnackbarResult.ActionPerformed) onRestoreArticle(articleId)
                        }
                    }) { Text(s.remove) }
                },
                dismissButton = { TextButton(onClick = { showRemoveDialog = null }) { Text(s.cancel) } }
            )
        }

        if (showDateDialog) {
            var jumpDate by remember { mutableStateOf(pageItems.firstOrNull()?.date ?: "") }
            AlertDialog(
                onDismissRequest = { showDateDialog = false },
                title = { Text(s.pickDateTitle) },
                text = {
                    OutlinedTextField(
                        value = jumpDate,
                        onValueChange = { jumpDate = it },
                        singleLine = true,
                        label = { Text(s.ymd) }
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val idx = visible.indexOfFirst {
                            if (sortNewest) it.date <= jumpDate else it.date >= jumpDate
                        }
                        onPageChange(if (idx < 0) pageCount - 1 else idx / pageSize)
                        showDateDialog = false
                    }) { Text(s.jump) }
                },
                dismissButton = { TextButton(onClick = { showDateDialog = false }) { Text(s.cancel) } }
            )
        }
    }
}

/** Icon-only pager button: an outlined circle with a single glyph. */
@Composable
private fun PagerIcon(glyph: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedIconButton(onClick = onClick, enabled = enabled) {
        Text(glyph, fontSize = 20.sp)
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
