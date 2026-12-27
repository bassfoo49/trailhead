package com.trailhead.app.maps

import android.graphics.Color
import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.MapArea
import com.trailhead.core.model.TrackPoint
import com.trailhead.core.model.Waypoint
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineDasharray
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.Point

/** The orange route, green breadcrumb trail and amber pins drawn over whichever base map is showing. */
object MapOverlays {
    private const val ROUTE_SOURCE = "route-src"
    private const val TRACK_SOURCE = "track-src"
    private const val PINS_SOURCE = "pins-src"
    private const val PACKS_SOURCE = "packs-src"
    private const val START_SOURCE = "start-src"
    private const val END_SOURCE = "end-src"
    private const val FOCUS_SOURCE = "focus-src"
    private const val PREVIEW_SOURCE = "preview-src"
    private const val PROHIBITED_SOURCE = "prohibited-src"

    private val ROUTE_ORANGE = Color.parseColor("#FF9800")
    private val TRACK_GREEN = Color.parseColor("#39FF14")
    private val PIN_AMBER = Color.parseColor("#FFC107")
    private val PACK_BLUE = Color.parseColor("#2979FF")
    private val START_GREEN = Color.parseColor("#43A047")
    private val END_RED = Color.parseColor("#E53935")
    private val FOCUS_MAGENTA = Color.parseColor("#D81B60")

