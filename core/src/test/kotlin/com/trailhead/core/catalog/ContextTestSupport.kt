package com.trailhead.core.catalog

import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.MapArea
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/** Runs a suspend function that never really suspends (everything here is in memory), without a coroutines library. */
fun <T> runNow(block: suspend () -> T): T {
    var outcome: Result<T>? = null
    block.startCoroutine(Continuation(EmptyCoroutineContext) { outcome = it })
    return outcome!!.getOrThrow()
}

fun boxesOverlap(a: MapArea, b: MapArea) = a.south <= b.north && a.north >= b.south && a.west <= b.east && a.east >= b.west

/** A small hand-made catalog: trails with lines, and the places where they meet. */
class FakeContextSource(
    private val trails: List<TrailRecord>,
    private val lines: Map<String, List<List<GeoPoint>>>,
    private val meetings: List<Triple<String, String, GeoPoint>>,
) : TrailContextSource {
    private val byUid = trails.associateBy { it.uid }

    override suspend fun trailsInBox(window: MapArea, includeRoads: Boolean): List<TrailRecord> =
        trails.filter { t ->
            (includeRoads || t.hiking) && lines[t.uid]?.let { ContextWindow.boundsOf(it) }?.let { boxesOverlap(it, window) } == true
        }

    override suspend fun links(uid: String): List<TrailLink> =
        meetings.filter { it.first == uid || it.second == uid }.mapNotNull { (a, b, p) ->
            // A meeting with a trail this little catalog does not contain is ignored, as the real one ignores unknown ids.
            byUid[if (a == uid) b else a]?.let { TrailLink(it, p.lat, p.lon, 1) }
        }

    override suspend fun geometries(uids: Collection<String>): Map<String, List<List<GeoPoint>>> =
        uids.mapNotNull { id -> lines[id]?.let { id to it } }.toMap()
}

fun fakeTrail(id: String, name: String, miles: Double = 2.0, hiking: Boolean = true) = TrailRecord(
    uid = "wa:$id", region = "wa", trailId = id, name = name, searchName = SearchText.indexText(name), lengthMiles = miles,
    lat = 45.0, lon = -121.99, fclass = "path", hiking = hiking, ref = null, osmId = null,
)

fun line(vararg points: Pair<Double, Double>): List<List<GeoPoint>> = listOf(points.map { GeoPoint(it.first, it.second) })
