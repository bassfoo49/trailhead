package com.trailhead.core.catalog

import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.MapArea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The context builder against the shipped catalog, geometry and links. The expected views were worked out with an
 * independent reference implementation of the same rules, and include the Three Corner Rock chain from the brief.
 */
class TrailContextRealDataTest {
    private class FileSource(
        val records: List<TrailRecord>,
        geometry: List<GeometryRow>,
        linkRows: List<LinkRow>,
    ) : TrailContextSource {
        private val byId = records.associateBy { it.trailId }
        val rows = geometry.associateBy { it.trailId }
        private val parts = geometry.associate { it.trailId to PolylineCodec.decodeParts(it.polylines) }
        private val links = HashMap<String, MutableList<LinkRow>>().also { map ->
            linkRows.forEach { map.getOrPut(it.trailA) { ArrayList() } += it; map.getOrPut(it.trailB) { ArrayList() } += it }
        }

        override suspend fun trailsInBox(window: MapArea, includeRoads: Boolean): List<TrailRecord> =
            records.filter { r -> (includeRoads || r.hiking) && rows[r.trailId]?.fit?.let { boxesOverlap(it, window) } == true }

        override suspend fun links(uid: String): List<TrailLink> {
            val id = uid.removePrefix("wa:")
            return links[id].orEmpty().mapNotNull { l ->
                byId[if (l.trailA == id) l.trailB else l.trailA]?.let { TrailLink(it, l.lat, l.lon, l.shared) }
            }
        }

        override suspend fun geometries(uids: Collection<String>): Map<String, List<List<GeoPoint>>> =
            uids.mapNotNull { u -> parts[u.removePrefix("wa:")]?.let { u to it } }.toMap()

        fun record(name: String) = records.single { it.name == name }

        fun context(name: String, anchor: GeoPoint? = null, reference: GeoPoint? = null, margin: Double = 1.0): TrailContext {
            val trail = record(name)
            val row = rows.getValue(trail.trailId)
            return runNow {
                TrailContextBuilder.build(this, trail, PolylineCodec.decodeParts(row.polylines), row.fit, anchor, reference, margin, false)
            }!!
        }
    }

    private fun load(): FileSource? {
        val dir = listOf(File("../app/src/main/assets/catalog"), File("app/src/main/assets/catalog")).firstOrNull { it.isDirectory }
        val files = listOf("catalog", "geometry", "links").map { dir?.resolve("wa-hiking-$it-v2.2.csv") }
        if (files.any { it?.exists() != true }) return null
        val records = files[0]!!.reader(Charsets.UTF_8).use { CatalogCsv.parse("wa", it) }.records
        val geometry = files[1]!!.reader(Charsets.UTF_8).use { r -> GeometryCsv.rows(r).toList() }
        val links = files[2]!!.reader(Charsets.UTF_8).use { r -> LinksCsv.rows(r).toList() }
        // As on the phone: bridges and the like that join a hiking trail are shown with the hiking trails.
        val connectors = ConnectorRule.promoted(records, links)
        return FileSource(records.map { if (it.uid in connectors) it.copy(hiking = true) else it }, geometry, links)
    }

    private fun TrailContext.names(role: ContextRole) = trails.filter { it.role == role }.map { it.trail.name }.sorted()

    private fun junctionBetween(source: FileSource, a: String, b: String): GeoPoint {
        val link = runNow { source.links(source.record(a).uid) }.first { it.other.name == b }
        return GeoPoint(link.lat, link.lon)
    }

    /**
     * A check of the map data's connections only. It is not the route the owner walked (Rock Creek Pass, the Pacific
     * Crest Trail south, Three Corner Rock - North, then road CG1500A to the summit), and it says nothing about whether
     * any of these paths is open or maintained.
     */
    @Test
    fun theThreeCornerRockChainShowsAsDirectThenSecondRing() {
        val source = load()
        assumeTrue("catalog files not found from this working directory", source != null)

        val corner = source!!.context("Three Corner Rock Trail")
        assertEquals(listOf("Three Corner Rock Trail-North"), corner.names(ContextRole.DIRECT))
        assertEquals(listOf("Pacific Crest Trail"), corner.names(ContextRole.SECOND_RING))
        assertEquals(0, corner.count(ContextRole.NEARBY))
        assertEquals("Three Corner Rock Trail-North", corner.trails.single { it.role == ContextRole.SECOND_RING }.via!!.name)
        assertEquals("Within two steps of Pacific Crest Trail, through Three Corner Rock Trail-North.", corner.reach)
        assertFalse(corner.anchored)

        val north = source.context("Three Corner Rock Trail-North")
        assertEquals(listOf("Pacific Crest Trail", "Three Corner Rock Trail"), north.names(ContextRole.DIRECT))
        assertEquals(0, north.count(ContextRole.SECOND_RING))
        assertEquals(1, north.count(ContextRole.NEARBY))
        assertEquals("Connects directly to Pacific Crest Trail.", north.reach)
    }