    /** Must run each time a style finishes loading: changing the base map removes our sources and layers. */
    fun install(style: Style) {
        style.addSource(GeoJsonSource(ROUTE_SOURCE))
        style.addSource(GeoJsonSource(TRACK_SOURCE))
        style.addSource(GeoJsonSource(PINS_SOURCE))
        style.addSource(GeoJsonSource(PACKS_SOURCE))
        style.addSource(GeoJsonSource(START_SOURCE))
        style.addSource(GeoJsonSource(END_SOURCE))
        style.addSource(GeoJsonSource(FOCUS_SOURCE))
        style.addSource(GeoJsonSource(PREVIEW_SOURCE))
        style.addSource(GeoJsonSource(PROHIBITED_SOURCE))

        // Outlines of areas saved for offline use go underneath everything else.
        style.addLayer(
            LineLayer("pack-outline", PACKS_SOURCE).withProperties(
                lineColor(PACK_BLUE),
                lineWidth(2.5f),
                lineDasharray(arrayOf(3f, 2f)),
            )
        )

        // A trail chosen from the catalog: all of its pieces, in one colour with a white edge so it shows on any map.
        style.addLayer(
            LineLayer("preview-casing", PREVIEW_SOURCE).withProperties(
                lineColor(Color.WHITE),
                lineOpacity(0.9f),
                lineWidth(8f),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND),
            )
        )
        style.addLayer(
            LineLayer("preview-line", PREVIEW_SOURCE).withProperties(
                lineColor(FOCUS_MAGENTA),
                lineWidth(4.5f),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND),
            )
        )
        style.addLayer(
            LineLayer("route-line", ROUTE_SOURCE).withProperties(
                lineColor(ROUTE_ORANGE),
                lineWidth(4f),
                lineDasharray(arrayOf(2f, 1.5f)),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND),
            )
        )
        // Over the planned line, so a prohibited stretch stays marked while following.
        style.addLayer(
            LineLayer("prohibited-line", PROHIBITED_SOURCE).withProperties(lineColor(END_RED), lineWidth(6f))
        )
        // A dark halo keeps the green line readable on both the topo and the satellite map.
        style.addLayer(
            LineLayer("track-casing", TRACK_SOURCE).withProperties(
                lineColor(Color.BLACK),
                lineOpacity(0.55f),
                lineWidth(8f),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND),
            )
        )
        style.addLayer(
            LineLayer("track-line", TRACK_SOURCE).withProperties(
                lineColor(TRACK_GREEN),
                lineWidth(5f),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND),
            )
        )
        style.addLayer(
            CircleLayer("start-dot", START_SOURCE).withProperties(
                circleRadius(8f), circleColor(START_GREEN), circleStrokeColor(Color.WHITE), circleStrokeWidth(2.5f),
            )
        )
        style.addLayer(
            CircleLayer("end-dot", END_SOURCE).withProperties(
                circleRadius(8f), circleColor(END_RED), circleStrokeColor(Color.WHITE), circleStrokeWidth(2.5f),
            )
        )
        style.addLayer(
            CircleLayer("pins", PINS_SOURCE).withProperties(
                circleRadius(7f),
                circleColor(PIN_AMBER),
                circleStrokeColor(Color.WHITE),
                circleStrokeWidth(2f),
            )
        )
        // A trail chosen from the catalog: one point, drawn above everything else.
        style.addLayer(
            CircleLayer("focus-dot", FOCUS_SOURCE).withProperties(
                circleRadius(11f), circleColor(FOCUS_MAGENTA), circleStrokeColor(Color.WHITE), circleStrokeWidth(3f),
            )
        )
    }

    fun setTrack(style: Style, track: List<TrackPoint>) =
        style.getSourceAs<GeoJsonSource>(TRACK_SOURCE)
            ?.setGeoJson(line(track.map { GeoPoint(it.latitude, it.longitude) }))

    fun setProhibited(style: Style, parts: List<List<GeoPoint>>) =
        style.getSourceAs<GeoJsonSource>(PROHIBITED_SOURCE)?.setGeoJson(lines(parts))

    fun setRoute(style: Style, sections: List<List<GeoPoint>>) =
        style.getSourceAs<GeoJsonSource>(ROUTE_SOURCE)?.setGeoJson(lines(sections))

    fun setPins(style: Style, pins: List<Waypoint>) =
        style.getSourceAs<GeoJsonSource>(PINS_SOURCE)?.setGeoJson(
            FeatureCollection.fromFeatures(
                pins.map { Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)) }
            )
        )

    fun setPackOutlines(style: Style, areas: List<MapArea>) =
        style.getSourceAs<GeoJsonSource>(PACKS_SOURCE)?.setGeoJson(
            FeatureCollection.fromFeatures(
                areas.map { a ->
                    Feature.fromGeometry(
                        LineString.fromLngLats(
                            listOf(
                                Point.fromLngLat(a.west, a.south),
                                Point.fromLngLat(a.east, a.south),
                                Point.fromLngLat(a.east, a.north),
                                Point.fromLngLat(a.west, a.north),
                                Point.fromLngLat(a.west, a.south),
                            )
                        )
                    )
                }
            )
        )

    /** The real lines of the trail chosen in the Trails tab: every piece drawn together, or nothing. */
    fun setPreview(style: Style, lines: List<List<GeoPoint>>) {
        style.getSourceAs<GeoJsonSource>(PREVIEW_SOURCE)?.setGeoJson(lines(lines))
    }

    private fun lines(parts: List<List<GeoPoint>>): FeatureCollection =
        parts.filter { it.size >= 2 }.let { drawable ->
            if (drawable.isEmpty()) {
                FeatureCollection.fromFeatures(emptyList<Feature>())
            } else {
                FeatureCollection.fromFeatures(
                    listOf(
                        Feature.fromGeometry(
                            MultiLineString.fromLngLats(drawable.map { part -> part.map { Point.fromLngLat(it.lon, it.lat) } })
                        )
                    )
                )
            }
        }

    /** The trail chosen in the Trails tab, or nothing. */
    fun setFocus(style: Style, point: GeoPoint?) {
        style.getSourceAs<GeoJsonSource>(FOCUS_SOURCE)?.setGeoJson(
            if (point == null) FeatureCollection.fromFeatures(emptyList<Feature>())
            else FeatureCollection.fromFeatures(listOf(Feature.fromGeometry(Point.fromLngLat(point.lon, point.lat))))
        )
    }

    /** Green dot at the start of a track and red dot at its end. */
    fun setEnds(style: Style, start: TrackPoint?, end: TrackPoint?) {
        style.getSourceAs<GeoJsonSource>(START_SOURCE)?.setGeoJson(dot(start))
        style.getSourceAs<GeoJsonSource>(END_SOURCE)?.setGeoJson(dot(end))
    }

    private fun dot(p: TrackPoint?): FeatureCollection =
        if (p == null) FeatureCollection.fromFeatures(emptyList<Feature>())
        else FeatureCollection.fromFeatures(listOf(Feature.fromGeometry(Point.fromLngLat(p.longitude, p.latitude))))

    private fun line(points: List<GeoPoint>): FeatureCollection =
        if (points.size < 2) {
            FeatureCollection.fromFeatures(emptyList<Feature>())
        } else {
            FeatureCollection.fromFeatures(
                listOf(Feature.fromGeometry(LineString.fromLngLats(points.map { Point.fromLngLat(it.lon, it.lat) })))
            )
        }
}
