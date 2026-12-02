package com.trailhead.app.trails

import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.PolylineSimplifier
import com.trailhead.core.gpx.GpxData
import com.trailhead.core.gpx.GpxPoint
import com.trailhead.core.model.SavedRoute
import com.trailhead.core.osm.OsmGeometry
import com.trailhead.core.osm.OsmTrail
import com.trailhead.core.osm.OsmTrailKind
import com.trailhead.core.osm.OverpassParser
import com.trailhead.core.osm.OverpassQueries
import com.trailhead.core.osm.SearchTerms
import com.trailhead.core.osm.WayStitcher
import com.trailhead.core.route.RouteBuilder
import android.util.Log
import java.io.IOException
import java.util.UUID

sealed interface Found<out T> {
    data class Ok<T>(val value: T) : Found<T>
    data class Failed(val message: String) : Found<Nothing>
}

/** Finds trails in OpenStreetMap and turns one into a route that can be followed. */
object TrailFinder {
    // Half the side of the square searched, in metres. Smaller squares make the shared servers answer sooner.
    private const val NEARBY_HALF_SIZE_M = 5_000
    private const val ROUTE_SEARCH_HALF_SIZE_M = 40_000
    private const val PATH_SEARCH_HALF_SIZE_M = 20_000
    private const val MAX_WAY_IDS = 300
    private const val COMPLETE_MARGIN_DEGREES = 0.04
    private const val MAX_PIECES = 1_500
    private const val LINE_POINTS = 600
    private const val CACHE_MS = 5 * 60_000L
    private const val ENOUGH_RESULTS = 3
    private const val TAG = "TrailFinder"

    private var cachedNearby: Triple<String, Long, List<OsmTrail>>? = null

    suspend fun nearby(lat: Double, lon: Double): Found<List<OsmTrail>> {
        // A few hundred metres of walking should not cost another request to a shared service.
        val key = "%.2f,%.2f".format(lat, lon)
        cachedNearby?.let { (k, at, trails) ->
            if (k == key && System.currentTimeMillis() - at < CACHE_MS) return Found.Ok(trails)
        }
        return ask(OverpassQueries.nearby(lat, lon, NEARBY_HALF_SIZE_M)) { reply ->
            OverpassParser.parseTrails(reply, lat, lon).also { cachedNearby = Triple(key, System.currentTimeMillis(), it) }
        }
    }

    /**
     * Names containing every typed word first; if that finds fewer than a few, names containing any of the
     * words as well (so "Lacamas Lake trail" still finds "Lacamas Heritage Trail"). Best matches come first.
     */
    suspend fun search(term: String, lat: Double, lon: Double): Found<List<OsmTrail>> {
        val terms = SearchTerms.parse(term)
        if (terms.isEmpty()) return Found.Failed("Type at least two letters.")

        val strict = ask(OverpassQueries.search(terms, lat, lon, ROUTE_SEARCH_HALF_SIZE_M, PATH_SEARCH_HALF_SIZE_M, matchAll = true)) {
            OverpassParser.parseTrails(it, lat, lon, query = term)
        }
        if (strict !is Found.Ok || terms.size == 1 || strict.value.size >= ENOUGH_RESULTS) return strict

        val broad = ask(OverpassQueries.search(terms, lat, lon, ROUTE_SEARCH_HALF_SIZE_M, PATH_SEARCH_HALF_SIZE_M, matchAll = false)) {
            OverpassParser.parseTrails(it, lat, lon, query = term)
        }
        return if (broad is Found.Ok) broad else strict // keep the strict results if the wider lookup fails
    }

    /** Downloads the trail's line, joins its pieces, and (best effort) adds terrain heights. */
    suspend fun buildRoute(trail: OsmTrail): Found<SavedRoute> {
        val geometry = when (val r = fetchGeometry(trail)) {
            is Found.Ok -> r.value
            is Found.Failed -> return r
        }
        if (geometry.segments.isEmpty()) return Found.Failed("OpenStreetMap has no line for that trail.")
        if (geometry.segments.size > MAX_PIECES) return Found.Failed("That trail is too long to follow in one piece. Try a shorter one.")

        val line = WayStitcher.stitch(geometry.segments)
        if (line.size < 2) return Found.Failed("OpenStreetMap has no line for that trail.")

        // A few hundred points describe the shape well and keep the elevation lookup to a handful of requests.
        val kept = PolylineSimplifier.limitTo(line, LINE_POINTS, startToleranceM = 3.0).map { line[it] }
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

    /**
     * A hiking route is fetched by its id. A path is fetched in two steps: first the pieces already found, by id
     * (quick, and enough to follow), then, as a bonus that may fail without harm, every other piece with the same
     * name nearby, so a long trail is not cut short.
     */
    private suspend fun fetchGeometry(trail: OsmTrail): Found<OsmGeometry> {
        if (trail.kind == OsmTrailKind.ROUTE) {
            return ask(OverpassQueries.routeGeometry(trail.osmId)) { OverpassParser.parseGeometry(it) }
        }
        if (trail.wayIds.isEmpty()) return Found.Failed("OpenStreetMap has no line for that trail.")

        val quick = when (val r = ask(OverpassQueries.pathsById(trail.wayIds.take(MAX_WAY_IDS))) { OverpassParser.parseGeometry(it) }) {
            is Found.Ok -> r.value
            is Found.Failed -> return r
        }
        val all = quick.segments.flatten()
        if (all.isEmpty()) return Found.Ok(quick)

        val query = OverpassQueries.pathsNamedIn(
            trail.name,
            south = all.minOf { it.lat } - COMPLETE_MARGIN_DEGREES,
            west = all.minOf { it.lon } - COMPLETE_MARGIN_DEGREES,
            north = all.maxOf { it.lat } + COMPLETE_MARGIN_DEGREES,
            east = all.maxOf { it.lon } + COMPLETE_MARGIN_DEGREES,
        )
        val complete = ask(query) { OverpassParser.parseGeometry(it) }
        return if (complete is Found.Ok && complete.value.segments.size >= quick.segments.size) complete else Found.Ok(quick)
    }

    private suspend fun <T> ask(ql: String, parse: (String) -> T): Found<T> =
        try {
            val reply = OverpassClient.query(ql)
            val remark = OverpassParser.errorRemark(reply)
            if (remark != null) Found.Failed("OpenStreetMap took too long on that one. Try a more specific name.")
            else Found.Ok(parse(reply))
        } catch (e: OverpassUnavailable) {
            Found.Failed(
                if (e.looksOffline) "No internet connection."
                else "OpenStreetMap's servers are busy or not answering. Try again in a minute.\n(${e.problems.joinToString("; ")})"
            )
        } catch (e: IOException) {
            Log.w(TAG, "Overpass request failed", e)
            Found.Failed("Could not reach OpenStreetMap (${e.javaClass.simpleName}). Try again.")
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Unexpected Overpass reply", e)
            Found.Failed("OpenStreetMap sent something unexpected. Try again in a moment.")
        }
}
