package com.trailhead.core.recording

import com.trailhead.core.gpx.GpxWriter
import com.trailhead.core.model.*
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SafeImportTest {
    @get:Rule val tmp = TemporaryFolder()

    private val pkg = HikePackage(
        summary = HikeSummary("h1", "Hike", 0L, 10L, 100.0, 10L, 0.0, 0.0),
        track = listOf(TrackPoint(1L, 47.0, -121.0), TrackPoint(9L, 47.1, -121.0)),
    )
    private val pending = HikeMeta(trailName = "Ridge", pinPhotos = mapOf("p" to "a.jpg"))
    private fun file(name: String) = File(tmp.root, "hikes/$name")

    @Test fun crashAfterEachStepThenRetryCompletes() {
        for (crashAt in SafeImport.Step.values()) {
            val root = tmp.newFolder(crashAt.name)
            runCatching {
                SafeImport(root) { if (it == crashAt) error("crash") }.import(pkg, pending) { _, _ -> }
            }
            SafeImport(root).import(pkg, pending) { _, _ -> }
            assertTrue(File(root, "hikes/h1.summary.json").readText().contains("Ridge"))
            assertTrue(File(root, "hikes/h1.meta.json").readText().contains("a.jpg"))
            assertTrue(File(root, "hikes-receipts/h1").exists())
        }
    }

    @Test fun repeatKeepsEditsAndLeavesNewerPendingAlone() {
        val importer = SafeImport(tmp.root)
        importer.import(pkg, pending) { _, _ -> }
        file("h1.summary.json").writeText("renamed")
        var touched = false
        val result = importer.import(pkg, HikeMeta(trailName = "Other")) { _, _ -> touched = true }
        assertEquals(SafeImport.Result.DUPLICATE, result)
        assertEquals("renamed", file("h1.summary.json").readText())
        assertFalse(touched)
    }

    @Test fun deletedHikeStaysDeleted() {
        val importer = SafeImport(tmp.root)
        importer.import(pkg, pending) { _, _ -> }
        File(tmp.root, "hikes").listFiles()!!.forEach { it.delete() }
        assertEquals(SafeImport.Result.DUPLICATE, importer.import(pkg, pending) { _, _ -> })
        assertFalse(file("h1.summary.json").exists())
    }

    @Test fun gpxSplitsOnlyAtGaps() {
        fun segments(gaps: List<TrackGap>) =
            GpxWriter.write("x", pkg.track, emptyList(), gaps = gaps).split("<trkseg>").size - 1
        assertEquals(1, segments(emptyList()))
        assertEquals(2, segments(listOf(TrackGap(2L, 8L, GapReason.INTERRUPTED))))
    }
}
