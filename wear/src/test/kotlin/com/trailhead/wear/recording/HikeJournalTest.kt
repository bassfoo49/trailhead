package com.trailhead.wear.recording

import com.trailhead.core.model.TrackPoint
import com.trailhead.core.recording.Journal
import com.trailhead.core.recording.JournalRecord
import com.trailhead.wear.service.HikeRecorder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HikeJournalTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun journalKeepsEveryPointThatTheDisplayListThins() {
        val journal = HikeJournal(tmp.root.resolve("recording/h.journal"))
        journal.append(JournalRecord.Header("h", 0L), force = true)
        val recorder = HikeRecorder(maxTrackPoints = 10)
        recorder.sink = { journal.append(it) }
        for (i in 0 until 60) recorder.addPoints(listOf(TrackPoint(i * 5_000L, 47.0 + i * 1e-4, -121.0)))
        journal.close()

        val saved = Journal.read(journal.file.readBytes())
        assertFalse(journal.failed)
        assertEquals(60, saved.records.filterIsInstance<JournalRecord.Point>().size)
        assert(recorder.recording.value.track.size <= 10)
    }
}
