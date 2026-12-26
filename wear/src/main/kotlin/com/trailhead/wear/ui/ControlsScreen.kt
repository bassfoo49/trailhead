package com.trailhead.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import com.trailhead.core.model.ExerciseState
import com.trailhead.wear.state.HikeUiState

/** Screen 3: walked track, estimated progress, PAUSE/RESUME, and HOLD TO END HIKE. */
@Composable
fun ControlsScreen(state: HikeUiState, onTogglePause: () -> Unit, onEndHike: () -> Unit) {
    val s = uiScale()
    val paused = state.telemetry.exerciseState == ExerciseState.PAUSED

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = (12f * s).dp, bottom = (24f * s).dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BreadcrumbCanvas(
                route = emptyList(), // planned routes are followed on the phone
                track = state.track,
                waypoints = state.waypoints,
                modifier = Modifier.width((132f * s).dp).height((58f * s).dp),
            )
            Text(
                text = state.estimatedProgressPercent?.let { "Estimated Progress $it%" } ?: "Progress unavailable",
                style = NumStyle,
                fontSize = (11f * s).sp,
            )
        }
        PillButton(
            text = if (paused) "RESUME" else "PAUSE",
            background = if (paused) TrailColors.NeonGreen else TrailColors.Amber,
            contentColor = TrailColors.Black,
            onClick = onTogglePause,
            modifier = Modifier.width((120f * s).dp),
        )
        HoldToConfirmButton(
            text = "HOLD TO END HIKE",
            color = TrailColors.Red,
            onConfirmed = onEndHike,
            modifier = Modifier.width((124f * s).dp),
        )
    }
}
