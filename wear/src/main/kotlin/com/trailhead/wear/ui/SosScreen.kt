package com.trailhead.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text
import com.trailhead.wear.logic.HikeFormat
import com.trailhead.wear.state.HikeUiState
import java.util.Locale

/** Screen 4: giant coordinates to read out to dispatch, plus a one-tap dialer shortcut. */
@Composable
fun SosScreen(state: HikeUiState, emergencyNumber: String, onDial: (String) -> Unit) {
    val t = state.telemetry
    val s = uiScale()
    val lat = t.latitude
    val lon = t.longitude

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = (16f * s).dp, bottom = (26f * s).dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        Text(
            text = "SOS",
            color = TrailColors.Red,
            fontSize = (16f * s).sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
        )
        if (lat != null && lon != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = HikeFormat.latitude(lat),
                    color = TrailColors.White,
                    fontSize = (26f * s).sp,
                    fontWeight = FontWeight.Bold,
                    style = NumStyle,
                    maxLines = 1,
                )
                Text(
                    text = HikeFormat.longitude(lon),
                    color = TrailColors.White,
                    fontSize = (26f * s).sp,
                    fontWeight = FontWeight.Bold,
                    style = NumStyle,
                    maxLines = 1,
                )
            }
            val accuracy = state.gpsAccuracyM
            Text(
                text = if (accuracy != null) String.format(Locale.US, "\u00B1%d m", accuracy.toInt()) else "",
                color = TrailColors.Dim,
                fontSize = (11f * s).sp,
            )
        } else {
            Text(
                text = "WAITING FOR GPS",
                color = TrailColors.Amber,
                fontSize = (16f * s).sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
        PillButton(
            text = "CALL $emergencyNumber",
            background = TrailColors.Red,
            contentColor = TrailColors.White,
            onClick = { onDial(emergencyNumber) },
            modifier = Modifier.width((124f * s).dp),
            textSizeSp = 14f,
        )
    }
}
