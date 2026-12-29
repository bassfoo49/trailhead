package com.trailhead.wear.recording

import com.trailhead.core.recording.Journal
import com.trailhead.core.recording.JournalRecord
import com.trailhead.core.model.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OutboxTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun journal(id: String, ended: Boolean) {
        val records = listOfNotNull(
            JournalRecord.Header(id, 0L),
            JournalRecord.Point(TrackPoint(1L, 47.0, -121.0)),
            JournalRecord.End(2L, "Hike").takeIf { ended },
        )
        val file = tmp.root.resolve("recording/$id.journal").apply { parentFile!!.mkdirs() }
        records.forEach { file.appendBytes(Journal.line(it)) }
    }

    @Test fun keepsHikesUntilAcknowledgedAndOneBackup() {
        val outbox = Outbox(tmp.root)
        journal("a", ended = true)
        journal("b", ended = true)
        journal("c", ended = false)
        outbox.recoverFinished()
        assertEquals(setOf("a.pkg", "b.pkg"), outbox.waiting().map { it.name }.toSet())
        assertTrue(tmp.root.resolve("recording/c.journal").exists())
        outbox.acknowledge("a")
        outbox.acknowledge("b")
        assertTrue(outbox.waiting().isEmpty())
        assertEquals(listOf("b.pkg"), tmp.root.resolve("outbox-sent").list()!!.toList())
    }

    @Test fun interruptedHikeIsOfferedOnceAndItsJournalIsKept() {
        val outbox = Outbox(tmp.root)
        journal("c", ended = false)
        val pkg = outbox.recoverable { "Partial" }.single()
        assertTrue(pkg.summary.incomplete)
        outbox.add(pkg)
        assertTrue(outbox.recoverable { "Partial" }.isEmpty())
        assertTrue(tmp.root.resolve("recording/c.kept").exists())
    }
}
