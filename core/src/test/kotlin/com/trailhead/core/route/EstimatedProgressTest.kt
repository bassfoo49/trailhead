package com.trailhead.core.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EstimatedProgressTest {
    @Test fun normal() {
        assertEquals(0, estimatedProgressPercent(0.0, 5000.0))
        assertEquals(25, estimatedProgressPercent(1250.0, 5000.0))
        assertEquals(100, estimatedProgressPercent(5000.0, 5000.0))
    }

    @Test fun roundsDown() = assertEquals(99, estimatedProgressPercent(4999.0, 5000.0))

    @Test fun capsAtOneHundred() = assertEquals(100, estimatedProgressPercent(9000.0, 5000.0))

    @Test fun unusablePlannedDistance() {
        listOf(null, 0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY).forEach {
            assertNull("planned=$it", estimatedProgressPercent(100.0, it))
        }
    }

    @Test fun unusableRecordedDistance() {
        listOf(null, -1.0, Double.NaN, Double.POSITIVE_INFINITY).forEach {
            assertNull("recorded=$it", estimatedProgressPercent(it, 5000.0))
        }
    }
}
