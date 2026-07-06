package com.sponsr.reader.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    storedArticles: Int,
    bookmarksCount: Int,
    newArticles: Int,
    newAuthors: Int,
    recentlyRead: List<Pair<String, String>>,
    syncStatus: String,
    isLoggedIn: Boolean,
    onArticleClick: (String) -> Unit,
    onArticlesClick: () -> Unit,
    onBookmarksClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onSyncClick: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SponsrReader", fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(onClick = onSyncClick) { Text("↻") }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = true,
                    onClick = {},
                    icon = { Text("⌂") },
                    label = { Text("Home") }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onArticlesClick,
                    icon = { Text("☰") },
                    label = { Text("Articles") }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onBookmarksClick,
                    icon = { Text("★") },
                    label = { Text("Marks") }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onSettingsClick,
                    icon = { Text("⚙") },
                    label = { Text("Settings") }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = onSettingsClick,
                    label = { Text(if (isLoggedIn) "Authorized" else "Not authorized") },
                    leadingIcon = { Text(if (isLoggedIn) "✓" else "✗", fontSize = 12.sp) },
                    colors = if (isLoggedIn) AssistChipDefaults.assistChipColors()
                    else AssistChipDefaults.assistChipColors(
                        labelColor = MaterialTheme.colorScheme.error,
                        leadingIconContentColor = MaterialTheme.colorScheme.error
                    )
                )
                AssistChip(onClick = onSyncClick, label = { Text("Sync now") }, leadingIcon = { Text("↻", fontSize = 12.sp) })
                AssistChip(onClick = {}, label = { Text("LCD profile") })
            }

            if (syncStatus.isNotEmpty()) {
                Text(
                    syncStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Subscription updates", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "$newArticles new articles from $newAuthors authors downloaded locally",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        Column {
                            Text("$storedArticles", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text("stored articles", style = MaterialTheme.typography.bodySmall)
                        }
                        Column {
                            Text("$bookmarksCount", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text("bookmarks", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            Text("Recently read", style = MaterialTheme.typography.titleMedium)

            Card(elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)) {
                Column {
                    recentlyRead.forEach { (title, meta) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(title, style = MaterialTheme.typography.bodyLarge)
                                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            SuggestionChip(onClick = {}, label = { Text("LOCAL") })
                        }
                    }
                    if (recentlyRead.isEmpty()) {
                        Text(
                            "No articles yet. Go to Settings → Sync to load samples.",
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
