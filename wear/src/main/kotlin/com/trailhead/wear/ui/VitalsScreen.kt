package com.trailhead.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import com.trailhead.wear.logic.HikeFormat
import com.trailhead.wear.state.HikeUiState
import kotlinx.coroutines.delay

/** Screen 1: heart rate with zone ring, distance, moving time, elevation/gain, and [ + DROP PIN ]. */
@Composable
fun VitalsScreen(state: HikeUiState, pinCount: Int, onDropPin: () -> Unit) {
    val t = state.telemetry
    val s = uiScale()
    val haptic = LocalHapticFeedback.current

    var showSaved by remember { mutableStateOf(false) }
    // Saved across swipes, so only a newly dropped pin shows the confirmation.
    var seenPins by rememberSaveable { mutableStateOf(pinCount) }
    LaunchedEffect(pinCount) {
        val added = pinCount > seenPins
        seenPins = pinCount
        showSaved = false
        if (added) {
            showSaved = true
            delay(1500)
            showSaved = false
        }
    }

    val zoneColor = if (t.heartRateBpm == null) TrailColors.White else Color(t.heartRateZone.argb)

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = (14f * s).dp, bottom = (58f * s).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = t.heartRateBpm?.toString() ?: "--",
                    color = zoneColor,
                    fontSize = (44f * s).sp,
                    fontWeight = FontWeight.Bold,
                    style = NumStyle,
                    maxLines = 1,
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    text = "BPM",
                    color = TrailColors.Dim,
                    fontSize = (10f * s).sp,
                    modifier = Modifier.padding(bottom = (8f * s).dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = (26f * s).dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                StatBlock(HikeFormat.distanceMiles(t.distanceM), "MILES")
                StatBlock(HikeFormat.duration(t.elapsedMovingMs), "HIKE TIME")
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = (30f * s).dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                StatBlock(
                    value = t.baroAltitudeM?.let { HikeFormat.feet(it) } ?: "--",
                    label = "ELEV FT",
                    valueSizeSp = 15f,
                )
                StatBlock(
                    value = "+" + HikeFormat.feet(t.elevationGainM),
                    label = "GAIN FT",
                    valueColor = TrailColors.NeonGreen,
                    valueSizeSp = 15f,
                )
            }
        }

        PillButton(
            text = if (showSaved) "PIN SAVED" else "+ DROP PIN",
            background = if (showSaved) TrailColors.NeonGreen else TrailColors.Orange,
            contentColor = TrailColors.Black,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onDropPin()
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = (22f * s).dp)
                .width((112f * s).dp),
        )
    }
}
