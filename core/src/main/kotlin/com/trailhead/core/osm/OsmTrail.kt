package com.trailhead.core.osm

import com.trailhead.core.geo.GeoPoint

enum class OsmTrailKind {
    /** A named hiking route (an OpenStreetMap route relation): one trail made of many pieces. */
    ROUTE,

    /** A named path or track; several pieces with the same name are shown as one trail. */
    PATH,
}

/** A trail found in OpenStreetMap, before its line has been downloaded. */
data class OsmTrail(
    val kind: OsmTrailKind,
    val osmId: Long,
    val name: String,
    val ref: String?,
    /** "Local", "Regional", "National" or "International", from the route's network tag. */
    val network: String?,
    val lengthKm: Double?,
    val centerLat: Double,
    val centerLon: Double,
    val distanceFromOriginM: Double,
    /** How many separate pieces share this name (PATH only). */
    val segments: Int = 1,
    /** The OpenStreetMap ids of those pieces (PATH only), so the line can be fetched by id instead of searched for. */
    val wayIds: List<Long> = emptyList(),
) {
    /** Stable identity for lists and for "this one is being downloaded". */
    val key: String get() = if (kind == OsmTrailKind.ROUTE) "r$osmId" else "p:" + name.lowercase()

    val center: GeoPoint get() = GeoPoint(centerLat, centerLon)
}

/** The pieces of a trail's line, as downloaded. They still need joining end to end. */
data class OsmGeometry(val segments: List<List<GeoPoint>>)
