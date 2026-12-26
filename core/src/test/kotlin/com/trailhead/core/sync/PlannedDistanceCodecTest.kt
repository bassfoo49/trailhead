package com.trailhead.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlannedDistanceCodecTest {
    @Test fun roundTrips() {
        val planned = PlannedDistance.of("f1", "r1", 5000.0)
        assertEquals(planned, TrailCodec.decodePlannedDistanceOrNull(TrailCodec.encode(planned)))
        val ack = PlannedDistanceAck("f1")
        assertEquals(ack, TrailCodec.decodePlannedDistanceAckOrNull(TrailCodec.encode(ack)))
    }

    @Test fun unusableDistanceIsSentAsMissing() {
        listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY).forEach {
            val planned = PlannedDistance.of("f1", "r1", it)
            assertNull("distance=$it", TrailCodec.decodePlannedDistanceOrNull(TrailCodec.encode(planned))?.distanceM)
        }
    }

    @Test fun missingDistanceAndUnknownKeysDecode() {
        val decoded = TrailCodec.decodePlannedDistanceOrNull("""{"followId":"f1","routeId":"r1","later":1}""".toByteArray())
        assertEquals(PlannedDistance("f1", "r1", null), decoded)
    }

    @Test fun badBytesGiveNull() {
        assertNull(TrailCodec.decodePlannedDistanceOrNull("not json".toByteArray()))
        assertNull(TrailCodec.decodePlannedDistanceOrNull("""{"routeId":"r1"}""".toByteArray()))
        assertNull(TrailCodec.decodePlannedDistanceAckOrNull(ByteArray(0)))
    }
}
