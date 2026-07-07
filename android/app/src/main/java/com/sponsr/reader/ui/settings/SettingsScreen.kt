package com.sponsr.reader.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sponsr.reader.ui.LocalStrings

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
    onNavHintsChange: (Boolean) -> Unit,
    language: String,
    onLanguageChange: (String) -> Unit,
    displayProfile: String,
    onProfileClick: () -> Unit,
    onHelpClick: () -> Unit
) {
    val s = LocalStrings.current
    var cleanupDate by remember { mutableStateOf("2026-01-01") }
    var syncSinceDate by remember { mutableStateOf("2026-05-01") }
    var showCleanupDialog by remember { mutableStateOf(false) }
    var showSyncDialog by remember { mutableStateOf(false) }
    // null = all authors
    var syncAuthorSlug by remember { mutableStateOf<String?>(null) }
    var authorMenuOpen by remember { mutableStateOf(false) }
    val syncAuthorName = authors.find { it.first == syncAuthorSlug }?.second ?: s.allAuthors

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.settings) },
                navigationIcon = { com.sponsr.reader.ui.BackButton(onBackClick) },
                actions = { TextButton(onClick = onHelpClick) { Text(s.help) } }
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
            Card(
                elevation = CardDefaults.cardElevation(0.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(s.account, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (isLoggedIn) s.loggedIn else s.notLoggedIn,
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Button(onClick = onLoginClick) {
                            Text(if (isLoggedIn) s.reLogin else s.login)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (isLoggedIn) s.sessionNote else s.loginRequiredNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SettingRow(s.interfaceLanguage, s.interfaceLanguageDesc) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(onClick = { onLanguageChange("ru") }, selected = language == "ru", label = { Text("RU") })
                    FilterChip(onClick = { onLanguageChange("en") }, selected = language == "en", label = { Text("EN") })
                }
            }

            SettingRow(s.displayProfile, s.displayProfileDesc) {
                OutlinedButton(onClick = onProfileClick) { Text(displayProfile) }
            }

            SettingRow(s.autoDownloads, s.autoDownloadsDesc) {
                Switch(checked = autoDownloads, onCheckedChange = onAutoDownloadsChange)
            }

            SettingRow(s.pageHints, s.pageHintsDesc) {
                Switch(checked = navHints, onCheckedChange = onNavHintsChange)
            }

            Card(
                elevation = CardDefaults.cardElevation(0.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(s.syncAllFrom, style = MaterialTheme.typography.titleMedium)
                    Text(s.syncAllFromDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                            label = { Text(s.author) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = authorMenuOpen) },
                            modifier = Modifier.fillMaxWidth().menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = authorMenuOpen,
                            onDismissRequest = { authorMenuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(s.allAuthors) },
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
                        OutlinedTextField(value = syncSinceDate, onValueChange = { syncSinceDate = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text(s.ymd) })
                        Button(onClick = { showSyncDialog = true }) { Text(s.sync) }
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

            Card(
                elevation = CardDefaults.cardElevation(0.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(s.removeOld, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                    Text(s.removeOldDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = cleanupDate, onValueChange = { cleanupDate = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text(s.ymd) })
                        Button(onClick = { showCleanupDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text(s.confirm) }
                    }
                }
            }
        }

        if (showSyncDialog) {
            AlertDialog(
                onDismissRequest = { showSyncDialog = false },
                // Prominent + flat: a denser tinted background stands out from the page,
                // with no tonal shadow (shadows look like gradients on the Kaleido panel).
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 0.dp,
                title = { Text(s.syncSinceTitle(syncSinceDate), style = MaterialTheme.typography.titleLarge) },
                text = { Text(s.syncSinceText(syncAuthorName, syncSinceDate), style = MaterialTheme.typography.bodyLarge) },
                confirmButton = {
                    Button(onClick = { onSyncSince(syncSinceDate, syncAuthorSlug); showSyncDialog = false }) { Text(s.sync) }
                },
                dismissButton = { TextButton(onClick = { showSyncDialog = false }) { Text(s.cancel) } }
            )
        }

        if (showCleanupDialog) {
            AlertDialog(
                onDismissRequest = { showCleanupDialog = false },
                title = { Text(s.confirmDeletion) },
                text = { Text(s.cleanupText(cleanupDate)) },
                confirmButton = { TextButton(onClick = { onCleanup(cleanupDate); showCleanupDialog = false }) { Text(s.confirm) } },
                dismissButton = { TextButton(onClick = { showCleanupDialog = false }) { Text(s.cancel) } }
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
