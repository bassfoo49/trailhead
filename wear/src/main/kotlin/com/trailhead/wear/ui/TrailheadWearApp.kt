package com.trailhead.wear.ui

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.material.Text
import com.trailhead.core.model.ExerciseState
import com.trailhead.core.model.StormAlertLevel
import com.trailhead.wear.logic.HikeFormat
import com.trailhead.wear.service.ExerciseRepository
import com.trailhead.wear.service.HikePermissions
import com.trailhead.wear.state.HikeController
import com.trailhead.wear.state.HikeUiState
import com.trailhead.wear.state.HikeViewModel
import com.trailhead.wear.state.LiveHikeViewModel
import java.util.Locale

private const val PAGE_COUNT = 4 // Vitals, Stats, Controls, SOS

@Composable
fun TrailheadWearApp(
    onDial: (String) -> Unit,
    useSimulation: Boolean,
    emergencyNumber: String = "911",
) {
    // The flag never changes during a run, so only one of these view models is ever created.
    val controller: HikeController =
        if (useSimulation) viewModel<HikeViewModel>() else viewModel<LiveHikeViewModel>()
    val state by controller.state.collectAsStateWithLifecycle()
    val recorder by ExerciseRepository.snapshot.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(controller) {
        controller.stormEvents.collect { vibrateStormAlert(context) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        // Start with whatever was granted; the service reports anything that is missing.
        controller.startHike()
    }

    val level = state.telemetry.stormAlert
    // The storm overlay is sticky: once raised it stays until the hiker taps DISMISS, even if the
    // pressure trend recovers meanwhile. A higher level re-raises it after a dismissal; a return
    // to normal re-arms it.
    var dismissedLevel by remember { mutableStateOf(StormAlertLevel.NONE) }
    var shownLevel by remember { mutableStateOf<StormAlertLevel?>(null) }
    LaunchedEffect(level) {
        if (level == StormAlertLevel.NONE) {
            dismissedLevel = StormAlertLevel.NONE
        } else if (level > dismissedLevel) {
            val current = shownLevel
            shownLevel = if (current == null || level > current) level else current
        }
    }

    TrailTheme {
        Box(Modifier.fillMaxSize().background(TrailColors.Black)) {
            val pagerState = rememberPagerState(pageCount = { PAGE_COUNT })
            // Each new hike starts on the first screen, not wherever the last one was left.
            val idle = state.telemetry.exerciseState == ExerciseState.IDLE
            LaunchedEffect(idle) {
                if (idle) pagerState.scrollToPage(0)
            }

            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                when (page) {
                    0 -> VitalsScreen(state, pinCount = state.waypoints.size, onDropPin = controller::dropPin)
                    1 -> StatsScreen(state)
                    2 -> ControlsScreen(state, onTogglePause = controller::togglePause, onEndHike = controller::endHike)
                    else -> SosScreen(state, emergencyNumber, onDial)
                }
            }

            if (recorder.journalFailed) {
                Text(
                    text = "NOT SAVING", // short enough for the narrow top of a round screen
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp)
                        .background(Color(0xFFB00020)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }

            PageDots(
                count = PAGE_COUNT,
                current = pagerState.currentPage,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
            )

            shownLevel?.let { raised ->
                StormOverlay(
                    level = raised,
                    state = state,
                    onDismiss = {
                        dismissedLevel = raised
                        shownLevel = null
                    },
                )
            }

            if (state.telemetry.exerciseState == ExerciseState.ENDED) {
                HikeSummaryScreen(state = state, onDone = controller::newHike)
            }

            if (state.telemetry.exerciseState == ExerciseState.IDLE) {
                val snapshot by ExerciseRepository.snapshot.collectAsStateWithLifecycle()
                PreHikeScreen(
                    message = snapshot.message,
                    onStart = { permissionLauncher.launch(HikePermissions.requestList()) },
                )
            }
        }
    }
}

@Composable
private fun StormOverlay(level: StormAlertLevel, state: HikeUiState, onDismiss: () -> Unit) {
    val s = uiScale()
    val delta = state.telemetry.pressureDeltaHpa
    val color = if (level == StormAlertLevel.WARNING) TrailColors.Red else TrailColors.Amber
    val title = if (level == StormAlertLevel.WARNING) "RAPID PRESSURE DROP" else "PRESSURE FALLING"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.96f))
            // Swallow stray taps so they cannot reach the screen underneath (e.g. DROP PIN).
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = (22f * s).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(text = "\u26A0", color = color, fontSize = (34f * s).sp)
            Text(
                text = title,
                color = color,
                fontSize = (16f * s).sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            if (delta != null) {
                Text(
                    text = String.format(Locale.US, "%+.1f hPa in %d min", delta, state.telemetry.pressureWindowMinutes),
                    color = TrailColors.White,
                    fontSize = (13f * s).sp,
                    style = NumStyle,
                    textAlign = TextAlign.Center,
                )
            }
            PillButton(
                text = "DISMISS",
                background = color,
                contentColor = TrailColors.Black,
                onClick = onDismiss,
                modifier = Modifier.width((120f * s).dp),
            )
        }
    }
}

private fun vibrateStormAlert(context: Context) {
    val vibrator = context.getSystemService(Vibrator::class.java) ?: return
    if (!vibrator.hasVibrator()) return
    vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 200, 500, 200, 800), -1))
}
