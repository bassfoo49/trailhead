package com.trailhead.app.ui.logbook

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.trailhead.app.photos.PhotoStore
import com.trailhead.app.share.HikeSharing
import com.trailhead.app.sync.HikeStore
import com.trailhead.app.sync.PhoneRepository
import com.trailhead.app.ui.common.FileImage
import com.trailhead.app.ui.common.Fmt
import com.trailhead.app.ui.common.PhotoViewerDialog
import com.trailhead.app.ui.common.PinTile
import com.trailhead.app.ui.common.StatCell
import com.trailhead.app.ui.common.rememberPhotoPicker
import com.trailhead.app.ui.map.HikeRouteMap
import com.trailhead.app.ui.theme.TrailPalette
import com.trailhead.core.geo.TrackMath
import com.trailhead.core.model.HikeMeta
import com.trailhead.core.model.HikePackage
import com.trailhead.core.model.HikeSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private data class LoadState(val done: Boolean, val pkg: HikePackage?)

/** What a newly picked photo is for. */
private sealed interface PhotoTarget {
    data object Trailhead : PhotoTarget
    data class Pin(val id: String) : PhotoTarget
}

/**
 * Saved hike, top to bottom: trail name or editable title, trailhead photo, stats, route sketch,
 * elevation profile, then pins (each can carry a photo).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HikeDetailScreen(hike: HikeSummary, onBack: () -> Unit, onDelete: (HikeSummary) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val loadState by produceState(initialValue = LoadState(done = false, pkg = null), hike.id) {
        val pkg = withContext(Dispatchers.IO) { HikeStore(context.applicationContext).load(hike.id) }
        value = LoadState(done = true, pkg = pkg)
    }
    val loaded = loadState.pkg

    var metaVersion by remember { mutableIntStateOf(0) }
    val meta by produceState(initialValue = HikeMeta(), hike.id, metaVersion) {
        value = withContext(Dispatchers.IO) { HikeStore(context.applicationContext).loadMeta(hike.id) }
    }

    val profile = remember(loaded) { loaded?.let { TrackMath.elevationProfile(it.track) } ?: emptyList() }
    val pins = remember(loaded, meta) {
        ((loaded?.waypoints.orEmpty()) + meta.phonePins).sortedBy { it.timestampMs }
    }

    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var editingTitle by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<PhotoTarget?>(null) }
    var viewing by remember { mutableStateOf<PhotoTarget?>(null) }
    BackHandler(onBack = onBack)

    val picker = rememberPhotoPicker { name ->
        val t = target
        if (t != null) scope.launch {
            applyPhoto(context, hike.id, t, name)
            metaVersion++
        }
    }

    if (confirmDelete) {
        DeleteHikeDialog(hike, onConfirm = { confirmDelete = false; onDelete(hike) }, onDismiss = { confirmDelete = false })
    }
    if (editingTitle) {
        EditTitleDialog(
            current = hike.title,
            onSave = { newTitle ->
                editingTitle = false
                scope.launch { PhoneRepository.renameHike(context, hike.id, newTitle) }
            },
            onDismiss = { editingTitle = false },
        )
    }
    val viewingTarget = viewing
    val viewingPhoto = when (viewingTarget) {
        PhotoTarget.Trailhead -> meta.trailheadPhoto
        is PhotoTarget.Pin -> meta.pinPhotos[viewingTarget.id]
        null -> null
    }
    if (viewingTarget != null && viewingPhoto != null) {
        PhotoViewerDialog(
            photoName = viewingPhoto,
            onReplace = { viewing = null; target = viewingTarget; picker.launch() },
            onRemove = {
                viewing = null
                scope.launch {
                    applyPhoto(context, hike.id, viewingTarget, null)
                    metaVersion++
                }
            },
            onDismiss = { viewing = null },
        )
    }

    // The trail's own name (from a GPX route) wins and is not editable; otherwise the title is the user's.
    val trailName = meta.trailName
    val displayTitle = trailName ?: hike.title

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Hike") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("Share summary") }, onClick = { menuOpen = false; HikeSharing.shareSummary(context, hike) })
                            DropdownMenuItem(
                                text = { Text("Share GPX file") },
                                onClick = {
                                    menuOpen = false
                                    if (!HikeSharing.shareGpx(context, hike)) {
                                        Toast.makeText(context, "This hike has no GPX file", Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                            DropdownMenuItem(text = { Text("Delete hike") }, onClick = { menuOpen = false; confirmDelete = true })
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Trail name / title
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(displayTitle, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                        if (trailName == null) {
                            IconButton(onClick = { editingTitle = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit title") }
                        }
                    }
                    Text(
                        text = (if (trailName != null) "Trail from your GPX route  \u00B7  " else "") +
                            Fmt.dateTime(hike.startedAtMs) +
                            (if (hike.incomplete) "  \u00B7  Incomplete" else ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 2. Trailhead photo
            item {
                val photo = meta.trailheadPhoto
                if (photo == null) {
                    OutlinedButton(onClick = { target = PhotoTarget.Trailhead; picker.launch() }) {
                        Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Add trailhead photo")
                    }
                } else {
                    FileImage(
                        name = photo,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { viewing = PhotoTarget.Trailhead },
                        contentScale = ContentScale.Crop,
                    )
                }
            }

            // 3. Stats tile
            item { StatsTile(hike) }

            // 4. Route sketch tile
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Route", style = MaterialTheme.typography.titleMedium)
                        when {
                            !loadState.done -> Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                            loaded != null && loaded.track.size >= 2 ->
                                HikeRouteMap(loaded.track, pins, Modifier.fillMaxWidth().height(300.dp))
                            else -> Text("No track was recorded for this hike.", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            // 5. Elevation profile tile
            if (profile.isNotEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Elevation profile", style = MaterialTheme.typography.titleMedium)
                            ElevationChart(profile, Modifier.fillMaxWidth().height(140.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("0 mi", style = MaterialTheme.typography.bodySmall)
                                Text(Fmt.miles(profile.last().distanceM), style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                "Low ${Fmt.feet(profile.minOf { it.altitudeM })}  \u00B7  High ${Fmt.feet(profile.maxOf { it.altitudeM })}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }

            // 6. Pins, each with an optional photo
            if (pins.isNotEmpty()) {
                item { Text("Pins (${pins.size})", style = MaterialTheme.typography.titleMedium) }
                items(pins.size) { i ->
                    val pin = pins[i]
                    PinTile(
                        pin = pin,
                        photoName = meta.pinPhotos[pin.id],
                        onAddPhoto = { target = PhotoTarget.Pin(pin.id); picker.launch() },
                        onOpenPhoto = { viewing = PhotoTarget.Pin(pin.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsTile(hike: HikeSummary) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCell("Distance", String.format(Locale.US, "%.2f", hike.distanceM / 1609.344), Modifier.weight(1f), Icons.Default.Straighten, unit = "mi")
                StatCell("Hike time", Fmt.duration(hike.movingTimeMs), Modifier.weight(1f), Icons.Default.Timer)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCell("Elevation gain", "+" + Fmt.feet(hike.elevationGainM).removeSuffix(" ft"), Modifier.weight(1f), Icons.Default.Terrain, accent = TrailPalette.Start, unit = "ft")
                StatCell("Avg pace", Fmt.pace(hike.distanceM, hike.movingTimeMs).removeSuffix(" /mi"), Modifier.weight(1f), Icons.Default.Speed, unit = "min/mi")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCell("Steps", String.format(Locale.US, "%,d", hike.steps), Modifier.weight(1f), Icons.AutoMirrored.Filled.DirectionsWalk)
                StatCell("Calories", String.format(Locale.US, "%,d", hike.activeCaloriesKcal.toInt()), Modifier.weight(1f), Icons.Default.LocalFireDepartment, accent = TrailPalette.Route, unit = "kcal")
            }
            if (hike.avgHeartRateBpm != null || hike.maxHeartRateBpm != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCell("Avg heart rate", hike.avgHeartRateBpm?.toString() ?: "--", Modifier.weight(1f), Icons.Default.Favorite, accent = MaterialTheme.colorScheme.error, unit = "bpm")
                    StatCell("Peak heart rate", hike.maxHeartRateBpm?.toString() ?: "--", Modifier.weight(1f), Icons.Default.Favorite, accent = MaterialTheme.colorScheme.error, unit = "bpm")
                }
            }
            hike.maxPressureDropHpa?.let { drop ->
                StatCell("Largest pressure drop", String.format(Locale.US, "%.1f", drop), icon = Icons.Default.Cloud, unit = "hPa")
            }
        }
    }
}

@Composable
private fun EditTitleDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var draft by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Name this hike") },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(80) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(draft) }, enabled = draft.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Sets (or, with a null name, clears) a photo and deletes the file it replaces. */
private suspend fun applyPhoto(context: Context, hikeId: String, target: PhotoTarget, name: String?) =
    withContext(Dispatchers.IO) {
        val store = HikeStore(context.applicationContext)
        val meta = store.loadMeta(hikeId)
        val old = when (target) {
            PhotoTarget.Trailhead -> meta.trailheadPhoto
            is PhotoTarget.Pin -> meta.pinPhotos[target.id]
        }
        val updated = when (target) {
            PhotoTarget.Trailhead -> meta.copy(trailheadPhoto = name)
            is PhotoTarget.Pin -> meta.copy(
                pinPhotos = if (name == null) meta.pinPhotos - target.id else meta.pinPhotos + (target.id to name),
            )
        }
        store.saveMeta(hikeId, updated)
        if (old != null && old != name) PhotoStore.delete(context.applicationContext, old)
    }

@Composable
fun DeleteHikeDialog(hike: HikeSummary, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete this hike?") },
        text = { Text("\u201C${hike.title}\u201D will be removed from this phone. You can undo for a few seconds afterwards.") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Delete") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
