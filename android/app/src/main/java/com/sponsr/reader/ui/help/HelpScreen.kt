package com.sponsr.reader.ui.help

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sponsr.reader.BuildConfig
import com.sponsr.reader.ui.LocalStrings

/**
 * Help & About: app name, version + build date, and a diagram of the reading-page
 * tap zones (top = previous page, middle = next page, bottom band = actions menu).
 * Flat, e-ink-friendly (no shadows/gradients).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(onBackClick: () -> Unit) {
    val s = LocalStrings.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.helpTitle) },
                navigationIcon = { TextButton(onClick = onBackClick) { Text("‹") } }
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
            Text("SponsrReader", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(s.aboutText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Card(
                elevation = CardDefaults.cardElevation(0.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    InfoRow(s.versionLabel, "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    InfoRow(s.built, BuildConfig.BUILD_DATE)
                }
            }

            Text(s.tapZonesTitle, style = MaterialTheme.typography.titleMedium)
            Text(s.zonesNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            // Scaled schematic of the reader page: 28% prev / 42% next / bottom actions band,
            // matching the real tap zones in ReaderScreen.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ZoneBox(s.hintPrevPage, Color(0x337257D8), 0.28f)
                ZoneBox(s.hintNextPage, Color(0x337257D8), 0.42f)
                ZoneBox(s.hintActions, Color(0x33277A54), 0.30f)
            }
        }
    }
}

@Composable
private fun ColumnScope.ZoneBox(label: String, color: Color, weight: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .weight(weight)
            .background(color, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.Medium)
    }
}
