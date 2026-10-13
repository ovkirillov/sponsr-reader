package com.sponsr.reader.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sponsr.reader.ui.LocalStrings
import com.sponsr.reader.viewmodel.SyncState

/** Readable on both the LCD and the Kaleido e-ink panel, where thin bright greens wash out. */
private val SyncOkGreen = Color(0xFF2E7D32)

/** One "Recently read" entry. */
data class RecentItem(val id: String, val title: String, val author: String, val date: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    storedArticles: Int,
    bookmarksCount: Int,
    newArticles: Int,
    newAuthors: Int,
    recentlyRead: List<RecentItem>,
    syncStatus: String,
    syncState: SyncState,
    isLoggedIn: Boolean,
    onArticleClick: (String) -> Unit,
    onArticlesClick: () -> Unit,
    onBookmarksClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onSyncClick: () -> Unit
) {
    val s = LocalStrings.current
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
                    label = { Text(s.navHome) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onArticlesClick,
                    icon = { Text("☰") },
                    label = { Text(s.navArticles) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onBookmarksClick,
                    icon = { Text("★") },
                    label = { Text(s.navMarks) }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onSettingsClick,
                    icon = { Text("⚙") },
                    label = { Text(s.navSettings) }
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
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = onSettingsClick,
                    label = { Text(if (isLoggedIn) s.authorized else s.notAuthorized) },
                    leadingIcon = { Text(if (isLoggedIn) "✓" else "✗", fontSize = 12.sp) },
                    colors = if (isLoggedIn) AssistChipDefaults.assistChipColors()
                    else AssistChipDefaults.assistChipColors(
                        labelColor = MaterialTheme.colorScheme.error,
                        leadingIconContentColor = MaterialTheme.colorScheme.error
                    )
                )
                // The icon doubles as the status of the last sync: spinner glyph while it
                // runs, green tick once it finished, red cross if it failed.
                AssistChip(
                    onClick = onSyncClick,
                    label = { Text(s.syncNow) },
                    leadingIcon = {
                        when (syncState) {
                            SyncState.DONE -> Text("✓", fontSize = 12.sp, color = SyncOkGreen)
                            SyncState.FAILED -> Text("✗", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                            else -> Text("↻", fontSize = 12.sp)
                        }
                    }
                )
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
                    Text(s.subscriptionUpdates, style = MaterialTheme.typography.titleMedium)
                    Text(
                        s.subUpdatesLine(newArticles, newAuthors),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        Column {
                            Text("$storedArticles", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text(s.storedArticles, style = MaterialTheme.typography.bodySmall)
                        }
                        Column {
                            Text("$bookmarksCount", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text(s.bookmarks, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            Text(s.recentlyRead, style = MaterialTheme.typography.titleMedium)

            val rowH = com.sponsr.reader.ui.listRowHeight()
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // Fit a whole number of rows, then distribute them evenly to fill the card
                // (capped so a couple of recents don't stretch into giant rows).
                val fit = maxOf(1, (maxHeight.value / rowH.value).toInt())
                Card(
                    modifier = Modifier.fillMaxSize(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        recentlyRead.take(fit).forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .heightIn(max = rowH * 2)
                                    .clickable { onArticleClick(item.id) }
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${item.author} · ${item.date}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        if (recentlyRead.isEmpty()) {
                            Text(
                                s.noArticlesYet,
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
}
