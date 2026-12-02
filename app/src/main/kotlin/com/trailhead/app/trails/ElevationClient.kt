package com.trailhead.app.trails

import com.trailhead.core.elevation.OpenMeteoElevation
import com.trailhead.core.geo.GeoPoint
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException

/** Looks up terrain heights for a trail found online (OpenStreetMap trails carry no altitude). */
object ElevationClient {
    /** One height per point, or null if the lookup failed (the route is then simply saved without elevation). */
    suspend fun lookup(points: List<GeoPoint>): List<Double>? {
        return try {
            val values = mutableListOf<Double?>()
            for (batch in points.chunked(OpenMeteoElevation.MAX_POINTS_PER_REQUEST)) {
                val parsed = OpenMeteoElevation.parse(Http.get(OpenMeteoElevation.url(batch)))
                if (parsed.size != batch.size) return null
                values += parsed
            }
            OpenMeteoElevation.fillGaps(values)
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive() // cancelled: stop rather than carry on without heights
            null
        } catch (e: IllegalArgumentException) {
            null // the reply was not the JSON we expected
        }
    }
}
