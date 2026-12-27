package com.trailhead.app.ui.trails

import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.trailhead.app.ui.map.MapViewport
import com.trailhead.app.ui.map.keepTouchesFromParents
import com.trailhead.app.ui.map.rememberMapViewWithLifecycle
import com.trailhead.core.catalog.ContextRole
import com.trailhead.core.catalog.ContextTrail
import com.trailhead.core.catalog.TrailContext
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** Drawn bottom to top, so the page trail and the highlighted one stay visible. */
private val ROLES = listOf(ContextRole.NEARBY, ContextRole.SECOND_RING, ContextRole.DIRECT, ContextRole.SELECTED)
private val TAPPABLE = (ROLES.map { "ctx-${it.name}" } + "ctx-focus").toTypedArray()

/** The trails around the page trail on a real map. Tapping a line only highlights it. */
@Composable
internal fun ContextMap(
    context: TrailContext,
    focusUid: String?,
    onFocusChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val android = LocalContext.current
    val mapView = rememberMapViewWithLifecycle()
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val focusChanged by rememberUpdatedState(onFocusChange)

    DisposableEffect(mapView) {
        mapView.keepTouchesFromParents() // the page scrolls
        mapView.getMapAsync { m ->
            m.addOnMapClickListener { at ->
                val p = m.projection.toScreenLocation(at)
                val r = 12f * android.resources.displayMetrics.density
                val hit = m.queryRenderedFeatures(RectF(p.x - r, p.y - r, p.x + r, p.y + r), *TAPPABLE)
                focusChanged(hit.firstNotNullOfOrNull { it.getStringProperty("uid") })
                true
            }
            m.setStyle(Style.Builder().fromUri(MapViewport.layer.styleUri)) {
                install(it)
                style = it
            }
            map = m
        }
        onDispose { }
    }

    // Move only when the view itself changes, not on every highlight.
    LaunchedEffect(map, context.window) {
        val m = map ?: return@LaunchedEffect
        val w = context.window
        val bounds = LatLngBounds.Builder()
            .include(LatLng(w.south, w.west))
            .include(LatLng(w.north, w.east))
            .build()
        mapView.post { m.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, 24)) }
    }

    LaunchedEffect(style, context, focusUid) {
        val s = style ?: return@LaunchedEffect
        for (role in ROLES) s.set("ctx-${role.name}", context.trails.filter { it.role == role }.flatMap { features(it) })
        s.set("ctx-focus", context.trails.filter { it.trail.uid == focusUid }.flatMap { features(it) })
        s.set("ctx-junctions", context.junctions.map {
            Feature.fromGeometry(Point.fromLngLat(it.point.lon, it.point.lat))
        })
    }

    AndroidView(factory = { mapView }, modifier = modifier)
}

private fun features(trail: ContextTrail): List<Feature> = trail.lines.filter { it.size >= 2 }.map { part ->
    Feature.fromGeometry(LineString.fromLngLats(part.map { Point.fromLngLat(it.lon, it.lat) }))
        .also { it.addStringProperty("uid", trail.trail.uid) }
}

private fun Style.set(name: String, features: List<Feature>) {
    getSourceAs<GeoJsonSource>("$name-src")?.setGeoJson(FeatureCollection.fromFeatures(features))
}

private fun install(style: Style) {
    fun line(name: String, color: Int, width: Float, dashed: Boolean = false) {
        style.addSource(GeoJsonSource("$name-src"))
        val layer = LineLayer(name, "$name-src").withProperties(lineColor(color), lineWidth(width))
        if (dashed) layer.setProperties(lineDasharray(arrayOf(3f, 2f)))
        style.addLayer(layer)
    }
    for (role in ROLES) {
        val width = when (role) {
            ContextRole.SELECTED -> 5f
            ContextRole.DIRECT -> 3.5f
            ContextRole.SECOND_RING -> 2.5f
            ContextRole.NEARBY -> 1.5f
        }
        line("ctx-${role.name}", ContextStyle.colorOf(role).toArgb(), width, role == ContextRole.SECOND_RING)
    }
    line("ctx-focus", ContextStyle.Focus.toArgb(), 6f)
    style.addSource(GeoJsonSource("ctx-junctions-src"))
    style.addLayer(
        CircleLayer("ctx-junctions", "ctx-junctions-src").withProperties(
            circleColor(android.graphics.Color.WHITE), circleRadius(4f),
            circleStrokeColor(android.graphics.Color.DKGRAY), circleStrokeWidth(1.5f),
        )
    )
}
