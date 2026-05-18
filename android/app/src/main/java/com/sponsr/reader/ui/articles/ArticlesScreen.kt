package com.sponsr.reader.ui.articles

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
fun ArticlesScreen(
    articles: List<ArticleListItem>,
    onArticleClick: (String) -> Unit,
    onArticleLongClick: (String) -> Unit,
    onBackClick: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Articles") },
                navigationIcon = { TextButton(onClick = onBackClick) { Text("‹") } },
                actions = { Text("⇅", style = MaterialTheme.typography.titleLarge) }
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

            Card {
                Column {
                    articles.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = { onArticleClick(item.id) },
                                    onLongClick = { onArticleLongClick(item.id) }
                                )
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "${item.author} · ${item.date}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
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

            Spacer(Modifier.weight(1f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = {}) { Text("‹ Previous article page") }
                TextButton(onClick = {}) { Text("Next article page ›") }
            }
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
