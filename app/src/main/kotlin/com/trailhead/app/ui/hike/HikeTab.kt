package com.trailhead.app.ui.hike

import androidx.compose.foundation.background
import com.trailhead.core.model.SavedRoute
import com.trailhead.core.geo.TrackMath
import com.trailhead.app.ui.common.StatCell
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailhead.app.routes.RouteRepository
import com.trailhead.app.sync.PhoneRepository
import com.trailhead.app.sync.WatchCommands
import com.trailhead.app.ui.common.Fmt
import com.trailhead.app.ui.logbook.ElevationChart
import com.trailhead.app.ui.map.TrailMapCard
import com.trailhead.app.ui.theme.TrailPalette
import com.trailhead.core.geo.GeoPoint
import com.trailhead.core.geo.ProfilePoint
import com.trailhead.core.live.HikePhase
import com.trailhead.core.live.LiveHikeTracker
import com.trailhead.core.model.ExerciseState
import com.trailhead.core.model.HikeSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * The Hike tab changes with the hike: a "ready" screen before one starts, a live dashboard while it
 * runs, and a short wrap-up afterwards.
 */
@Composable
fun HikeTab(onOpenTrails: () -> Unit, onOpenLogbook: () -> Unit) {
    val live by PhoneRepository.live.collectAsStateWithLifecycle()
    when (live.phase) {
        HikePhase.NONE -> NoHikeContent(onOpenTrails, onOpenLogbook)
        HikePhase.ACTIVE -> ActiveHikeContent(live)
        HikePhase.ENDED -> EndedHikeContent(live, onOpenLogbook)
    }
}

// ------------------------------------------------------------------ no hike yet

@Composable
private fun NoHikeContent(onOpenTrails: () -> Unit, onOpenLogbook: () -> Unit) {
    val context = LocalContext.current
    val hikes by PhoneRepository.hikes.collectAsStateWithLifecycle()
    val route by RouteRepository.activeRoute.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var reachable by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            reachable = try {
                WatchCommands.isWatchReachable(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            delay(10_000L)
        }
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Hike", style = MaterialTheme.typography.headlineSmall) }
        item {
            TrailMapCard(
                track = emptyList(),
                route = route?.sections()?.map { part -> part.map { GeoPoint(it.lat, it.lon) } }.orEmpty(),
                prohibited = route?.prohibitedParts()?.map { part -> part.map { GeoPoint(it.lat, it.lon) } }.orEmpty(),
                pins = emptyList(),
                fallbackTarget = null,
                routeKey = route?.id,
            )
        }
        route?.let { followed ->
            item {
                FollowingCard(
                    route = followed,
                    onChange = onOpenTrails,
                    onStop = { scope.launch { RouteRepository.stopFollowing(context) } },
                )
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("No hike in progress", style = MaterialTheme.typography.titleMedium)
                    WatchStatusRow(reachable)
                    Text(
                        if (route == null) "1. Pick a trail to follow (optional).\n2. Tap START HIKE on your watch.\n3. This screen turns into your live dashboard on its own."
                        else "1. Tap START HIKE on your watch.\n2. This screen turns into your live dashboard on its own.",

                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (route == null) OutlinedButton(onClick = onOpenTrails) { Text("Choose a trail") }
                }
            }
        }
        hikes.firstOrNull()?.let { last -> item { LastHikeCard(last, onOpenLogbook) } }
    }
}

@Composable
private fun WatchStatusRow(reachable: Boolean?) {
    val (color, text) = when (reachable) {
        true -> TrailPalette.Start to "Watch connected"
        false -> MaterialTheme.colorScheme.error to "Watch not found. Check Bluetooth and open Trailhead on the watch."
        null -> MaterialTheme.colorScheme.onSurfaceVariant to "Checking for your watch\u2026"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun LastHikeCard(hike: HikeSummary, onOpenLogbook: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Last hike", style = MaterialTheme.typography.labelMedium)
            Text(hike.title, style = MaterialTheme.typography.titleSmall)
            Text(
                "${Fmt.miles(hike.distanceM)}  \u00B7  ${Fmt.duration(hike.movingTimeMs)}  \u00B7  +${Fmt.feet(hike.elevationGainM)}",
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onOpenLogbook) { Text("Open Logbook") }
        }
    }
}

// ------------------------------------------------------------------ hike running

