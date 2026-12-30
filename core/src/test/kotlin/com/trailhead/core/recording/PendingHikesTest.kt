package com.trailhead.core.recording

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PendingHikesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun lateHikeGetsOnlyItsOwnAdditions() {
        val pending = PendingHikes(File(tmp.root, "pending-hike.json"))
        pending.bind("first")
        pending.save(pending.load().copy(trailName = "Ridge"))
        pending.bind("second")
        pending.save(pending.load().copy(trailName = "Creek"))

        assertEquals("Ridge", pending.forHike("first").trailName)
        pending.remove("first", pending.forHike("first"), fresh = true)
        assertEquals(null, pending.forHike("first").trailName)
        assertEquals("Creek", pending.forHike("second").trailName)
    }
}
