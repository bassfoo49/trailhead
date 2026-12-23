package com.trailhead.core.catalog

import com.trailhead.core.geo.GeoPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailContextBuilderTest {
    // The page trail runs east-west about one mile, at latitude 45. Everything else is placed around it.
    private val page = fakeTrail("1", "Page Trail")
    private val pageLines = line(45.0 to -122.0, 45.0 to -121.98)
    private val direct = fakeTrail("2", "Direct Trail")          // crosses the page trail at (45.0, -121.99)
    private val ring = fakeTrail("3", "Ring Trail")              // meets Direct Trail at (45.004, -121.99)
    private val nearby = fakeTrail("4", "Nearby Trail")          // crosses the window, no junction with anything
    private val farLinked = fakeTrail("5", "Far Linked Trail")   // meets the page trail 14 miles away
    private val thirdStep = fakeTrail("6", "Third Step Trail")   // meets Ring Trail only
    private val road = fakeTrail("7", "RD 2030", hiking = false) // meets the page trail
    private val far = fakeTrail("8", "Far Trail")                // nowhere near

    private val lines = mapOf(
        page.uid to pageLines,
        direct.uid to line(44.995 to -121.99, 45.005 to -121.99),
        ring.uid to line(45.004 to -121.99, 45.004 to -121.97),
        nearby.uid to line(44.998 to -121.985, 45.003 to -121.985),
        farLinked.uid to line(45.20 to -121.99, 45.21 to -121.99),
        thirdStep.uid to line(46.0 to -121.0, 46.01 to -121.0),
        road.uid to line(44.996 to -121.995, 45.004 to -121.995),
        far.uid to line(47.0 to -120.0, 47.01 to -120.0),
    )
    private val meetings = listOf(
        Triple(page.uid, direct.uid, GeoPoint(45.0, -121.99)),
        Triple(direct.uid, ring.uid, GeoPoint(45.004, -121.99)),
        Triple(page.uid, farLinked.uid, GeoPoint(45.2, -121.99)),
        Triple(ring.uid, thirdStep.uid, GeoPoint(46.0, -121.0)),
        Triple(page.uid, road.uid, GeoPoint(45.0, -121.995)),
    )
    private val source = FakeContextSource(listOf(page, direct, ring, nearby, farLinked, thirdStep, road, far), lines, meetings)

    private fun build(margin: Double = 1.0, roads: Boolean = false, anchor: GeoPoint? = null, reference: GeoPoint? = null) =
        runNow { TrailContextBuilder.build(source, page, pageLines, null, anchor, reference, margin, roads) }!!

    private fun names(context: TrailContext, role: ContextRole) = context.trails.filter { it.role == role }.map { it.trail.name }

    @Test
    fun eachTrailGetsExactlyOneRoleFromJunctionsAlone() {
        val context = build()
        assertEquals(listOf("Page Trail"), names(context, ContextRole.SELECTED))
        assertEquals(listOf("Direct Trail"), names(context, ContextRole.DIRECT))
        assertEquals(listOf("Ring Trail"), names(context, ContextRole.SECOND_RING))
        assertEquals(listOf("Nearby Trail"), names(context, ContextRole.NEARBY))
        assertEquals(context.trails.size, context.trails.map { it.trail.uid }.toSet().size)
    }

    @Test
    fun aTrailThreeStepsAwayAndOneFarAwayDoNotAppear() {
        val all = build().trails.map { it.trail.name }
        assertFalse("Third Step Trail" in all)
        assertFalse("Far Trail" in all)
    }

    @Test
    fun aConnectedTrailWhoseJunctionIsOutsideTheWindowIsNotDirect() {
        assertFalse("Far Linked Trail" in build().trails.map { it.trail.name })
    }

    @Test
    fun aSecondRingTrailRemembersWhichTrailItIsConnectedThrough() {
        val second = build().trails.single { it.role == ContextRole.SECOND_RING }
        assertEquals("Direct Trail", second.via!!.name)
        assertEquals(1, second.junctions)
        assertEquals("Connected through Direct Trail. No mapped junction with this trail.", ContextText.relationship(second))
    }

    @Test
    fun junctionDotsAreStrongWithThePageTrailAndWeakBeyondIt() {
        val dots = build().junctions
        assertEquals(2, dots.size)
        assertTrue(dots.single { it.withPage }.point.lat == 45.0)
        assertTrue(dots.single { !it.withPage }.point.lat == 45.004)
    }

    @Test
    fun roadsAreLeftOutUnlessAskedFor() {
        assertFalse("RD 2030" in build().trails.map { it.trail.name })
        val withRoads = build(roads = true)
        assertTrue(withRoads.trails.any { it.trail.name == "RD 2030" && it.role == ContextRole.DIRECT })
    }

    @Test
    fun theViewIsOrderedNearestFirstWithinEachRole() {
        val near = fakeTrail("20", "Near Nearby")
        val farther = fakeTrail("21", "Farther Nearby")
        val withTwo = FakeContextSource(
            listOf(page, near, farther),
            mapOf(page.uid to pageLines, near.uid to line(45.0005 to -121.99, 45.0006 to -121.99), farther.uid to line(45.012 to -121.99, 45.013 to -121.99)),
            emptyList(),
        )
        val context = runNow { TrailContextBuilder.build(withTwo, page, pageLines, null, null, null, 1.0, false) }!!
        assertEquals(listOf("Near Nearby", "Farther Nearby"), names(context, ContextRole.NEARBY))
    }

    @Test
    fun aWiderViewBringsInTrailsThatWereOutOfSight() {
        val edge = fakeTrail("30", "Edge Trail")
        val wide = FakeContextSource(listOf(page, edge), mapOf(page.uid to pageLines, edge.uid to line(45.04 to -121.99, 45.05 to -121.99)), emptyList())
        fun nearbyAt(m: Double) = runNow { TrailContextBuilder.build(wide, page, pageLines, null, null, null, m, false) }!!.count(ContextRole.NEARBY)
        assertEquals(0, nearbyAt(1.0))
        assertEquals(0, nearbyAt(2.0))
        assertEquals(1, nearbyAt(4.0))
    }

    @Test
    fun theSecondRingAndTheNearbyLayerAreCapped() {
        val extra = (1..20).map { fakeTrail("1$it", "Ring $it") }
        val noise = (1..50).map { fakeTrail("2$it", "Noise $it") }
        val all = listOf(page, direct) + extra + noise
        val geometry = mutableMapOf(page.uid to pageLines, direct.uid to line(44.995 to -121.99, 45.005 to -121.99))
        extra.forEachIndexed { i, t -> geometry[t.uid] = line(45.001 + i * 0.0003 to -121.99, 45.001 + i * 0.0003 to -121.97) }
        noise.forEachIndexed { i, t -> geometry[t.uid] = line(44.99 + i * 0.0004 to -121.995, 44.99 + i * 0.0004 to -121.996) }
        val meet = mutableListOf(Triple(page.uid, direct.uid, GeoPoint(45.0, -121.99)))
        extra.forEachIndexed { i, t -> meet += Triple(direct.uid, t.uid, GeoPoint(45.001 + i * 0.0003, -121.99)) }
        val context = runNow {
            TrailContextBuilder.build(FakeContextSource(all, geometry, meet), page, pageLines, null, null, null, 1.0, false)
        }!!
        assertEquals(TrailContextBuilder.SECOND_RING_CAP, context.count(ContextRole.SECOND_RING))
        assertEquals(8, context.moreSecondRing)
        assertEquals(TrailContextBuilder.NEARBY_CAP, context.count(ContextRole.NEARBY))
        assertEquals(10, context.moreNearby)
    }

    @Test
    fun linesAreClippedToTheWindowButSegmentsThatCrossItAreKept() {
        val longLine = FakeContextSource(
            listOf(page, nearby),
            mapOf(page.uid to pageLines, nearby.uid to line(44.0 to -121.985, 44.5 to -121.985, 44.9 to -121.985, 45.1 to -121.985, 45.6 to -121.985, 46.0 to -121.985)),
            emptyList(),
        )
        val context = runNow { TrailContextBuilder.build(longLine, page, pageLines, null, null, null, 1.0, false) }!!
        val drawn = context.trails.single { it.role == ContextRole.NEARBY }.lines.single()
        // Only the segment from 44.9 to 45.1 touches the window (about 44.9855 to 45.0145): two points are left.
        assertEquals(listOf(44.9, 45.1), drawn.map { it.lat })
    }

    @Test
    fun aLongTrailWithNothingToAnchorOnGetsAnOverviewOnly() {
        val long = fakeTrail("1", "Page Trail", miles = 30.0)
        val context = runNow { TrailContextBuilder.build(source, long, pageLines, null, null, null, 1.0, false) }!!
        assertTrue(context.overview)
        assertEquals(1, context.trails.size)
        assertEquals(2, context.junctions.size) // both of the page trail's hiking junctions, wherever they are
        assertFalse(context.anchored)
    }

    @Test
    fun aLongTrailIsAnchoredOnTheJunctionItWasReachedThrough() {
        val long = fakeTrail("1", "Page Trail", miles = 30.0)
        val anchor = GeoPoint(45.0, -121.99)
        val context = runNow { TrailContextBuilder.build(source, long, pageLines, null, anchor, null, 1.0, false) }!!
        assertTrue(context.anchored)
        assertFalse(context.overview)
        assertEquals(45.0, ContextWindow.centre(context.window).lat, 1e-9)
        assertEquals(-121.99, ContextWindow.centre(context.window).lon, 1e-9)
        assertEquals(listOf("Direct Trail"), names(context, ContextRole.DIRECT))
    }

    @Test
    fun withoutAnAnchorALongTrailUsesTheJunctionNearestTheReference() {
        val long = fakeTrail("1", "Page Trail", miles = 30.0)
        val context = runNow { TrailContextBuilder.build(source, long, pageLines, null, null, GeoPoint(45.19, -121.99), 1.0, false) }!!
        assertTrue(context.anchored)
        assertEquals(45.2, ContextWindow.centre(context.window).lat, 1e-9) // the junction with Far Linked Trail, not the nearer-to-trail ones
    }

    @Test
    fun aTrailBiggerThanTenMilesAcrossAlsoNeedsAnAnchor() {
        val trail = fakeTrail("1", "Page Trail", miles = 12.0) // not a long trail: only its area decides
        val under = line(45.0 to -122.0, 45.0 to -121.8)       // about 9.8 miles across
        val over = line(45.0 to -122.0, 45.2 to -121.8)        // about 17 miles across
        assertFalse(ContextWindow.needsAnchor(trail, ContextWindow.boundsOf(under)!!))
        assertTrue(ContextWindow.needsAnchor(trail, ContextWindow.boundsOf(over)!!))
    }

    @Test
    fun aTrailWithNoLinesHasNoContext() {
        assertNull(runNow { TrailContextBuilder.build(source, page, emptyList(), null, null, null, 1.0, false) })
    }

    @Test
    fun theReachLineNamesLongTrailsWithinTwoSteps() {
        val longRing = fakeTrail("3", "Ring Trail", miles = 90.0)
        val s = FakeContextSource(listOf(page, direct, longRing), lines + (longRing.uid to line(45.004 to -121.99, 45.004 to -121.97)), meetings)
        val context = runNow { TrailContextBuilder.build(s, page, pageLines, null, null, null, 1.0, false) }!!
        assertEquals("Within two steps of Ring Trail, through Direct Trail.", context.reach)
        val longDirect = fakeTrail("2", "Direct Trail", miles = 40.0)
        val s2 = FakeContextSource(listOf(page, longDirect), mapOf(page.uid to pageLines, longDirect.uid to lines.getValue(direct.uid)), listOf(meetings[0]))
        val context2 = runNow { TrailContextBuilder.build(s2, page, pageLines, null, null, null, 1.0, false) }!!
        assertEquals("Connects directly to Direct Trail.", context2.reach)
        assertNull(build().reach)
    }

    @Test
    fun reachLinesListSeveralTrailsSensibly() {
        fun t(n: String) = fakeTrail(n.take(2), n, miles = 50.0)
        assertEquals("Connects directly to A and B.", ReachLine.build(listOf(t("A"), t("B")), emptyList()))
        assertEquals("Connects directly to A, B and 1 more.", ReachLine.build(listOf(t("A"), t("B"), t("C")), emptyList()))
        assertEquals("Within two steps of A and B.", ReachLine.build(emptyList(), listOf(t("A") to t("V"), t("B") to t("W"))))
        assertNull(ReachLine.build(emptyList(), emptyList()))
    }

    @Test
    fun relationshipTextSaysHowEachRoleRelates() {
        val c = build()
        val direct = c.trails.single { it.role == ContextRole.DIRECT }
        assertTrue(ContextText.relationship(direct).startsWith("Connected to this trail at one junction"))
        assertEquals("Nearby. No mapped junction with this trail.", ContextText.relationship(c.trails.single { it.role == ContextRole.NEARBY }))
        assertEquals("This trail.", ContextText.relationship(c.pageTrail))
        assertNotNull(c.find("wa:2"))
        assertNull(c.find("wa:999"))
    }

    @Test
    fun theWindowGrowsByTheChosenMargin() {
        val narrow = ContextWindow.expand(ContextWindow.boundsOf(pageLines)!!, 1.0)
        val wide = ContextWindow.expand(ContextWindow.boundsOf(pageLines)!!, 4.0)
        // The page trail runs due east-west, so the window is only as tall as the margins: 4 miles is exactly four times 1 mile.
        assertEquals(4.0 * (narrow.north - narrow.south), wide.north - wide.south, 1e-9)
        assertEquals("1 mile", ContextWindow.marginLabel(1.0))
        assertEquals("4 miles", ContextWindow.marginLabel(4.0))
    }

    // A trail used in two places far apart; the stored box is the far one, as happens with Lake to Lake Trail.
    private val twoPlaces = pageLines + line(47.0 to -120.0, 47.0 to -119.98)
    private val farBox = ContextWindow.boundsOf(line(47.0 to -120.0, 47.0 to -119.98))

    private fun scattered(anchor: GeoPoint? = null, reference: GeoPoint? = null, miles: Double = 2.0) = runNow {
        TrailContextBuilder.build(source, fakeTrail("1", "Page Trail", miles = miles), twoPlaces, farBox, anchor, reference, 1.0, false)
    }!!

    @Test
    fun aScatteredTrailIsFramedWhereItWasReachedFrom() {
        val context = scattered(anchor = GeoPoint(45.0, -121.99))
        assertEquals(45.0, ContextWindow.centre(context.window).lat, 0.01)
        assertEquals(listOf("Direct Trail"), names(context, ContextRole.DIRECT))
        assertFalse(context.anchored) // framed on the local pieces, not treated as a long trail
    }

    @Test
    fun withoutAJunctionThePlaceSearchedChoosesTheArea() {
        assertEquals(45.0, ContextWindow.centre(scattered(reference = GeoPoint(45.3, -122.0)).window).lat, 0.01)
    }

    @Test
    fun withNoContextAScatteredTrailKeepsItsStoredArea() {
        assertEquals(47.0, ContextWindow.centre(scattered().window).lat, 0.01)
    }

    @Test
    fun aLongScatteredTrailStillAnchorsOnTheJunctionItself() {
        val context = scattered(anchor = GeoPoint(45.0, -121.99), miles = 90.0)
        assertTrue(context.anchored)
        assertEquals(-121.99, ContextWindow.centre(context.window).lon, 1e-9)
    }
}
