package com.trailhead.core.catalog

import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.MapArea

/**
 * Builds the view for the Trail In Context card: the page trail, the trails it meets, the trails one step further, and
 * dimmed nearby lines. Roles come only from mapped junctions; closeness never makes a trail "connected".
 */
object TrailContextBuilder {
    const val SECOND_RING_CAP = 12
    const val NEARBY_CAP = 40

    /** Safety limit on how many nearby candidates are decoded in a very dense place. */
    private const val CANDIDATE_CAP = 250

    private class RingLink(val via: TrailRecord, val point: GeoPoint)

    /**
     * @param anchor the junction the user arrived through, for a trail that has no useful size of its own
     * @param reference the place searched or the phone, used to pick an anchor when none was given; never the trail's own point
     * @return null if the page trail has no lines to draw
     */
    suspend fun build(
        source: TrailContextSource,
        page: TrailRecord,
        pageParts: List<List<GeoPoint>>,
        pageFit: MapArea?,
        anchor: GeoPoint?,
        reference: GeoPoint?,
        marginMiles: Double,
        includeRoads: Boolean,
    ): TrailContext? {
        // A trail used in several places is framed on the one the user came from (the junction), or else the one nearest
        // the place searched or the phone. With neither, the stored box stands. Long trails are anchored below instead.
        val local = if (TrailPage.isLong(page)) null else TrailClusters.areaNearest(pageParts, anchor ?: reference)
        val ownBox = local ?: pageFit ?: ContextWindow.boundsOf(pageParts) ?: return null
        val pageLinks = source.links(page.uid).filter { includeRoads || it.other.hiking }
        val needsAnchor = ContextWindow.needsAnchor(page, ownBox)
        val anchorPoint = if (needsAnchor) anchor ?: ContextAnchor.nearestJunction(pageLinks, reference) else null

        if (needsAnchor && anchorPoint == null) return overview(page, pageParts, ownBox, pageLinks, marginMiles)

        val window = if (anchorPoint != null) ContextWindow.around(anchorPoint, marginMiles) else ContextWindow.expand(ownBox, marginMiles)
        val centre = ContextWindow.centre(window)
        fun miles(p: GeoPoint) = GeoSearch.milesBetween(centre.lat, centre.lon, p.lat, p.lon)

        // Direct: trails that share a junction with the page trail somewhere inside the window.
        val directLinks = pageLinks.filter { ContextWindow.contains(window, it.lat, it.lon) }.groupBy { it.other.uid }

        // Second ring: through each direct trail, the trails it meets (inside the window) that are not already in the view.
        val ring = LinkedHashMap<String, Pair<TrailRecord, MutableList<RingLink>>>()
        for ((uid, rows) in directLinks) {
            val via = rows.first().other
            for (link in source.links(uid)) {
                val other = link.other
                if (other.uid == page.uid || other.uid in directLinks) continue
                if (!includeRoads && !other.hiking) continue
                if (!ContextWindow.contains(window, link.lat, link.lon)) continue
                ring.getOrPut(other.uid) { other to ArrayList() }.second += RingLink(via, GeoPoint(link.lat, link.lon))
            }
        }
        val ringSorted = ring.values.sortedBy { (_, links) -> links.minOf { miles(it.point) } }
        val ringShown = ringSorted.take(SECOND_RING_CAP)

        // Nearby: everything else whose area overlaps the window.
        var nearbyCandidates = source.trailsInBox(window, includeRoads)
            .filter { it.uid != page.uid && it.uid !in directLinks && it.uid !in ring }
        if (nearbyCandidates.size > CANDIDATE_CAP) {
            nearbyCandidates = nearbyCandidates.sortedBy { miles(GeoPoint(it.lat, it.lon)) }.take(CANDIDATE_CAP)
        }

        val geometries = source.geometries(directLinks.keys + ringShown.map { it.first.uid } + nearbyCandidates.map { it.uid })

        val trails = ArrayList<ContextTrail>()
        trails += ContextTrail(
            trail = page, role = ContextRole.SELECTED, lines = ContextWindow.clip(pageParts, window),
            via = null, junctions = 0, nearestMiles = 0.0, anchor = anchorPoint ?: centre,
        )

        val direct = directLinks.mapNotNull { (uid, rows) ->
            val lines = ContextWindow.clip(geometries[uid].orEmpty(), window)
            if (lines.isEmpty()) return@mapNotNull null
            val points = rows.map { GeoPoint(it.lat, it.lon) }
            val nearest = points.minByOrNull { miles(it) }!!
            ContextTrail(rows.first().other, ContextRole.DIRECT, lines, null, rows.size, miles(nearest), nearest)
        }.sortedBy { it.nearestMiles }
        trails += direct

        val second = ringShown.mapNotNull { (trail, links) ->
            val lines = ContextWindow.clip(geometries[trail.uid].orEmpty(), window)
            if (lines.isEmpty()) return@mapNotNull null
            val nearest = links.minByOrNull { miles(it.point) }!!
            ContextTrail(trail, ContextRole.SECOND_RING, lines, nearest.via, links.size, miles(nearest.point), nearest.point)
        }
        trails += second

        val nearbyAll = nearbyCandidates.mapNotNull { trail ->
            val lines = ContextWindow.clip(geometries[trail.uid].orEmpty(), window)
            if (lines.isEmpty()) return@mapNotNull null
            val closest = lines.flatten().minByOrNull { miles(it) }!!
            ContextTrail(trail, ContextRole.NEARBY, lines, null, 0, miles(closest), closest)
        }.sortedBy { it.nearestMiles }
        trails += nearbyAll.take(NEARBY_CAP)

        // Junction dots: strong where the page trail meets a direct trail, weak where a direct trail meets a second-ring trail.
        val seen = HashSet<String>()
        val junctions = ArrayList<ContextJunction>()
        fun addJunction(p: GeoPoint, withPage: Boolean) {
            if (seen.add("%.5f,%.5f".format(p.lat, p.lon))) junctions += ContextJunction(p, withPage)
        }
        directLinks.values.flatten().forEach { addJunction(GeoPoint(it.lat, it.lon), true) }
        ringShown.forEach { (_, links) -> links.forEach { addJunction(it.point, false) } }

        // Reach counts every direct and second-ring trail, including second-ring trails the cap left undrawn.
        val reach = ReachLine.build(
            directLong = directLinks.values.map { it.first().other }.filter { TrailPage.isLong(it) },
            secondLong = ring.values.filter { TrailPage.isLong(it.first) }.map { (trail, links) -> trail to links.minByOrNull { miles(it.point) }!!.via },
        )

        return TrailContext(
            page = page, window = window, trails = trails, junctions = junctions,
            moreSecondRing = ringSorted.size - second.size, moreNearby = nearbyAll.size - NEARBY_CAP.coerceAtMost(nearbyAll.size),
            anchored = anchorPoint != null, overview = false, reach = reach, marginMiles = marginMiles,
        )
    }

    /** A long or large trail with nothing to anchor on: the whole trail and its junctions, and no surroundings. */
    private fun overview(page: TrailRecord, parts: List<List<GeoPoint>>, ownBox: MapArea, pageLinks: List<TrailLink>, margin: Double): TrailContext {
        val window = ContextWindow.boundsOf(parts) ?: ownBox
        val centre = ContextWindow.centre(window)
        val pageTrail = ContextTrail(page, ContextRole.SELECTED, parts, null, 0, 0.0, centre)
        val longDirect = pageLinks.map { it.other }.filter { TrailPage.isLong(it) }
        return TrailContext(
            page = page, window = window, trails = listOf(pageTrail),
            junctions = pageLinks.map { ContextJunction(GeoPoint(it.lat, it.lon), true) },
            moreSecondRing = 0, moreNearby = 0, anchored = false, overview = true,
            reach = ReachLine.build(longDirect, emptyList()), marginMiles = margin,
        )
    }
}
