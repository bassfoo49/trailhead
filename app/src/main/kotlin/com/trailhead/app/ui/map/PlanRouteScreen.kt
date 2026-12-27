package com.trailhead.app.ui.map

import androidx.compose.foundation.layout.height
import com.trailhead.core.network.PlanDraft
import android.graphics.Color
import android.graphics.RectF
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailhead.app.routes.RouteRepository
import com.trailhead.app.routing.RoutingDatabase
import com.trailhead.app.ui.common.Fmt
import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.MapArea
import com.trailhead.core.model.RoutePoint
import com.trailhead.core.network.AddResult
import com.trailhead.core.network.Confirm
import com.trailhead.core.network.NetworkSegment
import com.trailhead.core.network.Refusal
import com.trailhead.core.network.RoutePlan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.util.UUID

/** Below this zoom too many segments would be in view to draw or tap. To be tuned on a phone. */
private const val MIN_ZOOM = 13.0

private enum class Trim { START, END }

/** Plan mode: tap connected segments of the network to build a route. */
@Composable
fun PlanRouteScreen(onClose: () -> Unit, embedded: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mapView = rememberMapViewWithLifecycle()
    val database by RoutingDatabase.status.collectAsStateWithLifecycle()
    val focus by MapFocus.current.collectAsStateWithLifecycle()
    val version = database.installed?.databaseVersion.orEmpty()
    remember { PlanSession.load(context) }
    val draft = PlanSession.draft?.takeIf { it.networkVersion == version } ?: PlanDraft(version)
    val plan = remember(draft) { draft.plan }

    fun change(next: RoutePlan) = PlanSession.update(context, draft.push(next))

    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var moves by remember { mutableIntStateOf(0) }
    var segments by remember { mutableStateOf(emptyMap<String, NetworkSegment>()) }
    var hint by remember { mutableStateOf("Tap a path to start") }
    var choices by remember { mutableStateOf(emptyList<String>()) }
    // Numbered, so tapping the same path twice counts twice (backtracking).
    var tap by remember { mutableStateOf(Tap()) }
    var trim by remember { mutableStateOf<Trim?>(null) }
    var asking by remember { mutableStateOf<Pair<String, Set<Confirm>>?>(null) }
    var naming by remember { mutableStateOf<String?>(null) }

    // Back leaves full screen first, then closes the planner.
    BackHandler {
        if (!embedded && !PlanSession.fromTrailPage) PlanSession.fullScreen = false else onClose()
    }

    DisposableEffect(mapView) {
        mapView.keepTouchesFromParents() // inside Trails the page scrolls
        mapView.getMapAsync { m ->
            val guide = PlanSession.guide.firstOrNull()?.firstOrNull()
            val f = MapFocus.current.value
            m.cameraPosition = PlanSession.camera ?: when {
                guide != null -> CameraPosition.Builder().target(LatLng(guide.lat, guide.lon)).zoom(MIN_ZOOM + 0.5).build()
                f != null -> CameraPosition.Builder().target(LatLng(f.lat, f.lon)).zoom(MIN_ZOOM + 0.5).build()
                else -> MapViewport.camera
                    ?: CameraPosition.Builder().target(LatLng(47.3, -120.5)).zoom(6.0).build()
            }
            m.addOnCameraIdleListener {
                PlanSession.camera = m.cameraPosition
                MapViewport.camera = m.cameraPosition
                moves++
            }
            m.addOnMapClickListener { at ->
                val p = m.projection.toScreenLocation(at)
                val r = 24f * context.resources.displayMetrics.density / 2
                val ids = m.queryRenderedFeatures(
                    RectF(p.x - r, p.y - r, p.x + r, p.y + r), "net-other", "net-next", "net-blocked", "net-connector",
                ).mapNotNull { it.getStringProperty("id") }.distinct()
                tap = Tap(tap.count + 1, ids, at.latitude, at.longitude)
                true
            }
            m.setStyle(Style.Builder().fromUri(MapViewport.layer.styleUri)) {
                install(it)
                style = it
                moves++
            }
            map = m
        }
        onDispose { }
    }

    LaunchedEffect(map, moves) {
        val m = map ?: return@LaunchedEffect
        delay(250L)
        if (m.cameraPosition.zoom < MIN_ZOOM) {
            segments = emptyMap()
            hint = "Zoom in to see paths"
            return@LaunchedEffect
        }
        val b = m.projection.visibleRegion.latLngBounds
        val area = MapArea(b.latitudeSouth, b.longitudeWest, b.latitudeNorth, b.longitudeEast)
        runCatching { withContext(Dispatchers.IO) { RoutingDatabase.segments(context, area) } }
            .onSuccess { found ->
                segments = found.associateBy { it.id }
                hint = when {
                    found.isEmpty() -> "No paths here in this database"
                    found.size >= 1500 -> "Zoom in to see every path"
                    else -> "Green paths continue your route"
                }
            }
            .onFailure { hint = "Could not read the database: ${it.message}" }
    }

    fun add(id: String, confirmed: Set<Confirm> = emptySet()) {
        val segment = segments[id] ?: return
        val tapM = segment.locate(tap.lat, tap.lon).first
        when (val result = plan.add(segment, confirmed, tapM)) {
            is AddResult.NeedsConfirmation -> asking = id to confirmed
            is AddResult.Added -> {
                change(result.plan)
                hint = if (result.plan.legs.last().againstOneway) "Added. This is one-way for walkers." else "Added"
            }
            is AddResult.Refused -> hint = when (result.reason) {
                Refusal.ONLY_AT_START -> "That joins the start. Tap Reverse first."
            }
        }
    }

    // A tap on one path adds it; a tap near several asks which.
    LaunchedEffect(tap) {
        val ids = tap.ids
        val mode = trim
        if (tap.count == 0) return@LaunchedEffect
        if (mode != null) {
            // Only the first or last stretch of the route can be trimmed.
            val leg = if (mode == Trim.START) plan.legs.firstOrNull() else plan.legs.lastOrNull()
            val (m, offM) = leg?.segment?.locate(tap.lat, tap.lon) ?: return@LaunchedEffect
            val moved = if (offM > 60.0) null else if (mode == Trim.START) plan.startAt(m) else plan.endAt(m)
            if (moved == null) {
                hint = "Tap on the ${if (mode == Trim.START) "first" else "last"} stretch of your route"
            } else {
                change(moved)
                trim = null
                hint = if (mode == Trim.START) "Start moved" else "End moved"
            }
        } else if (ids.size == 1) {
            add(ids.single())
        } else if (ids.size > 1) {
            choices = ids
        }
    }

    LaunchedEffect(style, segments, plan) {
        val s = style ?: return@LaunchedEffect
        val (connectors, mapped) = segments.values.partition { it.connectorSource != null }
        val (blocked, open) = mapped.partition { it.access != "allowed" && it.access != "unknown" }
        s.set("net-connector", connectors.map { line(it.points, it.id) })
        val (next, other) = open.partition { plan.continues(it) }
        s.set("net-other", other.map { line(it.points, it.id) })
        s.set("net-next", next.map { line(it.points, it.id) })
        s.set("net-blocked", blocked.map { line(it.points, it.id) })
        val route = plan.toSavedRoute("plan", "plan", 0)
        s.set("net-plan", route?.sections().orEmpty().map { line(it, "plan") })
        s.set("net-prohibited", plan.legs.filter { it.prohibited }.map { line(it.points, "plan") })
        s.set("net-end", listOfNotNull(plan.endPoint?.let { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) }))
    }

    // The catalog's line is only a faint guide, and cannot be tapped.
    LaunchedEffect(style, focus) {
        style?.set("net-catalog", PlanSession.guide.ifEmpty { focus?.lines.orEmpty() }.filter { it.size >= 2 }.map { part ->
            Feature.fromGeometry(LineString.fromLngLats(part.map { Point.fromLngLat(it.lon, it.lat) }))
        })
    }

    if (choices.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { choices = emptyList() },
            title = { Text("Which path?") },
            text = {
                Column {
                    choices.take(6).mapNotNull { segments[it] }.forEach { s ->
                        TextButton(onClick = { choices = emptyList(); add(s.id) }) {
                            val next = if (plan.continues(s)) ", continues" else ""
                            val kind = if (s.connectorSource != null) "Connector: " else ""
                            Text("$kind${s.name ?: s.highway}, ${Fmt.miles(s.lengthM)}, access ${s.access}$next")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choices = emptyList() }) { Text("Cancel") } },
        )
    }

    asking?.let { (id, confirmed) ->
        val segment = segments[id]
        val result = segment?.let { plan.add(it, confirmed) }
        if (result is AddResult.NeedsConfirmation) {
            val step = result.missing.first()
            val (title, body, button) = when (step) {
                Confirm.PROHIBITED -> Triple(
                    "Access is prohibited",
                    "The map data says walking is not allowed here. Including it does not give you permission and does not make it safe.",
                    "Include Prohibited Segment",
                )
                Confirm.RESTRICTED -> Triple(
                    "Access is ${segment.access}",
                    "Use of this path is limited. Check the rules before you go.",
                    "Include this path",
                )
                Confirm.CONNECTOR -> Triple(
                    "Unverified connector",
                    "${segment.connectorSource}. It was reviewed for the map but has not been verified on the ground. " +
                        "Access is ${segment.access}, which is not permission.",
                    "Include connector",
                )
                Confirm.DISCONNECTED -> Triple(
                    "Not connected",
                    "This path does not join the end of your route. A gap will stay in the route, with no directions across it.",
                    "Add Anyway",
                )
            }
            AlertDialog(
                onDismissRequest = { asking = null },
                title = { Text(title) },
                text = { Text(body) },
                confirmButton = { TextButton(onClick = { asking = null; add(id, confirmed + step) }) { Text(button) } },
                dismissButton = { TextButton(onClick = { asking = null }) { Text("Cancel") } },
            )
        }
    }

    naming?.let { name ->
        AlertDialog(
            onDismissRequest = { naming = null },
            title = { Text("Name this route") },
            text = { OutlinedTextField(value = name, onValueChange = { naming = it }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    naming = null
                    val route = plan.toSavedRoute(UUID.randomUUID().toString(), name.trim(), System.currentTimeMillis())
                        ?: return@TextButton
                    scope.launch {
                        runCatching { RouteRepository.add(context, route) }
                            .onSuccess {
                                PlanSession.update(context, null)
                                Toast.makeText(context, "Saved to My routes", Toast.LENGTH_SHORT).show()
                                onClose()
                            }
                            .onFailure { hint = "Could not save: ${it.message}" }
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { naming = null }) { Text("Cancel") } },
        )
    }

    Surface(if (embedded) Modifier.fillMaxWidth() else Modifier.fillMaxSize()) {
        Column(if (embedded) Modifier else Modifier.safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onClose) { Text("Close") }
                if (embedded || !PlanSession.fromTrailPage) {
                    TextButton(onClick = { PlanSession.fullScreen = embedded }) {
                        Text(if (embedded) "Full screen" else "Smaller map")
                    }
                }
                Button(enabled = plan.legs.isNotEmpty(), onClick = { naming = "My route" }) { Text("Save") }
            }
            AndroidView(
                factory = { mapView },
                modifier = if (embedded) Modifier.fillMaxWidth().height(360.dp) else Modifier.weight(1f).fillMaxWidth(),
            )
            Column(Modifier.padding(12.dp)) {
                Text("${Fmt.miles(plan.distanceM)}  \u00B7  $hint", style = MaterialTheme.typography.bodyMedium)
                if (plan.legs.any { it.segment.access == "unknown" }) {
                    Text("Includes paths whose access is not verified.", style = MaterialTheme.typography.bodySmall)
                }
                if (plan.legs.any { it.prohibited }) {
                    Text(
                        "Includes prohibited paths, shown in red.",
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (plan.legs.any { it.startsSection }) {
                    Text("Has gaps. Distance excludes them.", style = MaterialTheme.typography.bodySmall)
                }
                if (plan.legs.any { it.segment.connectorSource != null }) {
                    Text("Includes an unverified connector.", style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val some = plan.legs.isNotEmpty()
                    TextButton(enabled = some, onClick = { trim = Trim.START; hint = "Tap where the route should start" }) {
                        Text("Set start")
                    }
                    TextButton(enabled = some, onClick = { trim = Trim.END; hint = "Tap where the route should end" }) {
                        Text("Set end")
                    }
                    TextButton(enabled = some, onClick = { trim = null; change(plan.turnBack()) }) {
                        Text("Turn back")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val some = plan.legs.isNotEmpty()
                    TextButton(enabled = draft.canUndo, onClick = { trim = null; PlanSession.update(context, draft.undo()) }) { Text("Undo") }
                    TextButton(enabled = some, onClick = { change(plan.reversed()) }) { Text("Reverse") }
                    TextButton(enabled = some, onClick = { change(RoutePlan(version)) }) { Text("Clear") }
                }
            }
        }
    }
}

private data class Tap(
    val count: Int = 0,
    val ids: List<String> = emptyList(),
    val lat: Double = 0.0,
    val lon: Double = 0.0,
)

private fun line(points: List<RoutePoint>, id: String): Feature =
    Feature.fromGeometry(LineString.fromLngLats(points.map { Point.fromLngLat(it.lon, it.lat) }))
        .also { it.addStringProperty("id", id) }

private fun Style.set(source: String, features: List<Feature>) {
    getSourceAs<GeoJsonSource>("$source-src")?.setGeoJson(FeatureCollection.fromFeatures(features))
}

/** Layers from bottom to top, each with its own source. */
private fun install(style: Style) {
    fun layer(name: String, color: String, width: Float, opacity: Float = 1f, dashed: Boolean = false) {
        style.addSource(GeoJsonSource("$name-src"))
        val layer = LineLayer(name, "$name-src")
            .withProperties(lineColor(Color.parseColor(color)), lineWidth(width), lineOpacity(opacity))
        if (dashed) layer.setProperties(lineDasharray(arrayOf(2f, 2f)))
        style.addLayer(layer)
    }
    layer("net-catalog", "#D81B60", 7f, opacity = 0.3f)
    layer("net-other", "#5E35B1", 3f)
    layer("net-blocked", "#E53935", 3f, dashed = true)
    layer("net-next", "#00C853", 5f)
    layer("net-connector", "#00ACC1", 5f, dashed = true)
    layer("net-plan", "#FF9800", 6f)
    layer("net-prohibited", "#E53935", 6f)
    // The dot marks the active end of the route.
    style.addSource(GeoJsonSource("net-end-src"))
    style.addLayer(
        org.maplibre.android.style.layers.CircleLayer("net-end", "net-end-src").withProperties(
            org.maplibre.android.style.layers.PropertyFactory.circleColor(Color.parseColor("#FF9800")),
            org.maplibre.android.style.layers.PropertyFactory.circleRadius(7f),
            org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor(Color.WHITE),
            org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth(2f),
        )
    )
}
