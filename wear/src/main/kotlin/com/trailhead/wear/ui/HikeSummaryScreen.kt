package com.trailhead.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.material.Text
import com.trailhead.wear.logic.HikeFormat
import com.trailhead.wear.state.HikeUiState
import java.util.Locale
import kotlin.math.roundToInt

/** Shown after END HIKE: scrollable hike details, then DONE returns to the start screen. */
@Composable
fun HikeSummaryScreen(state: HikeUiState, onDone: () -> Unit) {
    val t = state.telemetry
    val s = uiScale()
    val avgPace = HikeFormat.averagePaceSecPerKm(t.distanceM, t.elapsedMovingMs)

    Box(Modifier.fillMaxSize().background(TrailColors.Black)) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = (30f * s).dp, bottom = (40f * s).dp),
            autoCentering = null,
        ) {
            item {
                Text(
                    text = "HIKE COMPLETE",
                    color = TrailColors.White,
                    fontSize = (15f * s).sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                )
            }
            item {
                SummaryRow {
                    StatBlock(HikeFormat.distanceMiles(t.distanceM), "MILES", valueSizeSp = 24f)
                    StatBlock(HikeFormat.duration(t.elapsedMovingMs), "HIKE TIME", valueSizeSp = 24f)
                }
            }
            item {
                SummaryRow {
                    StatBlock(
                        value = "+" + HikeFormat.feet(t.elevationGainM),
                        label = "GAIN FT",
                        valueColor = TrailColors.NeonGreen,
                        valueSizeSp = 20f,
                    )
                    StatBlock(String.format(Locale.US, "%,d", t.steps), "STEPS", valueSizeSp = 20f)
                }
            }
            item {
                SummaryRow {
                    StatBlock(t.activeCaloriesKcal.roundToInt().toString(), "CALORIES", valueSizeSp = 20f)
                    StatBlock(HikeFormat.paceMinPerMile(avgPace), "AVG MIN/MI", valueSizeSp = 20f)
                }
            }
            if (state.avgHeartRateBpm != null && state.peakHeartRateBpm != null) {
                item {
                    SummaryRow {
                        StatBlock(state.avgHeartRateBpm.toString(), "AVG BPM", valueSizeSp = 20f)
                        StatBlock(state.peakHeartRateBpm.toString(), "PEAK BPM", valueSizeSp = 20f)
                    }
                }
            }
            if (state.waypoints.isNotEmpty()) {
                item {
                    val pins = state.waypoints.size
                    Text(
                        text = "$pins pin${if (pins == 1) "" else "s"} dropped",
                        color = TrailColors.Amber,
                        fontSize = (11f * s).sp,
                    )
                }
            }
            if (state.packageQueued) {
                item {
                    Text(
                        text = "Queued for phone sync",
                        color = TrailColors.Dim,
                        fontSize = (10f * s).sp,
                    )
                }
            }
            item {
                PillButton(
                    text = "DONE",
                    background = TrailColors.NeonGreen,
                    contentColor = TrailColors.Black,
                    onClick = onDone,
                    modifier = Modifier.width((120f * s).dp),
                )
            }
        }
    }
}

@Composable
private fun SummaryRow(content: @Composable () -> Unit) {
    val s = uiScale()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = (22f * s).dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) { content() }
}
