package com.sponsr.reader.ui.articles

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
    // rememberSaveable so the scroll page + filters survive opening an article and coming back
    var currentPage by rememberSaveable { mutableStateOf(0) }
    var unreadOnly by rememberSaveable { mutableStateOf(false) }
    var newestFirst by rememberSaveable { mutableStateOf(true) }
    var showRemoveDialog by remember { mutableStateOf<String?>(null) }
    var showDateDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val filtered = if (unreadOnly) articles.filter { !it.isRead } else articles
    // dates are yyyy-MM-dd strings, so lexicographic order == chronological order
    val visible = if (newestFirst) filtered.sortedByDescending { it.date }
                  else filtered.sortedBy { it.date }
    val pageCount = if (visible.isEmpty()) 1 else (visible.size + PAGE_SIZE - 1) / PAGE_SIZE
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

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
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
                Spacer(Modifier.weight(1f))
                // newest/oldest sort toggle
                FilterChip(
                    onClick = { newestFirst = !newestFirst; currentPage = 0 },
                    selected = true,
                    label = { Text(if (newestFirst) s.sortNewest else s.sortOldest) }
                )
            }

            Spacer(Modifier.height(8.dp))

            // The Box (not the Card) is weighted so the card keeps its natural height
            // and the pagination controls stay pinned at the bottom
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
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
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
                                        // read titles are lighter so unread ones stand out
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

            // Prominent bottom pager. Flat (no elevation/shadow) with a hairline border —
            // soft shadows read as ugly gradients on the Kaleido e-ink panel.
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { currentPage = 0 },
                            enabled = currentPage > 0,
                            modifier = Modifier.weight(1f)
                        ) { Text(s.toStart) }
                        OutlinedButton(
                            onClick = { showDateDialog = true },
                            modifier = Modifier.weight(1f)
                        ) { Text(s.pickDate) }
                        OutlinedButton(
                            onClick = { currentPage = pageCount - 1 },
                            enabled = currentPage < pageCount - 1,
                            modifier = Modifier.weight(1f)
                        ) { Text(s.toEnd) }
                    }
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
                        // land on the page holding the first article on the chosen side of the date
                        val idx = visible.indexOfFirst {
                            if (newestFirst) it.date <= jumpDate else it.date >= jumpDate
                        }
                        currentPage = (if (idx < 0) pageCount - 1 else idx / PAGE_SIZE)
                        showDateDialog = false
                    }) { Text(s.jump) }
                },
                dismissButton = {
                    TextButton(onClick = { showDateDialog = false }) { Text(s.cancel) }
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
