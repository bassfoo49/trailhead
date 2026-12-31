package com.trailhead.core.diag

import com.trailhead.core.sync.TrailCodec
import java.util.zip.CRC32
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlin.math.*

/** One line of a GPS experiment file. [type] is "start", "fix", "event" or "end". */
@Serializable
data class GpsLine(
    val type: String,
    val wallMs: Long,
    /** Time since boot when the app received this line. */
    val receivedNanos: Long,
    val provider: String? = null,
    val fixWallMs: Long? = null,
    val fixNanos: Long? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val accuracyM: Float? = null,
    val altitudeM: Double? = null,
    val verticalAccuracyM: Float? = null,
    val speedMps: Float? = null,
    val batchSize: Int? = null,
    val batteryPct: Int? = null,
    val charging: Boolean? = null,
    val note: String? = null,
)

data class ProviderSummary(
    val provider: String,
    val fixes: Int,
    val duplicates: Int,
    val outOfOrder: Int,
    val firstFixSec: Double?,
    val medianGapSec: Double,
    val maxGapSec: Double,
    val gapsOver15: Int,
    val medianDelaySec: Double,
    val maxDelaySec: Double,
    val medianAccuracyM: Float?,
    val p95AccuracyM: Float?,
    val distanceM: Double,
    /** Farthest any accurate fix was from the first one: drift, if the phone stood still. */
    val spreadM: Double,
)

/** Append-only lines, each with a CRC-32, so a torn or damaged line never hides the others. */
object GpsTestLog {
    fun encode(line: GpsLine): String {
        val json = TrailCodec.json.encodeToString(line)
        return "${crc(json)} $json\n"
    }

    fun read(text: String): List<GpsLine> = text.split('\n').dropLast(1).mapNotNull {
        val json = it.drop(9)
        if (it.length < 10 || it.take(8) != crc(json)) null
        else runCatching { TrailCodec.json.decodeFromString<GpsLine>(json) }.getOrNull()
    }

    /** Experimental figures. Distance ignores poor fixes and small wobbles around the last anchor. */
    fun summarize(lines: List<GpsLine>): List<ProviderSummary> {
        val start = lines.firstOrNull { it.type == "start" }?.receivedNanos
        return lines.filter { it.type == "fix" && it.fixNanos != null && it.provider != null }
            .groupBy { it.provider!! }
            .map { (provider, received) ->
                val unique = received.distinctBy { it.fixNanos }
                val ordered = unique.sortedBy { it.fixNanos }
                val gaps = ordered.zipWithNext { a, b -> (b.fixNanos!! - a.fixNanos!!) / 1e9 }
                val delays = unique.map { (it.receivedNanos - it.fixNanos!!) / 1e9 }
                val accuracy = unique.mapNotNull { it.accuracyM }.sorted()
                val good = ordered.filter { (it.accuracyM ?: 999f) <= 30f && it.lat != null && it.lon != null }
                var anchor = good.firstOrNull()
                var distance = 0.0
                for (fix in good) {
                    val from = anchor ?: break
                    val moved = meters(from, fix)
                    val noise = hypot(from.accuracyM!!.toDouble(), fix.accuracyM!!.toDouble())
                    if (moved > max(5.0, 0.5 * noise)) {
                        distance += moved
                        anchor = fix
                    }
                }
                ProviderSummary(
                    provider = provider,
                    fixes = unique.size,
                    duplicates = received.size - unique.size,
                    outOfOrder = unique.zipWithNext().count { (a, b) -> b.fixNanos!! < a.fixNanos!! },
                    firstFixSec = start?.let { s -> (received.first().receivedNanos - s) / 1e9 },
                    medianGapSec = gaps.sorted().let { if (it.isEmpty()) 0.0 else it[it.size / 2] },
                    maxGapSec = gaps.maxOrNull() ?: 0.0,
                    gapsOver15 = gaps.count { it > 15.0 },
                    medianDelaySec = delays.sorted()[delays.size / 2],
                    maxDelaySec = delays.max(),
                    medianAccuracyM = accuracy.getOrNull(accuracy.size / 2),
                    p95AccuracyM = accuracy.getOrNull((accuracy.size * 95 / 100).coerceAtMost(accuracy.size - 1)),
                    distanceM = distance,
                    spreadM = good.firstOrNull()?.let { first -> good.maxOf { meters(first, it) } } ?: 0.0,
                )
            }
    }

    private fun meters(a: GpsLine, b: GpsLine): Double {
        val y = Math.toRadians(b.lat!! - a.lat!!)
        val x = Math.toRadians(b.lon!! - a.lon!!) * cos(Math.toRadians((a.lat + b.lat) / 2))
        return 6_371_000.0 * hypot(x, y)
    }

    private fun crc(json: String) =
        CRC32().apply { update(json.toByteArray()) }.value.toString(16).padStart(8, '0')
}
