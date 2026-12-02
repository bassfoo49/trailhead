package com.trailhead.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import com.trailhead.core.model.StormAlertLevel
import com.trailhead.wear.logic.HikeFormat
import com.trailhead.wear.logic.SunCalculator
import com.trailhead.wear.state.HikeUiState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private fun clockText(epochMs: Long): String =
    Instant.ofEpochMilli(epochMs)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))

/** Screen 2: steps, active calories, pace (min/mi), offline sunset countdown, pressure trend. */
@Composable
fun StatsScreen(state: HikeUiState) {
    val t = state.telemetry
    val s = uiScale()

    // Sunset countdown while the sun is up; after dark, count down to sunrise instead.
    val lat = t.latitude
    val lon = t.longitude
    val event = if (lat != null && lon != null) SunCalculator.nextEvent(t.timestampMs, lat, lon) else null
    val minutes = event?.let { ((it.atMs - t.timestampMs) / 60_000L).toInt() }
    val isSunrise = event?.isSunrise == true

    val sunColor = when {
        event == null || minutes == null -> TrailColors.Dim
        isSunrise -> TrailColors.Blue
        minutes <= 30 -> TrailColors.Red
        minutes <= 90 -> TrailColors.Orange
        else -> TrailColors.Amber
    }
    val sunLabel = if (isSunrise) "TO SUNRISE" else "TO SUNSET"
    val sunLine = when {
        event == null -> "NO SUN EVENT TODAY"
        isSunrise -> "SUNRISE " + clockText(event.atMs)
        else -> "SUNSET " + clockText(event.atMs)
    }

    val delta = t.pressureDeltaHpa
    val pressureLine = if (delta == null) "PRESSURE --"
    else String.format(Locale.US, "PRESSURE %+.1f hPa / %d min", delta, t.pressureWindowMinutes)
    val pressureColor = when (t.stormAlert) {
        StormAlertLevel.WARNING -> TrailColors.Red
        StormAlertLevel.WATCH -> TrailColors.Amber
        StormAlertLevel.NONE -> TrailColors.Dim
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = (20f * s).dp, bottom = (28f * s).dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = (24f * s).dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            StatBlock(String.format(Locale.US, "%,d", t.steps), "STEPS", valueSizeSp = 24f)
            StatBlock(t.activeCaloriesKcal.roundToInt().toString(), "CALORIES", valueSizeSp = 24f)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = (24f * s).dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            StatBlock(HikeFormat.paceMinPerMile(t.paceSecPerKm), "MIN / MI", valueSizeSp = 24f)
            StatBlock(HikeFormat.countdown(minutes), sunLabel, valueColor = sunColor, valueSizeSp = 24f)
        }
        Text(text = sunLine, color = TrailColors.Dim, fontSize = (10f * s).sp, maxLines = 1)
        state.phoneLinked?.let { linked ->
            Text(
                text = if (linked) "PHONE LINKED" else "PHONE NOT CONNECTED",
                color = if (linked) TrailColors.NeonGreen else TrailColors.Dim,
                fontSize = (10f * s).sp,
                maxLines = 1,
            )
        }
        Text(
            text = pressureLine,
            color = pressureColor,
            fontSize = (10f * s).sp,
            fontWeight = if (t.stormAlert == StormAlertLevel.NONE) FontWeight.Normal else FontWeight.Bold,
            maxLines = 1,
        )
    }
}
