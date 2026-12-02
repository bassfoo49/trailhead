package com.trailhead.app.ui.hike

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.trailhead.app.ui.common.Fmt
import com.trailhead.app.ui.common.StatCell
import com.trailhead.app.ui.theme.TrailPalette
import com.trailhead.core.model.ExerciseState
import com.trailhead.core.model.HeartRateZone
import com.trailhead.core.model.StormAlertLevel
import com.trailhead.core.model.WatchTelemetry
import java.util.Locale

/** Everything the watch is measuring right now, laid out as one tile. */
@Composable
fun HikeStatsCard(t: WatchTelemetry, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("HIKE TIME", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Fmt.duration(t.elapsedMovingMs), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                    StateChip(t.exerciseState)
                }
                HeartRateBadge(t.heartRateBpm, t.heartRateZone)
            }

            HorizontalDivider()

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCell("Distance", String.format(Locale.US, "%.2f", t.distanceM / 1609.344), Modifier.weight(1f), Icons.Default.Straighten, unit = "mi")
                StatCell("Pace", Fmt.paceFromSecPerKm(t.paceSecPerKm).removeSuffix(" /mi"), Modifier.weight(1f), Icons.Default.Speed, unit = "min/mi")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCell("Elevation", t.baroAltitudeM?.let { Fmt.feet(it).removeSuffix(" ft") } ?: "--", Modifier.weight(1f), Icons.Default.Terrain, unit = "ft")
                StatCell("Gain", "+" + Fmt.feet(t.elevationGainM).removeSuffix(" ft"), Modifier.weight(1f), Icons.Default.Terrain, accent = TrailPalette.Start, unit = "ft")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCell("Calories", String.format(Locale.US, "%,d", t.activeCaloriesKcal.toInt()), Modifier.weight(1f), Icons.Default.LocalFireDepartment, accent = TrailPalette.Route, unit = "kcal")
                StatCell("Steps", String.format(Locale.US, "%,d", t.steps), Modifier.weight(1f), Icons.AutoMirrored.Filled.DirectionsWalk)
            }

            HorizontalDivider()

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCell("Pressure", t.pressureHpa?.let { String.format(Locale.US, "%.0f", it) } ?: "--", Modifier.weight(1f), Icons.Default.Cloud, unit = "hPa")
                StatCell("Sunset in", Fmt.countdown(t.minutesToSunset), Modifier.weight(1f), Icons.Default.WbSunny, accent = TrailPalette.Pin)
                StatCell("Watch", t.watchBatteryPct?.let { "$it%" } ?: "--", Modifier.weight(1f), Icons.Default.BatteryFull)
            }

            if (t.stormAlert != StormAlertLevel.NONE) StormBanner(t)
        }
    }
}

@Composable
private fun StateChip(state: ExerciseState) {
    val (label, color) = when (state) {
        ExerciseState.ACTIVE -> "Hiking" to TrailPalette.Start
        ExerciseState.PAUSED -> "Paused" to TrailPalette.Pin
        ExerciseState.PREPARING -> "Getting ready" to MaterialTheme.colorScheme.onSurfaceVariant
        ExerciseState.ENDING, ExerciseState.ENDED -> "Finished" to MaterialTheme.colorScheme.onSurfaceVariant
        ExerciseState.IDLE -> "Idle" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.15f)) {
        Text(label, color = color, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
    }
}

@Composable
private fun HeartRateBadge(bpm: Int?, zone: HeartRateZone) {
    val color = if (bpm == null) MaterialTheme.colorScheme.onSurfaceVariant else Color(zone.argb)
    Column(horizontalAlignment = Alignment.End) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Favorite, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(6.dp))
            Text(bpm?.toString() ?: "--", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = color)
        }
        Text(
            text = if (bpm == null) "bpm" else "bpm \u00B7 " + zoneName(zone),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun zoneName(zone: HeartRateZone) = when (zone) {
    HeartRateZone.REST -> "Rest"
    HeartRateZone.ZONE1 -> "Zone 1"
    HeartRateZone.ZONE2 -> "Zone 2"
    HeartRateZone.ZONE3 -> "Zone 3"
    HeartRateZone.ZONE4 -> "Zone 4"
    HeartRateZone.ZONE5 -> "Zone 5"
}

@Composable
private fun StormBanner(t: WatchTelemetry) {
    val color = if (t.stormAlert == StormAlertLevel.WARNING) MaterialTheme.colorScheme.error else TrailPalette.Pin
    val title = if (t.stormAlert == StormAlertLevel.WARNING) "Rapid pressure drop" else "Pressure falling"
    val detail = t.pressureDeltaHpa?.let { String.format(Locale.US, " \u00B7 %+.1f hPa in %d min", it, t.pressureWindowMinutes) } ?: ""
    Surface(shape = RoundedCornerShape(12.dp), color = color.copy(alpha = 0.15f), modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "\u26A0 $title$detail",
            color = color,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(12.dp),
        )
    }
}
