package com.sponsr.reader.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBackClick: () -> Unit,
    onCleanup: (String) -> Unit,
    onSyncSince: (date: String, authorSlug: String?) -> Unit,
    onLoginClick: () -> Unit,
    isLoggedIn: Boolean,
    syncStatus: String,
    /** Subscribed authors for the sync filter: slug to display name. */
    authors: List<Pair<String, String>>,
    autoDownloads: Boolean,
    onAutoDownloadsChange: (Boolean) -> Unit,
    navHints: Boolean,
    onNavHintsChange: (Boolean) -> Unit
) {
    var cleanupDate by remember { mutableStateOf("2026-01-01") }
    var syncSinceDate by remember { mutableStateOf("2026-05-01") }
    var showCleanupDialog by remember { mutableStateOf(false) }
    var showSyncDialog by remember { mutableStateOf(false) }
    // null = all authors
    var syncAuthorSlug by remember { mutableStateOf<String?>(null) }
    var authorMenuOpen by remember { mutableStateOf(false) }
    val syncAuthorName = authors.find { it.first == syncAuthorSlug }?.second ?: "All authors"

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { TextButton(onClick = onBackClick) { Text("‹") } },
                actions = { Text("?", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Sponsr.ru account", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (isLoggedIn) "Logged in" else "Not logged in",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Button(onClick = onLoginClick) {
                            Text(if (isLoggedIn) "Re-login" else "Login")
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    if (isLoggedIn) {
                        Text(
                            "Session cookies stored securely. Sync to download articles.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            "Login required to sync articles from Sponsr.ru.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            SettingRow("Interface language", "Application UI language") {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(onClick = {}, selected = true, label = { Text("RU") })
                    FilterChip(onClick = {}, selected = false, label = { Text("EN") })
                }
            }

            SettingRow("Display profile", "LCD / OLED / Kaleido 3") { Text("▣") }

            SettingRow("Automatic downloads", "Required: all new articles saved locally") {
                Switch(checked = autoDownloads, onCheckedChange = onAutoDownloadsChange)
            }

            SettingRow("Page navigation hints", "Show temporary tap-zone overlays") {
                Switch(checked = navHints, onCheckedChange = onNavHintsChange)
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Sync all from date...", style = MaterialTheme.typography.titleMedium)
                    Text("Sync uses your online session when logged in, and local packages otherwise. Only imports articles on or after this date.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    ExposedDropdownMenuBox(
                        expanded = authorMenuOpen,
                        onExpandedChange = { authorMenuOpen = it }
                    ) {
                        OutlinedTextField(
                            value = syncAuthorName,
                            onValueChange = {},
                            readOnly = true,
                            singleLine = true,
                            label = { Text("Author") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = authorMenuOpen) },
                            modifier = Modifier.fillMaxWidth().menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = authorMenuOpen,
                            onDismissRequest = { authorMenuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("All authors") },
                                onClick = { syncAuthorSlug = null; authorMenuOpen = false }
                            )
                            authors.forEach { (slug, name) ->
                                DropdownMenuItem(
                                    text = { Text(name) },
                                    onClick = { syncAuthorSlug = slug; authorMenuOpen = false }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = syncSinceDate, onValueChange = { syncSinceDate = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text("YYYY-MM-DD") })
                        Button(onClick = { showSyncDialog = true }) { Text("Sync") }
                    }
                    if (syncStatus.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            syncStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Remove old articles and bookmarks", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                    Text("Choose a cutoff date. Older local content will be removed after confirmation.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = cleanupDate, onValueChange = { cleanupDate = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text("YYYY-MM-DD") })
                        Button(onClick = { showCleanupDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Confirm") }
                    }
                }
            }
        }

        if (showSyncDialog) {
            AlertDialog(
                onDismissRequest = { showSyncDialog = false },
                title = { Text("Sync since $syncSinceDate") },
                text = { Text("Import articles from $syncAuthorName on or after $syncSinceDate?") },
                confirmButton = { TextButton(onClick = { onSyncSince(syncSinceDate, syncAuthorSlug); showSyncDialog = false }) { Text("Sync") } },
                dismissButton = { TextButton(onClick = { showSyncDialog = false }) { Text("Cancel") } }
            )
        }

        if (showCleanupDialog) {
            AlertDialog(
                onDismissRequest = { showCleanupDialog = false },
                title = { Text("Confirm deletion") },
                text = { Text("Remove all articles and bookmarks older than $cleanupDate? This cannot be undone.") },
                confirmButton = { TextButton(onClick = { onCleanup(cleanupDate); showCleanupDialog = false }) { Text("Confirm") } },
                dismissButton = { TextButton(onClick = { showCleanupDialog = false }) { Text("Cancel") } }
            )
        }
    }
}

@Composable
private fun SettingRow(title: String, description: String, trailing: @Composable () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}
