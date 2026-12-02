package com.trailhead.app.ui.logbook

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.trailhead.app.ui.theme.TrailPalette
import com.trailhead.core.geo.BreadcrumbProjector
import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.model.TrackPoint
import com.trailhead.core.model.Waypoint

/** A quick vector sketch of the walked track with start, end and pins. The real map replaces it later. */
@Composable
fun RouteSketch(track: List<TrackPoint>, waypoints: List<Waypoint>, modifier: Modifier = Modifier) {
    val trackColor = MaterialTheme.colorScheme.primary
    Canvas(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        if (track.size < 2) return@Canvas
        val points = track.map { GeoPoint(it.latitude, it.longitude) } +
            waypoints.map { GeoPoint(it.latitude, it.longitude) }
        val projector = BreadcrumbProjector(points, size.width, size.height, 24.dp.toPx())

        val path = Path()
        track.forEachIndexed { i, p ->
            val pt = projector.project(p.latitude, p.longitude)
            if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
        }
        drawPath(
            path = path,
            color = trackColor,
            style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        waypoints.forEach { w ->
            val pt = projector.project(w.latitude, w.longitude)
            drawCircle(TrailPalette.Pin, radius = 5.dp.toPx(), center = Offset(pt.x, pt.y))
        }

        fun marker(p: TrackPoint, color: Color) {
            val pt = projector.project(p.latitude, p.longitude)
            val c = Offset(pt.x, pt.y)
            drawCircle(Color.White, radius = 8.dp.toPx(), center = c)
            drawCircle(color, radius = 5.dp.toPx(), center = c)
        }
        marker(track.first(), TrailPalette.Start)
        marker(track.last(), TrailPalette.End)
    }
}
