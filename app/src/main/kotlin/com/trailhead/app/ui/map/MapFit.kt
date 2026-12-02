package com.trailhead.app.ui.map

import com.trailhead.core.geo.GeoPoint
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import kotlin.math.max
import kotlin.math.min

private const val MIN_SPAN_DEGREES = 0.0004 // about 45 metres

/** Zooms to show every point; a single place (or a line that never moved) just gets a close-up. */
internal fun fitCamera(map: MapLibreMap, points: List<GeoPoint>, paddingPx: Int = 90) {
    if (points.isEmpty()) return
    val north = points.maxOf { it.lat }
    val south = points.minOf { it.lat }
    val east = points.maxOf { it.lon }
    val west = points.minOf { it.lon }

    if (north - south < MIN_SPAN_DEGREES && east - west < MIN_SPAN_DEGREES) {
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng((north + south) / 2, (east + west) / 2), 15.0))
        return
    }
    // Pad a very thin line (a straight trail) so the bounds always have some area.
    val padLat = max(0.0, (MIN_SPAN_DEGREES - (north - south)) / 2)
    val padLon = max(0.0, (MIN_SPAN_DEGREES - (east - west)) / 2)
    val bounds = LatLngBounds.from(
        min(85.0, north + padLat), min(180.0, east + padLon),
        max(-85.0, south - padLat), max(-180.0, west - padLon),
    )
    map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, paddingPx))
}
