package com.sponsr.reader.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF7257D8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFECE4F8),
    secondary = Color(0xFF277A54),
    background = Color(0xFFF4F1EA),
    surface = Color(0xFFFFFDF7),
    surfaceVariant = Color(0xFFF1EADF),
    outline = Color(0xFFDED5C7),
    onBackground = Color(0xFF242119),
    onSurface = Color(0xFF242119),
    onSurfaceVariant = Color(0xFF71695B),
)

@Composable
fun SponsrReaderTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        content = content
    )
}
