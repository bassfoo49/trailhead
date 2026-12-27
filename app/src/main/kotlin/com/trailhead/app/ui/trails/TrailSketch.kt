package com.trailhead.app.ui.trails

import androidx.compose.ui.graphics.Color
import com.trailhead.core.catalog.ContextRole

/** Colours for the four roles. The roles also differ in line style, so the drawing does not rely on colour alone. */
internal object ContextStyle {
    val Page = Color(0xFFD81B60)      // the page trail: the same magenta the Hike map uses for a previewed trail
    val Direct = Color(0xFF00897B)    // shares a mapped junction with the page trail
    val Second = Color(0xFF4DB6AC)    // one step further, dashed
    val Nearby = Color(0xFF9E9E9E)    // no mapped junction, dimmed
    val Focus = Color(0xFFFF6F00)     // the trail that is highlighted

    fun colorOf(role: ContextRole): Color = when (role) {
        ContextRole.SELECTED -> Page
        ContextRole.DIRECT -> Direct
        ContextRole.SECOND_RING -> Second
        ContextRole.NEARBY -> Nearby
    }
}