    @Test
    fun theLongPacificCrestTrailIsViewedAroundAJunctionAndWidensOnRequest() {
        val source = load()
        assumeTrue("catalog files not found from this working directory", source != null)
        val junction = junctionBetween(source!!, "Pacific Crest Trail", "Three Corner Rock Trail-North")

        for (margin in listOf(1.0, 2.0)) {
            val view = source.context("Pacific Crest Trail", anchor = junction, margin = margin)
            assertTrue(view.anchored)
            assertEquals(listOf("Three Corner Rock Trail-North"), view.names(ContextRole.DIRECT))
            assertEquals(listOf("Three Corner Rock Trail"), view.names(ContextRole.SECOND_RING))
            assertEquals(1, view.count(ContextRole.NEARBY))
        }
        val wide = source.context("Pacific Crest Trail", anchor = junction, margin = 4.0)
        assertEquals(
            listOf(
                "Cedar Mountain Trail", "Heartbreak Ridge Trail", "Sedum Ridge Trail", "Snag Creek Trail",
                "Three Corner Rock Trail-North", "West Table Mountain Trail",
            ),
            wide.names(ContextRole.DIRECT),
        )
        assertEquals(listOf("Table Mountain Trail", "Three Corner Rock Trail"), wide.names(ContextRole.SECOND_RING))
        assertEquals(3, wide.count(ContextRole.NEARBY))

        // The long trail's lines are clipped: a few hundred points near the junction, not the whole 7,000 of the trail.
        assertTrue(wide.pageTrail.lines.sumOf { it.size } < 600)
    }

    @Test
    fun aLongTrailWithoutAnAnchorIsAnOverviewUntilAPlaceIsKnown() {
        val source = load()
        assumeTrue("catalog files not found from this working directory", source != null)

        val overview = source!!.context("Pacific Crest Trail")
        assertTrue(overview.overview)
        assertEquals(1, overview.trails.size)
        assertTrue(overview.junctions.size >= 182)

        val near = source.context("Pacific Crest Trail", reference = GeoPoint(45.74, -122.04))
        assertTrue(near.anchored)
        assertTrue("Three Corner Rock Trail-North" in near.names(ContextRole.DIRECT))

        val klickitat = source.context("Klickitat Trail")
        assertTrue(klickitat.overview)
        assertTrue(klickitat.junctions.isEmpty())
    }

    @Test
    fun theTrailsFromTheBriefHaveTheExpectedSurroundings() {
        val source = load()
        assumeTrue("catalog files not found from this working directory", source != null)

        val round = source!!.context("Round Lake Loop")
        assertEquals(listOf("Lacamas Park Trails", "Lake to Lake Trail", "Lilly Fields Trail"), round.names(ContextRole.DIRECT))
        assertEquals(10, round.count(ContextRole.SECOND_RING)) // McEnry Bridge is now among them
        assertEquals(0, round.moreSecondRing)

        val dog = source.context("Dog Mountain Trail")
        assertEquals(listOf("Augspurger Trail", "Dog-Augspurger Tie Trail", "Old Loggers' Trail"), dog.names(ContextRole.DIRECT))
        assertEquals(0, dog.count(ContextRole.SECOND_RING))
        assertEquals(0, dog.count(ContextRole.NEARBY))

        // name, direct, second ring, nearby (nearby may differ by one where a line just touches the window's edge)
        class Expected(val name: String, val direct: Int, val ring: Int, val nearby: Int)
        for (e in listOf(
            Expected("Round Lake Loop", 3, 10, 10), Expected("Mailbox Peak Trail", 1, 1, 10), Expected("Lake Serene Trail", 2, 1, 9),
            Expected("Lacamas Heritage Trail", 1, 0, 0), Expected("Ape Canyon Trail", 2, 0, 10), Expected("Elk Creek Trail", 1, 2, 2),
        )) {
            val view = source.context(e.name)
            assertEquals("${e.name} direct", e.direct, view.count(ContextRole.DIRECT))
            assertEquals("${e.name} second ring", e.ring, view.count(ContextRole.SECOND_RING))
            assertTrue("${e.name} nearby was ${view.count(ContextRole.NEARBY)}", view.count(ContextRole.NEARBY) in (e.nearby - 1)..(e.nearby + 1))
        }
    }

    @Test
    fun lacamasCreekConnectsThroughMcEnryBridge() {
        val source = load()
        assumeTrue("catalog files not found from this working directory", source != null)
        val view = source!!.context("Lacamas Creek Trail")
        assertEquals(listOf("McEnry Bridge"), view.names(ContextRole.DIRECT))
        assertEquals(listOf("Lake to Lake Trail"), view.names(ContextRole.SECOND_RING))
    }

    @Test
    fun lakeToLakeOpenedFromLacamasStaysAtLacamas() {
        val source = load()
        assumeTrue("catalog files not found from this working directory", source != null)
        val junction = junctionBetween(source!!, "Lake to Lake Trail", "McEnry Bridge")

        val from = source.context("Lake to Lake Trail", anchor = junction)
        assertEquals(45.597, ContextWindow.centre(from.window).lat, 0.01)
        assertTrue("McEnry Bridge" in from.names(ContextRole.DIRECT))
        assertTrue("Lacamas Park Trails" in from.names(ContextRole.DIRECT))

        // From a phone in Vancouver with no junction, the Vancouver place; with nothing to go on, the stored one as before.
        val phone = source.context("Lake to Lake Trail", reference = GeoPoint(45.63, -122.66))
        assertEquals(45.652, ContextWindow.centre(phone.window).lat, 0.01)
        assertEquals(47.598, ContextWindow.centre(source.context("Lake to Lake Trail").window).lat, 0.01)
    }

    @Test
    fun noTrailHasTwoRolesAndEveryDrawnTrailHasLines() {
        val source = load()
        assumeTrue("catalog files not found from this working directory", source != null)
        for (name in listOf("Round Lake Loop", "Lake Serene Trail", "Mailbox Peak Trail", "Three Corner Rock Trail")) {
            val view = source!!.context(name)
            assertEquals(view.trails.size, view.trails.map { it.trail.uid }.toSet().size)
            assertTrue(view.trails.all { it.lines.isNotEmpty() })
            assertEquals(1, view.count(ContextRole.SELECTED))
            assertNull(view.find("wa:no-such-trail"))
        }
    }
}
