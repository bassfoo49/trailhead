package com.trailhead.app.trails

import android.content.Context
import android.util.Log
import android.os.SystemClock
import com.trailhead.app.catalog.CatalogState
import com.trailhead.app.catalog.TrailCatalogs
import com.trailhead.core.catalog.Connection
import com.trailhead.core.catalog.ContextRole
import com.trailhead.core.catalog.ConnectionList
import com.trailhead.core.catalog.NameSearchResult
import com.trailhead.core.catalog.SavedTrail
import com.trailhead.core.catalog.SavedTrailMatching
import com.trailhead.core.catalog.TrailContext
import com.trailhead.core.catalog.TrailContextBuilder
import com.trailhead.core.catalog.TrailPage
import com.trailhead.core.catalog.TrailCatalog
import com.trailhead.core.catalog.TrailGeometry
import com.trailhead.core.catalog.TrailHit
import com.trailhead.core.catalog.TrailRecord
import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.PolylineSimplifier
import com.trailhead.core.gpx.GpxData
import com.trailhead.core.gpx.GpxPoint
import com.trailhead.core.model.SavedRoute
import com.trailhead.core.route.RouteBuilder
import java.util.UUID

sealed interface Found<out T> {
    data class Ok<T>(val value: T) : Found<T>
    data class Failed(val message: String) : Found<Nothing>
}

/** Trails near a point, and whether the point is inside the area the offline catalog covers. */
data class NearbyResult(val hits: List<TrailHit>, val covered: Boolean, val coverageText: String)

/** Everything the Trail Detail Page shows about one trail, gathered from the local catalog in one go. */
data class TrailDetail(
    val trail: TrailRecord,
    val geometry: TrailGeometry?,
    /** Each connecting trail once, in the order the page lists them. */
    val connections: List<Connection>,
    /** Where this trail meets others, for the dots on the sketch. */
    val junctions: List<GeoPoint>,
    val notes: List<String>,
    /** The catalog version this trail came from, which saved trails need to tell old ids from new. */
    val catalogVersion: String?,
)

/**
 * What the screens call to discover trails. Everything here runs against the local catalog: the only network
 * calls in the whole trail flow are the optional place lookup ([PlaceFinder], coordinates only) and the terrain
 * heights for a route being followed ([ElevationClient]).
 */
object TrailFinder {
    const val RADIUS_MILES = TrailCatalog.DEFAULT_RADIUS_MILES
    private const val MAX_LINE_POINTS = 600

    suspend fun nearby(context: Context, lat: Double, lon: Double, includeRoads: Boolean): Found<NearbyResult> {
        val catalog = catalog(context) ?: return unavailable()
        val hits = catalog.nearby(lat, lon, RADIUS_MILES, includeRoads)
        val coverage = catalog.coverage()
        return Found.Ok(
            NearbyResult(
                hits = hits,
                covered = coverage.covers(lat, lon),
                coverageText = "The catalog covers ${coverage.describe()} for now.",
            )
        )
    }

    suspend fun byName(context: Context, query: String, near: GeoPoint?, includeRoads: Boolean): Found<NameSearchResult> {
        if (query.trim().length < 2) return Found.Failed("Type at least two letters.")
        val catalog = catalog(context) ?: return unavailable()
        return Found.Ok(catalog.searchByName(query, near, includeRoads))
    }

    /** The trail page's data. [reference] is the place the user searched from (or the phone), never the trail's own point. */
    suspend fun detail(context: Context, trail: TrailRecord, reference: GeoPoint?, includeRoads: Boolean): Found<TrailDetail> {
        val catalog = catalog(context) ?: return unavailable()
        val geometry = catalog.previewGeometry(trail.uid)
        val links = catalog.links(trail.uid)
        val connections = ConnectionList.build(trail, links, reference, includeRoads)
        val junctions = links.filter { includeRoads || it.other.hiking }.map { GeoPoint(it.lat, it.lon) }
        val version = catalog.coverage().regions.firstOrNull { it.region == trail.region }?.version
        return Found.Ok(
            TrailDetail(trail, geometry, connections, junctions, TrailPage.notes(trail, geometry, connections.size), version)
        )
    }

