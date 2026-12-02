package com.trailhead.app.ui.hike

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailhead.app.sync.PhoneRepository
import com.trailhead.app.ui.common.PhotoViewerDialog
import com.trailhead.app.ui.common.PinTile
import com.trailhead.app.ui.common.rememberPhotoPicker
import com.trailhead.core.model.WatchTelemetry
import com.trailhead.core.model.Waypoint
import com.trailhead.core.model.WaypointSource
import kotlinx.coroutines.launch
import java.util.UUID

/** Capture a waypoint at the hiker's current position, then attach a photo to it. */
@Composable
fun WaypointsCard(telemetry: WatchTelemetry?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val watchPins by PhoneRepository.liveWaypoints.collectAsStateWithLifecycle()
    val phonePins by PhoneRepository.phonePins.collectAsStateWithLifecycle()
    val photos by PhoneRepository.pinPhotos.collectAsStateWithLifecycle()
    val pins = remember(watchPins, phonePins) { (watchPins + phonePins).sortedBy { it.timestampMs } }

    var photoTarget by remember { mutableStateOf<String?>(null) }
    var viewing by remember { mutableStateOf<String?>(null) }
    val picker = rememberPhotoPicker { name ->
        val id = photoTarget
        if (id != null) scope.launch { PhoneRepository.setLivePinPhoto(context, id, name) }
    }

    fun addWaypoint() {
        val lat = telemetry?.latitude
        val lon = telemetry?.longitude
        if (lat == null || lon == null) {
            Toast.makeText(context, "Waiting for a GPS fix from the watch", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            PhoneRepository.addPhonePin(
                context,
                Waypoint(
                    id = UUID.randomUUID().toString(),
                    timestampMs = System.currentTimeMillis(),
                    latitude = lat,
                    longitude = lon,
                    altitudeM = telemetry?.baroAltitudeM,
                    label = "Pin ${pins.size + 1}",
                    source = WaypointSource.PHONE,
                ),
            )
        }
    }

    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Waypoints (${pins.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Button(onClick = ::addWaypoint) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add waypoint")
                }
            }
            if (pins.isEmpty()) {
                Text(
                    "Capture a waypoint at your current position, then add a photo to it. Pins dropped on the watch show up here too.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            pins.forEach { pin ->
                PinTile(
                    pin = pin,
                    photoName = photos[pin.id],
                    onAddPhoto = { photoTarget = pin.id; picker.launch() },
                    onOpenPhoto = { viewing = pin.id },
                )
            }
        }
    }

    val viewingId = viewing
    val viewingPhoto = viewingId?.let { photos[it] }
    if (viewingId != null && viewingPhoto != null) {
        PhotoViewerDialog(
            photoName = viewingPhoto,
            onReplace = { viewing = null; photoTarget = viewingId; picker.launch() },
            onRemove = { viewing = null; scope.launch { PhoneRepository.setLivePinPhoto(context, viewingId, null) } },
            onDismiss = { viewing = null },
        )
    }
}
