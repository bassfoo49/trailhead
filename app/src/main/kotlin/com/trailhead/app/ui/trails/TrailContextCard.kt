package com.trailhead.app.ui.trails

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailhead.app.routing.RoutingDatabase
import com.trailhead.app.ui.map.PlanGuide
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.trailhead.core.catalog.Connection
import com.trailhead.core.catalog.ContextRole
import com.trailhead.core.catalog.ContextText
import com.trailhead.core.catalog.ContextTrail
import com.trailhead.core.catalog.ContextWindow
import com.trailhead.core.catalog.TrailContext
import com.trailhead.core.catalog.TrailPage
import com.trailhead.core.catalog.TrailRecord
import com.trailhead.core.geo.GeoPoint

/**
 * "What can I do from here?" The page trail with the trails around it kept in view. Selecting a trail (in the drawing,
 * the legend, or the Connects to list) only highlights it; [onOpen] is the only thing that navigates.
 *
 * @param context null while the view is being built
 * @param outsideConnection a connecting trail the user selected whose junction is outside the current view
 */
@Composable
fun TrailContextCard(
    context: TrailContext?,
    marginIndex: Int,
    onMarginChange: (Int) -> Unit,
    focusUid: String?,
    onFocusChange: (String?) -> Unit,
    outsideConnection: Connection?,
    onOpen: (TrailRecord, GeoPoint?) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (context == null) {
                Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                return@Column
            }
            context.reach?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (context.overview) {
                Text(
                    "Open this trail from a connecting trail, or set a place, to see what is around it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            var expanded by rememberSaveable { mutableStateOf(false) }
            ContextMap(context, focusUid, onFocusChange, Modifier.fillMaxWidth().height(if (expanded) 480.dp else 240.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Smaller map" else "Larger map") }
                val database by RoutingDatabase.status.collectAsStateWithLifecycle()
                if (database.installed != null) {
                    OutlinedButton(onClick = {
                        PlanGuide.lines = context.trails.firstOrNull { it.role == ContextRole.SELECTED }?.lines.orEmpty()
                        RoutingDatabase.setPlanning(true)
                    }) { Text("Plan here") }
                }
            }
            Legend(context, focusUid, onFocusChange)
            if (context.moreSecondRing > 0) Note("+${context.moreSecondRing} more second-ring trails are not drawn.")
            if (context.moreNearby > 0) Note("${context.moreNearby} more nearby trails are not drawn.")
            if (context.count(ContextRole.NEARBY) > 0 || context.count(ContextRole.DIRECT) == 0) {
                Note("Grey lines have no mapped junction with this trail. They may still cross or run beside it.")
            }

            val focus = context.find(focusUid)
            when {
                focus != null -> FocusPanel(
                    name = focus.trail.name,
                    length = TrailPage.lengthLabel(focus.trail.lengthMiles),
                    relationship = ContextText.relationship(focus),
                    onOpen = if (focus.role == ContextRole.SELECTED) null else ({ onOpen(focus.trail, focus.anchor) }),
                    onClear = { onFocusChange(null) },
                )
                outsideConnection != null -> FocusPanel(
                    name = outsideConnection.other.name,
                    length = TrailPage.lengthLabel(outsideConnection.other.lengthMiles),
                    relationship = ContextText.OUTSIDE_VIEW,
                    onOpen = { onOpen(outsideConnection.other, outsideConnection.anchor) },
                    onClear = { onFocusChange(null) },
                )
            }

            if (!context.overview) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "View: ${ContextWindow.marginLabel(context.marginMiles)} around " + if (context.anchored) "the junction" else "the trail",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { onMarginChange(marginIndex - 1) }, enabled = marginIndex > 0) { Text("Closer") }
                    TextButton(onClick = { onMarginChange(marginIndex + 1) }, enabled = marginIndex < ContextWindow.MARGIN_STEPS.size - 1) { Text("Wider") }
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Legend(context: TrailContext, focusUid: String?, onFocus: (String?) -> Unit) {
    val named = context.trails.filter { it.role != ContextRole.NEARBY }
    val nearby = context.count(ContextRole.NEARBY)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(named, key = { it.trail.uid }) { t: ContextTrail ->
            LegendChip(
                label = t.trail.name,
                color = ContextStyle.colorOf(t.role),
                dashed = t.role == ContextRole.SECOND_RING,
                selected = t.trail.uid == focusUid,
                onClick = { onFocus(if (t.trail.uid == focusUid) null else t.trail.uid) },
            )
        }
        if (nearby > 0) {
            item { LegendChip("$nearby nearby", ContextStyle.Nearby, dashed = false, selected = false, onClick = null) }
        }
    }
}

@Composable
private fun LegendChip(label: String, color: Color, dashed: Boolean, selected: Boolean, onClick: (() -> Unit)?) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = if (selected) BorderStroke(2.dp, ContextStyle.Focus) else null,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(width = 18.dp, height = 8.dp)) {
                drawLine(
                    color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 3.dp.toPx(),
                    pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null,
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 170.dp))
        }
    }
}

/** What is known about the highlighted trail, and the one way to leave this page for its own. */
@Composable
private fun FocusPanel(name: String, length: String, relationship: String, onOpen: (() -> Unit)?, onClear: () -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text("$length trail network length", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(relationship, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onOpen != null) OutlinedButton(onClick = onOpen) { Text("Open page") }
                TextButton(onClick = onClear) { Text("Clear") }
            }
        }
    }
}
