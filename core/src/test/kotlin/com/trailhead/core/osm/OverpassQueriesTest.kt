package com.trailhead.core.osm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverpassQueriesTest {
    @Test
    fun nearbyAsksForRoutesAndPathsAroundThePoint() {
        val q = OverpassQueries.nearby(45.5152, -122.6784, 5_000)
        assertTrue(q.contains("[out:json]"))
        assertTrue(q.contains("relation[\"route\"=\"hiking\"][\"name\"]"))
        assertTrue(q.contains("relation[\"route\"=\"foot\"][\"name\"]"))
        assertTrue(q.contains("way[\"highway\"=\"path\"][\"name\"]"))
        // A rectangle (south,west,north,east) around the point, not a circle.
        val box = Regex("""\((45\.\d{5}),(-122\.\d{5}),(45\.\d{5}),(-122\.\d{5})\)""").find(q)
        assertTrue(box != null)
        val (south, west, north, east) = box!!.destructured
        assertTrue(south.toDouble() < 45.5152 && north.toDouble() > 45.5152)
        assertTrue(west.toDouble() < -122.6784 && east.toDouble() > -122.6784)
        assertFalse(q.contains("around"))
        assertTrue(q.contains("out tags center"))
        assertTrue(q.contains("sidewalk")) // pavements are excluded
    }

    @Test
    fun searchUsesACaseInsensitiveNameMatchAndTwoRadii() {
        val q = OverpassQueries.search(listOf("wildwood"), 45.0, -122.0, 40_000, 20_000, matchAll = true)
        assertTrue(q.contains("[\"name\"~\"wildwood\",i]"))
        assertFalse(q.contains("around"))
        // Routes get the larger square: the first relation line is wider than the first way line.
        fun width(line: String): Double {
            val m = Regex("""\((-?\d+\.\d+),(-?\d+\.\d+),(-?\d+\.\d+),(-?\d+\.\d+)\)""").find(line)!!.groupValues
            return m[4].toDouble() - m[2].toDouble()
        }
        val lines = q.lines()
        assertTrue(width(lines.first { it.contains("relation") }) > width(lines.first { it.contains("way[") }))
    }

    @Test
    fun matchAllRequiresEveryWordAndMatchAnyAcceptsOne() {
        val all = OverpassQueries.search(listOf("lacamas", "lake"), 45.6, -122.4, 40_000, 20_000, matchAll = true)
        assertTrue(all.contains("[\"name\"~\"lacamas\",i][\"name\"~\"lake\",i]"))
        val any = OverpassQueries.search(listOf("lacamas", "lake"), 45.6, -122.4, 40_000, 20_000, matchAll = false)
        assertTrue(any.contains("[\"name\"~\"lacamas|lake\",i]"))
    }

    @Test
    fun regularExpressionCharactersInASearchAreMatchedLiterally() {
        // "a.b" must not match "axb": the dot is escaped, and the backslash is doubled for the query language.
        assertEquals("a\\\\.b", OverpassQueries.regexLiteral("a.b"))
        assertEquals("what\\\\?", OverpassQueries.regexLiteral("what?"))
    }

    @Test
    fun quotesCannotBreakOutOfAQueryString() {
        val q = OverpassQueries.search(listOf("evil\" ); out;"), 45.0, -122.0, 1_000, 1_000, matchAll = true)
        assertFalse(q.contains("evil\" )"))
        assertTrue(q.contains("evil\\\""))
        assertEquals("say \\\"hi\\\"", OverpassQueries.quoted("say \"hi\""))
    }

    @Test
    fun exactValueFiltersComeBeforeTheSlowOnes() {
        // The service looks exact tag values up in an index; a pattern match first would make it scan.
        val q = OverpassQueries.search(listOf("lake"), 45.0, -122.0, 40_000, 20_000, matchAll = true)
        val line = q.lines().first { it.contains("way[\"highway\"=\"path\"]") }
        assertTrue(line.indexOf("\"highway\"=\"path\"") < line.indexOf("\"name\"~"))
        assertTrue(line.indexOf("\"name\"~") < line.lastIndexOf("("))
    }

    @Test
    fun everyPathTypeIsAskedFor() {
        val q = OverpassQueries.nearby(45.0, -122.0, 1_000)
        listOf("path", "footway", "track", "bridleway").forEach { assertTrue(q.contains("[\"highway\"=\"$it\"]")) }
    }

    @Test
    fun geometryIsFetchedByIdWithoutAnySearching() {
        assertTrue(OverpassQueries.routeGeometry(1234L).contains("relation(1234)"))
        val q = OverpassQueries.pathsById(listOf(11L, 12L, 99L))
        assertTrue(q.contains("way(id:11,12,99)"))
        assertTrue(q.contains("out geom"))
        assertFalse(q.contains("around"))
        assertFalse(q.contains("~"))
    }

    @Test
    fun theRestOfAPathIsFoundByExactNameInsideARectangle() {
        val q = OverpassQueries.pathsNamedIn("Wildwood \"Trail\"", 45.4, -122.8, 45.6, -122.6)
        assertTrue(q.contains("way[\"name\"=\"Wildwood \\\"Trail\\\"\"]"))
        assertTrue(q.contains("(45.40000,-122.80000,45.60000,-122.60000)"))
        assertTrue(q.indexOf("\"name\"=") < q.indexOf("\"highway\"~")) // exact name first
    }

    @Test(expected = IllegalArgumentException::class)
    fun fetchingNoWaysIsRefused() {
        OverpassQueries.pathsById(emptyList())
    }
}
