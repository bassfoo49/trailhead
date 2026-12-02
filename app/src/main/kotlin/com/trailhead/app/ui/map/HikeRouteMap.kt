package com.trailhead.app.ui.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.trailhead.app.maps.MapLayer
import com.trailhead.app.maps.MapOverlays
import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.model.TrackPoint
import com.trailhead.core.model.Waypoint
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style

/**
 * A finished hike drawn over the USGS map: green track, start (green) and end (red) dots, and pins.
 * It opens zoomed to fit the whole hike; the map can still be panned and zoomed. Without a signal it
 * draws over whatever tiles are saved offline.
 */
@Composable
fun HikeRouteMap(track: List<TrackPoint>, pins: List<Waypoint>, modifier: Modifier = Modifier) {
    val mapView = rememberMapViewWithLifecycle()
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var layer by rememberSaveable { mutableStateOf(MapLayer.TOPO) }
    var fitted by remember { mutableStateOf(false) }

    DisposableEffect(mapView) {
        mapView.getMapAsync { m -> map = m }
        onDispose { }
    }

    LaunchedEffect(map, layer) {
        val m = map ?: return@LaunchedEffect
        style = null
        m.setStyle(Style.Builder().fromUri(layer.styleUri)) { loaded ->
            MapOverlays.install(loaded)
            style = loaded
        }
    }

    LaunchedEffect(style, track, pins) {
        val m = map ?: return@LaunchedEffect
        val s = style ?: return@LaunchedEffect
        MapOverlays.setTrack(s, track)
        MapOverlays.setPins(s, pins)
        MapOverlays.setEnds(s, track.firstOrNull(), track.lastOrNull())
        if (!fitted) {
            fitCamera(m, track.map { GeoPoint(it.latitude, it.longitude) } + pins.map { GeoPoint(it.latitude, it.longitude) })
            fitted = true
        }
    }

    Box(modifier.clip(RoundedCornerShape(12.dp))) {
        AndroidView(factory = { mapView.apply { keepTouchesFromParents() } }, modifier = Modifier.fillMaxSize())

        Row(Modifier.align(Alignment.TopStart).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MapLayer.entries.forEach { option ->
                FilterChip(
                    selected = layer == option,
                    onClick = { layer = option },
                    label = { Text(option.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    ),
                )
            }
        }
        Text(
            text = "USGS The National Map",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
        )
    }
}
