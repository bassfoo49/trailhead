package com.trailhead.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProgressSlotTest {
    private val a = PlannedDistance("a", "r", 5000.0)
    private val b = PlannedDistance("b", "r", 8000.0)
    private val followed = ProgressSlot().received(a, null)

    @Test fun followThenStart() {
        assertNull(followed.distanceFor(null))
        assertEquals(5000.0, followed.hikeStarted(10).distanceFor(10))
    }

    @Test fun followDuringHike() = assertEquals(5000.0, ProgressSlot().received(a, 10).distanceFor(10))

    @Test fun notReusedByNextHikeEvenIfRedelivered() {
        val after = followed.hikeStarted(10).hikeEnded().received(a, null).hikeStarted(20)
        assertNull(after.distanceFor(20))
    }

    @Test fun followAgainWorksForNextHike() {
        val after = followed.hikeStarted(10).hikeEnded().received(b, null).hikeStarted(20)
        assertEquals(8000.0, after.distanceFor(20))
    }

    @Test fun hikeThatNeverEndedDoesNotLeak() = assertNull(followed.hikeStarted(10).hikeStarted(20).distanceFor(20))

    @Test fun failedStartKeepsTheValue() =
        assertEquals(5000.0, followed.hikeStarted(10).hikeAborted().hikeStarted(20).distanceFor(20))

    @Test fun stopFollowing() = assertNull(followed.hikeStarted(10).cleared().distanceFor(10))

    @Test fun endingAHikeWithoutAValueChangesNothing() = assertEquals(followed, followed.hikeEnded())
}
