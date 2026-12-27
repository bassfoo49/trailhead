package com.trailhead.app.ui.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailhead.app.maps.MapLayer
import com.trailhead.app.maps.MapOverlays
import com.trailhead.app.maps.OfflineMaps
import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.MapArea
import com.trailhead.core.model.TrackPoint
import com.trailhead.core.model.Waypoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.engine.LocationEngineRequest
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

private fun hasLocationPermission(context: Context): Boolean =
    context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/**
 * The offline-capable map: USGS topo or satellite, your position, the orange route, the green
 * breadcrumb trail and amber pins. Pan and zoom to an area, then use the download button to keep it.
 */
@Composable
fun TrailMapCard(
    track: List<TrackPoint>,
    /** One line per section of the route; nothing is drawn between sections. */
    route: List<List<GeoPoint>>,
    /** Parts of the route with prohibited access. */
    prohibited: List<List<GeoPoint>>,
    pins: List<Waypoint>,
    fallbackTarget: GeoPoint?,
    modifier: Modifier = Modifier,
    /** Identifies the route being followed; the camera zooms to a route once, when its key first appears. */
    routeKey: String? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mapView = rememberMapViewWithLifecycle()

    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var layer by remember { mutableStateOf(MapViewport.layer) }
    var hasLocation by remember { mutableStateOf(hasLocationPermission(context)) }
    // The map is thrown away when it scrolls off screen or its tab is left; MapViewport remembers the camera.
    var centered by remember { mutableStateOf(MapViewport.camera != null) }
    val packs by OfflineMaps.packs.collectAsStateWithLifecycle()
    val online = rememberIsOnline()
    var downloadArea by remember { mutableStateOf<MapArea?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasLocation = hasLocationPermission(context)
    }

    DisposableEffect(mapView) {
        mapView.getMapAsync { m ->
            val saved = MapViewport.camera
            if (saved != null) {
                m.cameraPosition = saved
                centered = true
            } else {
                m.cameraPosition = CameraPosition.Builder().target(LatLng(39.5, -98.35)).zoom(3.2).build()
            }
            m.addOnCameraIdleListener { MapViewport.camera = m.cameraPosition }
            map = m
        }
        onDispose { }
    }

    // Load the chosen base map; our overlays have to be added again each time it changes.
    LaunchedEffect(map, layer) {
        val m = map ?: return@LaunchedEffect
        style = null
        m.setStyle(Style.Builder().fromUri(layer.styleUri)) { loaded ->
            MapOverlays.install(loaded)
            style = loaded
        }
    }

    LaunchedEffect(style, hasLocation) {
        val m = map
        val s = style
        if (m != null && s != null && hasLocation) enableLocation(context, m, s)
    }

    LaunchedEffect(style, track) { style?.let { MapOverlays.setTrack(it, track) } }
    LaunchedEffect(style, route) { style?.let { MapOverlays.setRoute(it, route) } }
    LaunchedEffect(style, prohibited) { style?.let { MapOverlays.setProhibited(it, prohibited) } }
    LaunchedEffect(style, pins) { style?.let { MapOverlays.setPins(it, pins) } }
    // A trail chosen in the Trails tab: mark it, and move there once.
    val focus by MapFocus.current.collectAsStateWithLifecycle()
    LaunchedEffect(style, focus) {
        style?.let {
            MapOverlays.setPreview(it, focus?.lines.orEmpty())
            // With the real lines on screen a single dot would only mislead: it can sit away from them.
            MapOverlays.setFocus(it, focus?.takeIf { f -> f.lines.isEmpty() }?.let { f -> GeoPoint(f.lat, f.lon) })
        }
    }
    LaunchedEffect(map, style, focus) {
        val m = map ?: return@LaunchedEffect
        val f = focus
        if (f == null) {
            MapViewport.focusedKey = null
            return@LaunchedEffect
        }
        if (style == null || MapViewport.focusedKey == f.key) return@LaunchedEffect
        val box = f.fit
        when {
            box != null -> fitCamera(m, listOf(GeoPoint(box.south, box.west), GeoPoint(box.north, box.east)))
            f.lines.isNotEmpty() -> fitCamera(m, f.lines.flatten())
            else -> m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(f.lat, f.lon), 13.0))
        }
        MapViewport.focusedKey = f.key
        centered = true
        if (f.requestedAtMs > 0L) {
            Log.i(
                "TrailPreview",
                "${f.label}: ${f.lines.size} pieces, ${f.lines.sumOf { it.size }} points shown ${SystemClock.elapsedRealtime() - f.requestedAtMs} ms after the tap",
            )
        }
    }
    // Zoom to a route once, when it is first chosen; after that the user's panning is left alone.
    LaunchedEffect(style, route, routeKey) {
        val m = map ?: return@LaunchedEffect
        if (style == null) return@LaunchedEffect
        if (routeKey == null) {
            MapViewport.fittedRouteKey = null
        } else if (MapViewport.fittedRouteKey != routeKey && route.sumOf { it.size } >= 2) {
            fitCamera(m, route.flatten())
            MapViewport.fittedRouteKey = routeKey
            centered = true
        }
    }
    LaunchedEffect(Unit) { OfflineMaps.refresh(context) } // so saved areas can be outlined without visiting Trails first
    // The basic whole-country map is not outlined: a box around the continent would only be noise.
    LaunchedEffect(style, packs) {
        style?.let { MapOverlays.setPackOutlines(it, packs.filter { p -> !p.isBase }.mapNotNull { p -> p.bounds }) }
    }

    // Start on the phone's position (or the hike's, if the phone has no fix), once.
    LaunchedEffect(style, hasLocation, fallbackTarget) {
        val m = map ?: return@LaunchedEffect
        if (style == null || centered) return@LaunchedEffect
        if (hasLocation) {
            repeat(20) {
                if (centered) return@LaunchedEffect
                val loc = runCatching { m.locationComponent.lastKnownLocation }.getOrNull()
                if (loc != null) {
                    m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(loc.latitude, loc.longitude), 13.0))
                    centered = true
                    return@LaunchedEffect
                }
                delay(500L)
            }
        }
        fallbackTarget?.let {
            m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.lat, it.lon), 13.0))
            centered = true
        }
    }

    fun goToMyLocation() {
        val m = map ?: return
        if (!hasLocation) {
            permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            return
        }
        val loc = runCatching { m.locationComponent.lastKnownLocation }.getOrNull()
        if (loc == null) {
            Toast.makeText(context, "Waiting for a location fix", Toast.LENGTH_SHORT).show()
        } else {
            m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(loc.latitude, loc.longitude), 14.0), 600)
        }
    }

    fun openDownload() {
        val m = map ?: return
        val b = m.projection.visibleRegion.latLngBounds
        downloadArea = MapArea(b.latitudeSouth, b.longitudeWest, b.latitudeNorth, b.longitudeEast)
    }

    Card(modifier.fillMaxWidth().height(380.dp)) {
        Box(Modifier.fillMaxSize()) {
            AndroidView(
                factory = {
                    mapView.apply { keepTouchesFromParents() }
                },
                modifier = Modifier.fillMaxSize(),
            )

            Row(Modifier.align(Alignment.TopStart).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MapLayer.entries.forEach { option ->
                    FilterChip(
                        selected = layer == option,
                        onClick = { layer = option; MapViewport.layer = option },
                        label = { Text(option.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        ),
                    )
                }
            }

            Column(Modifier.align(Alignment.TopEnd).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallFloatingActionButton(onClick = ::goToMyLocation) {
                    Icon(Icons.Default.MyLocation, contentDescription = "My location")
                }
                SmallFloatingActionButton(onClick = ::openDownload) {
                    Icon(Icons.Default.Download, contentDescription = "Download this area for offline use")
                }
            }

            Text(
                text = "USGS The National Map",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp),
            )
            if (!online) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp),
                ) {
                    Text(
                        text = "Offline: showing saved maps only",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
            }
            focus?.let { f ->
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 68.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp)) {
                        Text(
                            text = f.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 220.dp),
                        )
                        IconButton(onClick = { MapFocus.clear() }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Clear the trail marker", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            if (packs.any { !it.isBase && it.bounds != null }) {
                Text(
                    text = "Blue outline: saved offline",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                )
            }
        }
    }

    downloadArea?.let { area ->
        DownloadAreaDialog(
            area = area,
            onDismiss = { downloadArea = null },
            onStart = { name, layers ->
                downloadArea = null
                scope.launch { layers.forEach { OfflineMaps.startDownload(context, name, it, area) } }
                Toast.makeText(context, "Downloading. Keep the app open; progress is under Settings > Offline maps.", Toast.LENGTH_LONG).show()
            },
        )
    }
}

@SuppressLint("MissingPermission")
private fun enableLocation(context: Context, map: MapLibreMap, style: Style) {
    val request = LocationEngineRequest.Builder(2_000L)
        .setFastestInterval(1_000L)
        .setPriority(LocationEngineRequest.PRIORITY_HIGH_ACCURACY)
        .build()
    val options = LocationComponentActivationOptions.builder(context, style)
        .useDefaultLocationEngine(true)
        .locationEngineRequest(request)
        .build()
    map.locationComponent.apply {
        activateLocationComponent(options)
        isLocationComponentEnabled = true
        cameraMode = CameraMode.NONE
        renderMode = RenderMode.COMPASS
    }
}
