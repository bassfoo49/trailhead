package com.trailhead.app.ui.logbook

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.trailhead.core.geo.ProfilePoint
import kotlin.math.max

/** Altitude against distance as a filled line chart. Axis captions are drawn by the caller. */
@Composable
fun ElevationChart(profile: List<ProfilePoint>, modifier: Modifier = Modifier, showCurrent: Boolean = false) {
    val lineColor = MaterialTheme.colorScheme.primary
    val fillColor = lineColor.copy(alpha = 0.18f)

    Canvas(modifier) {
        if (profile.size < 2) return@Canvas
        val minAlt = profile.minOf { it.altitudeM }
        val maxAlt = profile.maxOf { it.altitudeM }
        val span = max(maxAlt - minAlt, 10.0) // keeps a near-flat hike from looking like a cliff
        val maxDist = max(profile.last().distanceM, 1.0)
        val pad = 6.dp.toPx()

        fun x(distanceM: Double) = (distanceM / maxDist * size.width).toFloat()
        fun y(altitudeM: Double) = (pad + (1.0 - (altitudeM - minAlt) / span) * (size.height - 2 * pad)).toFloat()

        val line = Path().apply {
            profile.forEachIndexed { i, p ->
                if (i == 0) moveTo(x(p.distanceM), y(p.altitudeM)) else lineTo(x(p.distanceM), y(p.altitudeM))
            }
        }
        val area = Path().apply {
            addPath(line)
            lineTo(x(profile.last().distanceM), size.height)
            lineTo(x(profile.first().distanceM), size.height)
            close()
        }
        drawPath(area, fillColor)
        drawPath(line, lineColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (showCurrent) {
            val last = profile.last()
            val center = Offset(x(last.distanceM), y(last.altitudeM))
            drawCircle(Color.White, radius = 7.dp.toPx(), center = center)
            drawCircle(lineColor, radius = 4.5.dp.toPx(), center = center)
        }
    }
}
