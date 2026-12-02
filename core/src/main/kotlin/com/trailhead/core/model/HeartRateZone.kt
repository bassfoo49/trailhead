package com.trailhead.core.model

import kotlinx.serialization.Serializable

/** Standard 5-zone model, percent of max HR. [argb] is shared so watch ring and phone heatmap agree. */
@Serializable
enum class HeartRateZone(val minPct: Int, val argb: Long) {
    REST(0, 0xFF607D8B),     // < 50%
    ZONE1(50, 0xFF4FC3F7),   // very light
    ZONE2(60, 0xFF66BB6A),   // light / aerobic base
    ZONE3(70, 0xFFFFEE58),   // moderate
    ZONE4(80, 0xFFFFA726),   // hard
    ZONE5(90, 0xFFEF5350);   // max

    companion object {
        fun fromBpm(bpm: Int, maxHr: Int): HeartRateZone {
            if (bpm <= 0 || maxHr <= 0) return REST
            val pct = bpm * 100 / maxHr
            return entries.last { pct >= it.minPct }
        }
    }
}
