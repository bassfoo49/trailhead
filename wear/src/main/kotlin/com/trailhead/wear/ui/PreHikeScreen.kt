package com.trailhead.wear.ui

import android.content.Context
import android.location.LocationManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Text

/** Shown before a hike starts: one big START button plus any problem worth fixing first. */
@Composable
fun PreHikeScreen(message: String?, onStart: () -> Unit) {
    val s = uiScale()
    val context = LocalContext.current
    val gpsOn = isGpsEnabled(context)

    Box(
        modifier = Modifier.fillMaxSize().background(TrailColors.Black),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = (24f * s).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "TRAILHEAD",
                color = TrailColors.White,
                fontSize = (16f * s).sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
            )
            PillButton(
                text = "START HIKE",
                background = TrailColors.NeonGreen,
                contentColor = TrailColors.Black,
                onClick = onStart,
                modifier = Modifier.width((128f * s).dp),
                textSizeSp = 15f,
            )
            val warning = message ?: if (!gpsOn) "GPS is off. Turn on Location in Settings for a track." else null
            if (warning != null) {
                Text(
                    text = warning,
                    color = TrailColors.Amber,
                    fontSize = (11f * s).sp,
                    textAlign = TextAlign.Center,
                )
            } else {
                Text(
                    text = "Heart rate, steps, GPS",
                    color = TrailColors.Dim,
                    fontSize = (10f * s).sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private fun isGpsEnabled(context: Context): Boolean =
    context.getSystemService(LocationManager::class.java)
        ?.isProviderEnabled(LocationManager.GPS_PROVIDER) ?: true
