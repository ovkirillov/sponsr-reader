package com.sponsr.reader.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.takeOrElse

/**
 * Fixed height of a two-line-title list row, derived from the current type scale and
 * the system font scale. Article/recent rows use this so a WHOLE number of cards always
 * fits the available height — on any screen size or pixel density (dp already normalises
 * pixel pitch; toDp() folds in the user's font-size setting).
 */
@Composable
fun listRowHeight(verticalPadding: Dp = 20.dp): Dp {
    val t = MaterialTheme.typography
    val titleLh = t.bodyLarge.lineHeight.takeOrElse { t.bodyLarge.fontSize }
    val metaLh = t.bodySmall.lineHeight.takeOrElse { t.bodySmall.fontSize }
    return with(LocalDensity.current) {
        titleLh.toDp() * 2 + metaLh.toDp() + verticalPadding + 6.dp
    }
}

/**
 * Prominent back button for the top bar. A plain "‹" TextButton was nearly invisible
 * on the e-ink panel, so use a filled tonal circle with a bold large arrow.
 */
@Composable
fun BackButton(onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        modifier = Modifier.size(44.dp)
    ) {
        Text("←", fontSize = 24.sp, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
    }
}
