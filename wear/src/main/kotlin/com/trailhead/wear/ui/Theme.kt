package com.trailhead.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme

/** Pure-black AMOLED palette; every foreground color is chosen for contrast on #000000. */
object TrailColors {
    val Black = Color(0xFF000000)
    val White = Color(0xFFFFFFFF)
    val Dim = Color(0xFFB0B0B0)
    val NeonGreen = Color(0xFF39FF14)
    val Orange = Color(0xFFFF9800)
    val Amber = Color(0xFFFFC107)
    val Red = Color(0xFFFF3B30)
    val Blue = Color(0xFF2979FF)
}

@Composable
fun TrailTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colors = Colors(
            primary = TrailColors.Orange,
            background = TrailColors.Black,
            surface = TrailColors.Black,
            onBackground = TrailColors.White,
            onSurface = TrailColors.White,
            error = TrailColors.Red,
        ),
        content = content,
    )
}
