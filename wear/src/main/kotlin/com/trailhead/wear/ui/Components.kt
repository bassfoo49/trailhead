package com.trailhead.wear.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import com.trailhead.core.model.TrackPoint
import com.trailhead.core.model.Waypoint
import com.trailhead.core.geo.BreadcrumbProjector
import com.trailhead.core.geo.GeoPoint

/** Layout was tuned for a ~192 dp round screen (Galaxy Watch 40 mm); larger watches scale up. */
@Composable
fun uiScale(): Float {
    val h = LocalConfiguration.current.screenHeightDp
    return (h / 192f).coerceIn(0.85f, 1.35f)
}

/** Tabular figures so changing digits don't make the HUD jitter. */
val NumStyle = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun StatBlock(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    valueColor: Color = TrailColors.White,
    valueSizeSp: Float = 20f,
) {
    val s = uiScale()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            color = valueColor,
            fontSize = (valueSizeSp * s).sp,
            fontWeight = FontWeight.Bold,
            style = NumStyle,
            maxLines = 1,
        )
        Text(
            text = label,
            color = TrailColors.Dim,
            fontSize = (9f * s).sp,
            letterSpacing = 0.8.sp,
            maxLines = 1,
        )
    }
}

@Composable
fun PillButton(
    text: String,
    background: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    textSizeSp: Float = 13f,
) {
    val s = uiScale()
    Box(
        modifier = modifier
            .height((36f * s).dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(background)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = contentColor,
            fontSize = (textSizeSp * s).sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            maxLines = 1,
        )
    }
}

/** Press-and-hold safeguard: fills while held, fires only when the hold completes. */
@Composable
fun HoldToConfirmButton(
    text: String,
    color: Color,
    onConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    holdMs: Int = 1500,
) {
    val s = uiScale()
    val haptic = LocalHapticFeedback.current
    val progress = remember { Animatable(0f) }
    var pressed by remember { mutableStateOf(false) }
    val latestOnConfirmed by rememberUpdatedState(onConfirmed)
    val shape = RoundedCornerShape(percent = 50)

    LaunchedEffect(pressed) {
        if (pressed) {
            progress.animateTo(1f, tween(durationMillis = holdMs, easing = LinearEasing))
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            latestOnConfirmed()
            pressed = false
        } else {
            progress.snapTo(0f)
        }
    }

    Box(
        modifier = modifier
            .height((34f * s).dp)
            .border(2.dp, color, shape)
            .clip(shape)
            .drawBehind {
                drawRect(color.copy(alpha = 0.45f), size = Size(size.width * progress.value, size.height))
            }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    pressed = true
                    tryAwaitRelease()
                    pressed = false
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = TrailColors.White,
            fontSize = (10.5f * s).sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.3.sp,
            maxLines = 1,
        )
    }
}

/** Vector breadcrumb: dashed orange route, solid neon-green walked track, amber pins, blue head. */
@Composable
fun BreadcrumbCanvas(
    route: List<TrackPoint>,
    track: List<TrackPoint>,
    waypoints: List<Waypoint>,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val all = route.map { GeoPoint(it.latitude, it.longitude) } +
            track.map { GeoPoint(it.latitude, it.longitude) }
        if (all.isEmpty()) return@Canvas
        val projector = BreadcrumbProjector(all, size.width, size.height, 8.dp.toPx())

        fun pathOf(points: List<TrackPoint>): Path = Path().apply {
            points.forEachIndexed { i, p ->
                val pt = projector.project(p.latitude, p.longitude)
                if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
            }
        }

        if (route.size > 1) {
            drawPath(
                path = pathOf(route),
                color = TrailColors.Orange,
                style = Stroke(
                    width = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(9.dp.toPx(), 6.dp.toPx())),
                ),
            )
        }
        if (track.size > 1) {
            drawPath(
                path = pathOf(track),
                color = TrailColors.NeonGreen,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        waypoints.forEach { w ->
            val pt = projector.project(w.latitude, w.longitude)
            drawCircle(TrailColors.Amber, radius = 3.dp.toPx(), center = Offset(pt.x, pt.y))
        }
        track.lastOrNull()?.let { head ->
            val pt = projector.project(head.latitude, head.longitude)
            val c = Offset(pt.x, pt.y)
            drawCircle(Color.White, radius = 5.dp.toPx(), center = c)
            drawCircle(TrailColors.Blue, radius = 3.dp.toPx(), center = c)
        }
    }
}

@Composable
fun PageDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            val base = if (i == count - 1) TrailColors.Red else TrailColors.White // last page = SOS
            val isCurrent = i == current
            Box(
                Modifier
                    .size(if (isCurrent) 7.dp else 5.dp)
                    .clip(CircleShape)
                    .background(base.copy(alpha = if (isCurrent) 1f else 0.4f))
            )
        }
    }
}