    /**
     * The Trail In Context view for a trail page. [anchor] is the junction the user came through (for a long or large
     * trail); [reference] is the place searched or the phone. Null if the trail has no lines to draw.
     */
    suspend fun context(
        context: Context,
        trail: TrailRecord,
        anchor: GeoPoint?,
        reference: GeoPoint?,
        marginMiles: Double,
        includeRoads: Boolean,
    ): TrailContext? {
        val catalog = catalog(context) ?: return null
        val geometry = catalog.previewGeometry(trail.uid) ?: return null
        val started = SystemClock.elapsedRealtime()
        val view = TrailContextBuilder.build(catalog, trail, geometry.parts, geometry.fit, anchor, reference, marginMiles, includeRoads)
        if (view != null) {
            Log.i(
                "TrailContext",
                "${trail.name}: ${view.count(ContextRole.DIRECT)} direct, ${view.count(ContextRole.SECOND_RING)} second ring, " +
                    "${view.count(ContextRole.NEARBY)} nearby, ${view.trails.sumOf { t -> t.lines.sumOf { it.size } }} points, " +
                    "built in ${SystemClock.elapsedRealtime() - started} ms" + if (view.overview) " (overview)" else "",
            )
        }
        return view
    }

    suspend fun catalogVersion(context: Context, region: String): String? =
        catalog(context)?.coverage()?.regions?.firstOrNull { it.region == region }?.version

    /**
     * The trail a saved entry refers to now. While the catalog is the version it was saved from the id is trusted;
     * after an update (ids are renumbered) it is found again by name and nearness. Null if it no longer exists.
     */
    suspend fun resolveSaved(context: Context, saved: SavedTrail): TrailRecord? {
        val catalog = catalog(context) ?: return null
        if (catalogVersion(context, saved.region) == saved.catalogVersion) {
            catalog.trail(saved.uid)?.takeIf { it.name == saved.name }?.let { return it }
        }
        return SavedTrailMatching.relink(saved, catalog.trailsNamed(saved.name))
    }

    /** True if the catalog has lines for this trail, so they can be drawn on the map. */
    suspend fun hasGeometry(context: Context, uid: String): Boolean =
        catalog(context)?.hasGeometry(uid) == true

    /** The trail's real lines (separate pieces) and the area to zoom to, for the map preview. Null if it has none. */
    suspend fun previewGeometry(context: Context, uid: String): TrailGeometry? =
        catalog(context)?.previewGeometry(uid)

    /**
     * Turns a catalog trail's stored lines into a route (with estimated heights, if they can be looked up).
     * **Not used by any screen for now.** The stored lines are separate, unordered pieces of a trail network, so joining
     * them into one path is exactly what the trail preview is not trying to do. Following needs route building first.
     */
    suspend fun routeFor(context: Context, trail: TrailRecord): Found<SavedRoute> {
        val catalog = catalog(context) ?: return unavailable()
        val line = catalog.geometry(trail.uid)
            ?: return Found.Failed("The route line for this trail is not in the catalog yet.")

        val kept = PolylineSimplifier.limitTo(line, MAX_LINE_POINTS, startToleranceM = 3.0).map { line[it] }
        val heights = ElevationClient.lookup(kept)
        val gpx = GpxData(
            name = trail.name,
            points = kept.mapIndexed { i, p -> GpxPoint(p.lat, p.lon, heights?.get(i)) },
            waypoints = emptyList(),
        )
        val route = RouteBuilder.build(
            gpx, fallbackName = trail.name, id = UUID.randomUUID().toString(),
            nowMs = System.currentTimeMillis(), elevationEstimated = heights != null,
        ) ?: return Found.Failed("That trail is too short to follow.")
        return Found.Ok(route)
    }

    private suspend fun catalog(context: Context): TrailCatalog? = TrailCatalogs.await(context)

    private fun unavailable(): Found.Failed {
        val reason = (TrailCatalogs.state.value as? CatalogState.Failed)?.message
        return Found.Failed("The trail catalog could not be prepared" + (reason?.let { " ($it)" } ?: "") + ".")
    }
}