@Composable
private fun ActiveHikeContent(live: LiveHikeTracker.Snapshot) {
    val telemetry = live.telemetry ?: return
    val lastAt by PhoneRepository.lastTelemetryAtMs.collectAsStateWithLifecycle()
    val watchPins by PhoneRepository.liveWaypoints.collectAsStateWithLifecycle()
    val phonePins by PhoneRepository.phonePins.collectAsStateWithLifecycle()
    val route by RouteRepository.activeRoute.collectAsStateWithLifecycle()

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            now = System.currentTimeMillis()
        }
    }
    val ageSeconds = if (lastAt == 0L) 0L else (now - lastAt) / 1_000L

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Hike in progress", style = MaterialTheme.typography.headlineSmall) }

        if (ageSeconds > 15) {
            item {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.errorContainer) {
                    Text(
                        "Lost contact with the watch ${ageSeconds}s ago. It keeps recording and will catch up when it reconnects.",
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        item {
            val head = live.track.lastOrNull()
            TrailMapCard(
                track = live.track,
                route = route?.sections()?.map { part -> part.map { GeoPoint(it.lat, it.lon) } }.orEmpty(),
                prohibited = route?.prohibitedParts()?.map { part -> part.map { GeoPoint(it.lat, it.lon) } }.orEmpty(),
                pins = watchPins + phonePins,
                fallbackTarget = head?.let { GeoPoint(it.latitude, it.longitude) },
                routeKey = route?.id,
            )
        }
        route?.let { followed ->
            item {
                Text(
                    "Following ${followed.name}  \u00B7  ${Fmt.miles(followed.distanceM)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { HikeStatsCard(telemetry) }
        item { LiveElevationCard(live.profile, telemetry.baroAltitudeM) }
        item { WaypointsCard(telemetry) }
        item { WatchControlsCard(paused = telemetry.exerciseState == ExerciseState.PAUSED) }
    }
}

@Composable
private fun LiveElevationCard(profile: List<ProfilePoint>, currentAltitudeM: Double?) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Elevation profile", style = MaterialTheme.typography.titleMedium)
                Text(currentAltitudeM?.let { Fmt.feet(it) } ?: "--", style = MaterialTheme.typography.titleMedium)
            }
            if (profile.size >= 2) {
                ElevationChart(profile, Modifier.fillMaxWidth().height(140.dp), showCurrent = true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Start", style = MaterialTheme.typography.bodySmall)
                    Text("You: ${Fmt.miles(profile.last().distanceM)}", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "Low ${Fmt.feet(profile.minOf { it.altitudeM })}  \u00B7  High ${Fmt.feet(max(profile.maxOf { it.altitudeM }, profile.last().altitudeM))}",
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                Text("The profile builds as you hike. It needs an altitude reading from the watch.", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

// ------------------------------------------------------------------ hike finished

@Composable
private fun EndedHikeContent(live: LiveHikeTracker.Snapshot, onOpenLogbook: () -> Unit) {
    val t = live.telemetry
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Hike complete", style = MaterialTheme.typography.headlineSmall) }
        if (t != null) {
            item {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(Fmt.miles(t.distanceM), style = MaterialTheme.typography.displaySmall)
                        Text(
                            "${Fmt.duration(t.elapsedMovingMs)}  \u00B7  +${Fmt.feet(t.elevationGainM)}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "Your hike is on its way from the watch and will appear in the Logbook in a moment.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onOpenLogbook) { Text("Open Logbook") }
                OutlinedButton(onClick = { PhoneRepository.dismissEndedHike() }) { Text("Done") }
            }
        }
    }
}

/** The route being followed: its numbers and elevation profile, with change and stop. */
@Composable
private fun FollowingCard(route: SavedRoute, onChange: () -> Unit, onStop: () -> Unit) {
    val profile = remember(route.id) { TrackMath.elevationProfile(route.toTrackPoints(), sectionStarts = route.sectionStarts) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(route.name, style = MaterialTheme.typography.titleLarge)
            if (route.hasProhibited) {
                Text(
                    "Includes paths where access is prohibited, shown in red. Including them is not permission.",
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (route.segments.any { it.connectorSource != null }) {
                Text("Includes a reviewed connector that has not been verified on the ground.")
            }
            if (route.hasGaps) {
                Text("This route has gaps. No path is shown between its sections, and distance excludes them.")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCell("Distance", Fmt.miles(route.distanceM), Modifier.weight(1f), Icons.Default.Straighten)
                if (route.hasElevation) {
                    val approx = if (route.elevationEstimated) "~" else ""
                    StatCell("Gain", approx + "+" + Fmt.feet(route.elevationGainM), Modifier.weight(1f), Icons.Default.Terrain, accent = TrailPalette.Start)
                    StatCell("Loss", approx + "-" + Fmt.feet(route.elevationLossM), Modifier.weight(1f), Icons.Default.Terrain, accent = TrailPalette.End)
                }
            }
            if (profile.isNotEmpty()) {
                ElevationChart(profile, Modifier.fillMaxWidth().height(110.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Start", style = MaterialTheme.typography.bodySmall)
                    Text(Fmt.miles(profile.last().distanceM), style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "Low ${Fmt.feet(profile.minOf { it.altitudeM })}  \u00B7  High ${Fmt.feet(profile.maxOf { it.altitudeM })}",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (route.elevationEstimated) {
                    Text(
                        "Elevation is estimated from terrain data (about 90 m resolution), so treat climbs as approximate.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onChange) { Text("Change trail") }
                TextButton(onClick = onStop) { Text("Stop following") }
            }
        }
    }
}
