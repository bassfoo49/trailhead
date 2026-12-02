package com.trailhead.wear.logic

import com.trailhead.core.model.StormAlertLevel

/**
 * Rolling barometric storm-drop monitor.
 *
 * Pressure falls ~0.12 hPa per metre climbed, so a raw pressure drop only means "weather"
 * when the hiker has NOT been climbing. The alert gate therefore requires GPS altitude over
 * the window to be stationary or descending (within [Config.altitudeToleranceM]); any small
 * climb inside that tolerance is credited back (hpaPerMeter) before comparing to thresholds.
 *
 * Samples are averaged into [Config.sampleIntervalMs] buckets, so feeding the raw ~1 Hz sensor
 * stream is fine. Call [update] once per sample; it is NOT thread-safe.
 */
class StormDropDetector(private val config: Config = Config()) {

    data class Config(
        val sampleIntervalMs: Long = 60_000L,
        val shortWindowMs: Long = 60L * 60_000L,
        val longWindowMs: Long = 3L * 60L * 60_000L,
        /** Minimum data span before any delta is trusted. */
        val minSpanMs: Long = 20L * 60_000L,
        val watchDropHpa: Double = 1.5,
        val warningDropHpa: Double = 2.5,
        /** Once raised, an alert holds until the drop shrinks by this much below its threshold. */
        val hysteresisHpa: Double = 0.5,
        val altitudeToleranceM: Double = 15.0,
        val hpaPerMeter: Double = 0.12,
    )

    data class Assessment(
        val level: StormAlertLevel,
        /** Most negative raw pressure change (hPa) over the windows, for display. Null if not enough data. */
        val deltaHpa: Double?,
        /** Window (minutes) the reported delta/altitude change belong to; 0 if no data. */
        val windowMinutes: Int,
        /** GPS altitude change (m) over the reported window, if known. */
        val altitudeDeltaM: Double?,
        /** True exactly once each time the level rises above what was already announced. */
        val newlyEscalated: Boolean,
    )

    private data class Point(val tMs: Long, val pHpa: Double, val altM: Double?)
    private data class Delta(val dHpa: Double, val dAltM: Double?, val windowMs: Long)

    private val history = ArrayDeque<Point>()
    private var bucketStartMs = 0L
    private var sumP = 0.0
    private var count = 0
    private var sumAlt = 0.0
    private var altCount = 0
    private var lastMs = Long.MIN_VALUE
    private var current = StormAlertLevel.NONE
    private var notified = StormAlertLevel.NONE

    fun update(timestampMs: Long, pressureHpa: Double, gpsAltitudeM: Double?): Assessment {
        addSample(timestampMs, pressureHpa, gpsAltitudeM)
        return assess()
    }

    fun addSample(timestampMs: Long, pressureHpa: Double, gpsAltitudeM: Double?) {
        if (pressureHpa.isNaN() || pressureHpa <= 0.0) return
        if (timestampMs < lastMs) return
        lastMs = timestampMs

        if (count > 0 && timestampMs - bucketStartMs >= config.sampleIntervalMs) flushBucket()
        if (count == 0) bucketStartMs = timestampMs

        sumP += pressureHpa
        count++
        if (gpsAltitudeM != null && !gpsAltitudeM.isNaN()) {
            sumAlt += gpsAltitudeM
            altCount++
        }

        val cutoff = timestampMs - config.longWindowMs
        while (history.isNotEmpty() && history.first().tMs < cutoff) history.removeFirst()
    }

    fun assess(): Assessment {
        val now = openPoint() ?: return Assessment(StormAlertLevel.NONE, null, 0, null, false)
        val points = history + now
        val deltas = listOfNotNull(
            deltaOver(config.shortWindowMs, now, points),
            deltaOver(config.longWindowMs, now, points),
        )
        if (deltas.isEmpty()) {
            current = StormAlertLevel.NONE
            notified = StormAlertLevel.NONE
            return Assessment(StormAlertLevel.NONE, null, 0, null, false)
        }

        val display = deltas.minBy { it.dHpa }

        // Alert candidates must pass the altitude gate; climb residue is credited back.
        val gated = deltas
            .filter { d -> d.dAltM != null && d.dAltM <= config.altitudeToleranceM }
            .map { d -> d to (d.dHpa + config.hpaPerMeter * maxOf(d.dAltM ?: 0.0, 0.0)) }
            .minByOrNull { it.second }

        val enter = if (gated == null) StormAlertLevel.NONE
        else levelFor(gated.second, config.warningDropHpa, config.watchDropHpa)
        val hold = levelFor(
            display.dHpa,
            config.warningDropHpa - config.hysteresisHpa,
            config.watchDropHpa - config.hysteresisHpa,
        )
        val level = maxOf(enter, minOf(current, hold))

        val escalated = level > notified
        notified = if (level == StormAlertLevel.NONE) StormAlertLevel.NONE else maxOf(notified, level)
        current = level

        val reported = gated?.first ?: display
        return Assessment(
            level = level,
            deltaHpa = display.dHpa,
            windowMinutes = (reported.windowMs / 60_000L).toInt(),
            altitudeDeltaM = reported.dAltM,
            newlyEscalated = escalated,
        )
    }

    fun reset() {
        history.clear()
        bucketStartMs = 0L
        sumP = 0.0; count = 0; sumAlt = 0.0; altCount = 0
        lastMs = Long.MIN_VALUE
        current = StormAlertLevel.NONE
        notified = StormAlertLevel.NONE
    }

    private fun flushBucket() {
        if (count > 0) {
            history.addLast(
                Point(bucketStartMs, sumP / count, if (altCount > 0) sumAlt / altCount else null)
            )
        }
        sumP = 0.0; count = 0; sumAlt = 0.0; altCount = 0
    }

    private fun openPoint(): Point? =
        if (count == 0) null
        else Point(lastMs, sumP / count, if (altCount > 0) sumAlt / altCount else null)

    private fun deltaOver(windowMs: Long, now: Point, points: List<Point>): Delta? {
        val cutoff = now.tMs - windowMs
        val oldest = points.firstOrNull { it.tMs >= cutoff } ?: return null
        if (now.tMs - oldest.tMs < config.minSpanMs) return null
        val dAlt = if (now.altM != null && oldest.altM != null) now.altM - oldest.altM else null
        return Delta(now.pHpa - oldest.pHpa, dAlt, windowMs)
    }

    private fun levelFor(dHpa: Double, warning: Double, watch: Double): StormAlertLevel = when {
        dHpa <= -warning -> StormAlertLevel.WARNING
        dHpa <= -watch -> StormAlertLevel.WATCH
        else -> StormAlertLevel.NONE
    }
}
