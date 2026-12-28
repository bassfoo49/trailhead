package com.trailhead.core.recording

import com.trailhead.core.model.TrackPoint
import com.trailhead.core.model.WatchTelemetry
import com.trailhead.core.model.Waypoint
import com.trailhead.core.model.WaypointSource
import com.trailhead.core.sync.TrailCodec
import java.util.zip.CRC32
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

/** One line of a hike's journal. New record types may be added; older readers skip them. */
@Serializable
sealed class JournalRecord {
    @Serializable @SerialName("header")
    data class Header(
        val hikeId: String,
        val startedAtMs: Long,
        val source: WaypointSource = WaypointSource.WATCH,
        val version: Int = Journal.VERSION,
    ) : JournalRecord()

    @Serializable @SerialName("point")
    data class Point(val point: TrackPoint) : JournalRecord()

    @Serializable @SerialName("sample")
    data class Sample(val sample: WatchTelemetry) : JournalRecord()

    @Serializable @SerialName("pin")
    data class Pin(val pin: Waypoint) : JournalRecord()

    @Serializable @SerialName("pause")
    data class Pause(val paused: Boolean, val atMs: Long) : JournalRecord()

    /** Recording carried on after the app had stopped. */
    @Serializable @SerialName("rejoined")
    data class Rejoined(val atMs: Long) : JournalRecord()

    @Serializable @SerialName("gps")
    data class Gps(val available: Boolean, val atMs: Long) : JournalRecord()

    /** Running totals; the last one read wins. */
    @Serializable @SerialName("totals")
    data class Totals(
        val atMs: Long,
        val distanceM: Double,
        val movingTimeMs: Long,
        val elevationGainM: Double,
        val steps: Long,
        val activeKcal: Double,
        val avgHeartRateBpm: Int? = null,
        val peakHeartRateBpm: Int? = null,
        val maxPressureDropHpa: Float? = null,
    ) : JournalRecord()

    @Serializable @SerialName("end")
    data class End(val endedAtMs: Long, val title: String) : JournalRecord()
}

/** Each line is a CRC-32 in hex, a space, the record as JSON and a newline. */
object Journal {
    const val VERSION = 1

    data class Contents(
        val records: List<JournalRecord>,
        val damaged: Int,
        val unknown: Int,
        /** Bytes up to the last whole line; cut the file here before appending again. */
        val wholeBytes: Int,
    ) {
        val header: JournalRecord.Header? get() = records.firstOrNull() as? JournalRecord.Header
    }

    fun line(record: JournalRecord): ByteArray {
        val json = TrailCodec.json.encodeToString<JournalRecord>(record)
        return "${checksum(json)} $json\n".toByteArray()
    }

    fun read(bytes: ByteArray): Contents {
        val records = ArrayList<JournalRecord>()
        var damaged = 0
        var unknown = 0
        var start = 0
        for (i in bytes.indices) {
            if (bytes[i] != '\n'.code.toByte()) continue
            val text = String(bytes, start, i - start)
            start = i + 1
            val json = text.drop(9)
            if (text.length < 10 || text.take(8) != checksum(json)) {
                damaged++
                continue
            }
            runCatching { TrailCodec.json.decodeFromString<JournalRecord>(json) }
                .onSuccess { records += it }
                .onFailure { unknown++ }
        }
        return Contents(records, damaged, unknown, start)
    }

    private fun checksum(json: String): String =
        CRC32().apply { update(json.toByteArray()) }.value.toString(16).padStart(8, '0')
}
