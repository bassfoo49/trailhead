package com.trailhead.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF2E7D32),
    secondary = Color(0xFFEF6C00),
    tertiary = Color(0xFF1565C0),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF66BB6A),
    secondary = Color(0xFFFFB74D),
    tertiary = Color(0xFF64B5F6),
)

/** Colors shared with the watch so a route looks the same on both. */
object TrailPalette {
    val Route = Color(0xFFFF9800)   // loaded GPX route (dashed orange)
    val Pin = Color(0xFFFFC107)
    val Start = Color(0xFF43A047)
    val End = Color(0xFFE53935)
}

@Composable
fun TrailheadTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
