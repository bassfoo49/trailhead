package com.trailhead.app.ui.trails

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.trailhead.core.catalog.ContextRole
import com.trailhead.core.catalog.TrailContext
import com.trailhead.core.geo.BreadcrumbProjector
import com.trailhead.core.geo.GeoPoint
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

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

/** The view projected onto a canvas of a given size, so it can be drawn and tapped. */
internal class ContextScene(val context: TrailContext, val width: Float, val height: Float, padding: Float) {
    class Shape(val uid: String, val role: ContextRole, val lines: List<FloatArray>) {
        /** Distance in pixels from a point to the nearest part of this trail. */
        fun distanceTo(x: Float, y: Float): Float {
            var best = Float.MAX_VALUE
            for (line in lines) {
                var i = 0
                while (i + 3 < line.size) {
                    best = min(best, segmentDistance(x, y, line[i], line[i + 1], line[i + 2], line[i + 3]))
                    i += 2
                }
            }
            return best
        }
    }

    private val window = context.window
    private val projector = BreadcrumbProjector(
        listOf(GeoPoint(window.south, window.west), GeoPoint(window.north, window.east)), width, height, padding,
    )

    val shapes: List<Shape> = context.trails.map { trail ->
        Shape(
            trail.trail.uid, trail.role,
            trail.lines.map { part ->
                FloatArray(part.size * 2).also { out ->
                    part.forEachIndexed { i, p ->
                        val pt = projector.project(p.lat, p.lon)
                        out[2 * i] = pt.x
                        out[2 * i + 1] = pt.y
                    }
                }
            },
        )
    }

    /** x, y and whether the junction is with the page trail. */
    val junctions: List<Triple<Float, Float, Boolean>> = context.junctions.map { j ->
        val pt = projector.project(j.point.lat, j.point.lon)
        Triple(pt.x, pt.y, j.withPage)
    }

    val pixelsPerMile: Float = run {
        val lat = (window.south + window.north) / 2
        val lon = (window.west + window.east) / 2
        val a = projector.project(lat, lon)
        val b = projector.project(lat, lon + 1.0 / (69.172 * cos(Math.toRadians(lat)).coerceAtLeast(0.01)))
        abs(b.x - a.x)
    }

    /** The trail under a tap, if one is within [radius] pixels. The nearest wins; on a tie the page trail, then direct ones. */
    fun hit(x: Float, y: Float, radius: Float): String? {
        var best: Shape? = null
        var bestDistance = Float.MAX_VALUE
        for (shape in shapes) {
            val d = shape.distanceTo(x, y)
            if (d > radius) continue
            if (d < bestDistance || (d == bestDistance && shape.role.ordinal < (best?.role?.ordinal ?: Int.MAX_VALUE))) {
                best = shape
                bestDistance = d
            }
        }
        return best?.uid
    }

    companion object {
        private val NICE_MILES = listOf(0.05, 0.1, 0.25, 0.5, 1.0, 2.0, 5.0)

        /** A round number of miles for the scale bar, and its length in pixels; null if the view is too small to show one. */
        fun scaleBar(pixelsPerMile: Float, width: Float): Pair<Double, Float>? {
            val miles = NICE_MILES.lastOrNull { it * pixelsPerMile <= width * 0.3f } ?: return null
            return miles to (miles * pixelsPerMile).toFloat()
        }

        fun scaleLabel(miles: Double): String = (if (miles % 1.0 == 0.0) miles.toInt().toString() else miles.toString()) + " mi"
    }
}

private fun segmentDistance(px: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
    val dx = x2 - x1
    val dy = y2 - y1
    val lengthSquared = dx * dx + dy * dy
    if (lengthSquared == 0f) return hypot(px - x1, py - y1)
    val t = (((px - x1) * dx + (py - y1) * dy) / lengthSquared).coerceIn(0f, 1f)
    return hypot(px - (x1 + t * dx), py - (y1 + t * dy))
}

/**
 * A flat drawing of the view: the page trail, the trails it meets, one step further (dashed) and nearby lines (dimmed),
 * with junction dots, a scale bar and a north arrow (north is always up). Tapping a line selects that trail; tapping
 * empty ground clears the selection. There is no map underneath, which keeps it cheap and fully offline.
 */
