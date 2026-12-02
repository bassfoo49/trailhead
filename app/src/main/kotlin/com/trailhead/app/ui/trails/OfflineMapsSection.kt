package com.trailhead.app.ui.trails

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.trailhead.app.maps.BaseMapStatus
import com.trailhead.app.maps.OfflineMaps
import com.trailhead.app.maps.PackInfo
import com.trailhead.core.geo.MapArea
import kotlinx.coroutines.launch
import java.util.Locale

/** What to tell the user after asking for the basic map. */
internal fun baseMapMessage(status: BaseMapStatus): String = when (status) {
    BaseMapStatus.READY -> "The basic map is already on your phone."
    BaseMapStatus.DOWNLOADING -> "Finishing the basic map download."
    BaseMapStatus.STARTED -> "Downloading the basic map (about ${OfflineMaps.BASE_SIZE_MB} MB)."
    BaseMapStatus.NEEDS_WIFI -> "The basic map will download when you are on Wi-Fi."
    BaseMapStatus.OFFLINE -> "No internet connection right now."
}

/** Downloaded map areas: progress, size, resume and delete. New areas are added from the Hike tab map. */
@Composable
fun OfflineMapsSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val packs by OfflineMaps.packs.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf<PackInfo?>(null) }

    val base = packs.firstOrNull { it.isBase }
    val areas = packs.filter { !it.isBase }

    LaunchedEffect(Unit) { OfflineMaps.refresh(context) }

    deleting?.let { pack ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${pack.name}?") },
            text = { Text("The ${pack.layer.label.lowercase()} map for this area will be removed from your phone.") },
            confirmButton = {
                TextButton(onClick = { deleting = null; scope.launch { OfflineMaps.delete(pack.id) } }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = if (areas.isEmpty()) "No downloaded areas yet"
                else String.format(Locale.US, "%d downloaded area%s \u00B7 %.0f MB", areas.size, if (areas.size == 1) "" else "s", areas.sumOf { it.bytes } / 1_000_000.0),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                "To save an area: open the Hike tab, pan and zoom the map to it, and tap the download button. " +
                    "Maps cover the United States (USGS The National Map).",
                style = MaterialTheme.typography.bodyMedium,
            )
            areas.forEach { pack ->
                PackRow(pack, onDelete = { deleting = pack }, onResume = { scope.launch { OfflineMaps.resume(pack.id) } })
            }
            HorizontalDivider()
            BaseMapRow(
                base = base,
                onDownload = {
                    scope.launch {
                        val status = OfflineMaps.ensureBaseMap(context, allowMetered = true)
                        Toast.makeText(context, baseMapMessage(status), Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }
    }
}

/** The basic whole-country map, which is never deleted. */
@Composable
private fun BaseMapRow(base: PackInfo?, onDownload: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Basic US map", style = MaterialTheme.typography.titleSmall)
        Text(
            text = when {
                base == null -> "Not downloaded yet. It keeps a basic map on the Hike screen with no signal and no downloaded areas (about ${OfflineMaps.BASE_SIZE_MB} MB). It downloads by itself on Wi-Fi."
                base.complete -> String.format(Locale.US, "Always kept \u00B7 %.1f MB. Deleting areas or clearing the cache never removes it.", base.bytes / 1_000_000.0)
                base.failed -> base.message ?: "Download failed"
                else -> String.format(Locale.US, "Downloading\u2026 %d%%", (base.fraction * 100).toInt())
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (base?.failed == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (base != null && !base.complete && !base.failed) {
            LinearProgressIndicator(progress = { base.fraction }, modifier = Modifier.fillMaxWidth())
        }
        if (base == null || !base.complete) {
            OutlinedButton(onClick = onDownload) { Text(if (base == null) "Download now" else "Resume") }
        }
    }
}

/** "about 8 x 12 km", from the pack's bounds. */
private fun areaText(a: MapArea): String {
    val midLat = (a.north + a.south) / 2.0
    val widthKm = (a.east - a.west) * 111.32 * Math.cos(Math.toRadians(midLat))
    val heightKm = (a.north - a.south) * 110.57
    return String.format(Locale.US, "about %.0f x %.0f km", widthKm, heightKm)
}

@Composable
private fun PackRow(pack: PackInfo, onDelete: () -> Unit, onResume: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${pack.name} \u00B7 ${pack.layer.label}", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = when {
                        pack.failed -> pack.message ?: "Download failed"
                        pack.complete -> String.format(Locale.US, "Ready offline \u00B7 %.1f MB", pack.bytes / 1_000_000.0) +
                            (pack.bounds?.let { " \u00B7 " + areaText(it) } ?: "")
                        else -> String.format(Locale.US, "Downloading\u2026 %d%%", (pack.fraction * 100).toInt())
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (pack.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!pack.complete) TextButton(onClick = onResume) { Text(if (pack.failed) "Retry" else "Resume") }
            IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Delete ${pack.name}") }
        }
        if (!pack.complete && !pack.failed) {
            LinearProgressIndicator(progress = { pack.fraction }, modifier = Modifier.fillMaxWidth())
        }
    }
}
