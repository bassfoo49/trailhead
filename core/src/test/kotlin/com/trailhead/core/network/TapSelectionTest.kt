package com.trailhead.core.network

import org.junit.Assert.assertEquals
import org.junit.Test

class TapSelectionTest {
    private fun ids(vararg c: TapCandidate) = plausibleTaps(c.toList()).map { it.id }

    @Test fun clearlyNearestIsTakenEvenIfDisconnected() =
        assertEquals(listOf("far-from-route"), ids(TapCandidate("far-from-route", 1.0), TapCandidate("next", 8.0, true)))

    @Test fun closeOnesAreOfferedWithContinuingFirst() = assertEquals(
        listOf("next", "other"),
        ids(TapCandidate("other", 1.0), TapCandidate("next", 4.0, true), TapCandidate("away", 11.0)),
    )

    @Test fun marginIsExclusive() =
        assertEquals(listOf("a"), ids(TapCandidate("a", 2.0), TapCandidate("b", 2.0 + TAP_CLEAR_MARGIN_DP)))

    @Test fun nothingNearby() = assertEquals(emptyList<String>(), ids())

    @Test fun measuresToTheLineNotItsEnds() {
        val line = listOf(0.0 to 0.0, 10.0 to 0.0)
        assertEquals(3.0, distanceToPolyline(5.0, 3.0, line), 1e-9)
        assertEquals(5.0, distanceToPolyline(13.0, 4.0, line), 1e-9)
    }
}