@Composable
fun TrailContextCanvas(
    context: TrailContext,
    focusUid: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnSelect by rememberUpdatedState(onSelect)
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val padding = with(density) { 18.dp.toPx() }
        val hitRadius = with(density) { 24.dp.toPx() }
        val scene = remember(context, widthPx, heightPx) { ContextScene(context, widthPx, heightPx, padding) }
        val scale = remember(scene) { ContextScene.scaleBar(scene.pixelsPerMile, widthPx) }

        Canvas(
            Modifier.fillMaxSize().clipToBounds().pointerInput(scene) {
                detectTapGestures { tap -> currentOnSelect(scene.hit(tap.x, tap.y, hitRadius)) }
            },
        ) {
            drawScene(scene, focusUid, scale)
        }
        scale?.let {
            Text(
                ContextScene.scaleLabel(it.first),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 18.dp, bottom = 22.dp),
            )
        }
        Text(
            "N",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 22.dp, top = 6.dp),
        )
    }
}

private fun DrawScope.drawScene(scene: ContextScene, focusUid: String?, scale: Pair<Double, Float>?) {
    // Back to front: nearby, then second ring, then direct, then the page trail, and the highlighted trail on top.
    for (role in listOf(ContextRole.NEARBY, ContextRole.SECOND_RING, ContextRole.DIRECT, ContextRole.SELECTED)) {
        for (shape in scene.shapes) if (shape.role == role && shape.uid != focusUid) drawShape(shape, focused = false)
    }
    scene.shapes.firstOrNull { it.uid == focusUid && it.role != ContextRole.SELECTED }?.let { drawShape(it, focused = true) }

    for ((x, y, withPage) in scene.junctions) {
        val radius = (if (withPage) 6.dp else 4.dp).toPx()
        val ring = if (withPage) ContextStyle.Page else ContextStyle.Direct
        drawCircle(Color.White, radius = radius, center = Offset(x, y))
        drawCircle(ring, radius = radius, center = Offset(x, y), style = Stroke(width = 1.5.dp.toPx()))
    }

    val ink = Color(0xFF424242)
    scale?.let { (_, pixels) ->
        val y = scene.height - 14.dp.toPx()
        val x = 18.dp.toPx()
        drawLine(ink, Offset(x, y), Offset(x + pixels, y), strokeWidth = 2.dp.toPx())
        drawLine(ink, Offset(x, y - 4.dp.toPx()), Offset(x, y + 4.dp.toPx()), strokeWidth = 2.dp.toPx())
        drawLine(ink, Offset(x + pixels, y - 4.dp.toPx()), Offset(x + pixels, y + 4.dp.toPx()), strokeWidth = 2.dp.toPx())
    }
    // North arrow, top right (north is always up).
    val tipX = scene.width - 28.dp.toPx()
    val arrow = Path().apply {
        moveTo(tipX, 26.dp.toPx())
        lineTo(tipX - 5.dp.toPx(), 38.dp.toPx())
        lineTo(tipX + 5.dp.toPx(), 38.dp.toPx())
        close()
    }
    drawPath(arrow, ink)
}

private fun DrawScope.drawShape(shape: ContextScene.Shape, focused: Boolean) {
    val path = Path()
    for (line in shape.lines) {
        var i = 0
        while (i + 1 < line.size) {
            if (i == 0) path.moveTo(line[i], line[i + 1]) else path.lineTo(line[i], line[i + 1])
            i += 2
        }
    }
    val base = when (shape.role) {
        ContextRole.SELECTED -> 4.dp
        ContextRole.DIRECT -> 3.dp
        ContextRole.SECOND_RING -> 2.dp
        ContextRole.NEARBY -> 1.5.dp
    }.toPx()
    val color = if (focused) ContextStyle.Focus else ContextStyle.colorOf(shape.role)
    val alpha = if (shape.role == ContextRole.NEARBY && !focused) 0.6f else 1f
    val dash = if (shape.role == ContextRole.SECOND_RING && !focused) {
        PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 6.dp.toPx()))
    } else {
        null
    }
    val width = if (focused) max(base, 3.dp.toPx()) + 1.dp.toPx() else base
    if (focused || shape.role == ContextRole.SELECTED) {
        drawPath(path, Color.White, alpha = 0.9f, style = Stroke(width + 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    drawPath(path, color, alpha = alpha, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
}
