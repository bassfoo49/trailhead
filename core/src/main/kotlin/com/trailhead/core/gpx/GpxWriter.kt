package com.trailhead.core.gpx

import com.trailhead.core.model.TrackGap
import com.trailhead.core.model.TrackPoint
import com.trailhead.core.model.Waypoint
import java.time.Instant
import java.util.Locale

/** Writes GPX 1.1 (with the Garmin TrackPointExtension for heart rate), readable by most apps. */
object GpxWriter {
    fun write(
        name: String,
        track: List<TrackPoint>,
        waypoints: List<Waypoint>,
        creator: String = "Trailhead",
        gaps: List<TrackGap> = emptyList(),
    ): String {
        val sb = StringBuilder(track.size * 170 + waypoints.size * 200 + 600)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"").append(escape(creator)).append("\" ")
        sb.append("xmlns=\"http://www.topografix.com/GPX/1/1\" ")
        sb.append("xmlns:gpxtpx=\"http://www.garmin.com/xmlschemas/TrackPointExtension/v1\">\n")

        sb.append("  <metadata><name>").append(escape(name)).append("</name>")
        track.firstOrNull()?.let { sb.append("<time>").append(iso(it.timestampMs)).append("</time>") }
        sb.append("</metadata>\n")

        for (w in waypoints) {
            sb.append("  <wpt lat=\"").append(coord(w.latitude)).append("\" lon=\"").append(coord(w.longitude)).append("\">")
            w.altitudeM?.takeIf { it.isFinite() }?.let { sb.append("<ele>").append(meters(it)).append("</ele>") }
            sb.append("<time>").append(iso(w.timestampMs)).append("</time>")
            sb.append("<name>").append(escape(w.label)).append("</name>")
            sb.append("<type>").append(w.type.name).append("</type></wpt>\n")
        }

        sb.append("  <trk><name>").append(escape(name)).append("</name><trkseg>\n")
        var previous: TrackPoint? = null
        for (p in track) {
            val before = previous
            if (before != null && gaps.any { before.timestampMs <= it.startMs && p.timestampMs >= it.endMs }) {
                sb.append("  </trkseg><trkseg>\n")
            }
            previous = p
            sb.append("    <trkpt lat=\"").append(coord(p.latitude)).append("\" lon=\"").append(coord(p.longitude)).append("\">")
            p.bestAltitudeM?.takeIf { it.isFinite() }?.let { sb.append("<ele>").append(meters(it)).append("</ele>") }
            sb.append("<time>").append(iso(p.timestampMs)).append("</time>")
            p.heartRateBpm?.let {
                sb.append("<extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>").append(it)
                sb.append("</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions>")
            }
            sb.append("</trkpt>\n")
        }
        sb.append("  </trkseg></trk>\n</gpx>\n")
        return sb.toString()
    }

    private fun coord(v: Double) = String.format(Locale.US, "%.6f", v)
    private fun meters(v: Double) = String.format(Locale.US, "%.1f", v)
    private fun iso(ms: Long) = Instant.ofEpochMilli(ms).toString()

    private fun escape(s: String): String = buildString(s.length + 8) {
        for (c in s) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(c)
            }
        }
    }
}
