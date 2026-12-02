package com.trailhead.app.ui.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.trailhead.app.maps.MapLayer
import com.trailhead.app.maps.OfflineMaps
import com.trailhead.core.geo.MapArea
import java.util.Locale

/** Confirms what will be downloaded, and how big it is, before it starts. */
@Composable
fun DownloadAreaDialog(
    area: MapArea,
    onDismiss: () -> Unit,
    onStart: (name: String, layers: Set<MapLayer>) -> Unit,
) {
    var name by remember { mutableStateOf("Map area") }
    var layers by remember { mutableStateOf(setOf(MapLayer.TOPO)) }
    val estimate = remember(area, layers) { OfflineMaps.estimate(area, layers) }
    val canStart = name.isNotBlank() && layers.isNotEmpty() && !estimate.tooLarge

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Download this area") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("The part of the map you can see now, from zoomed out to street level.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                MapLayer.entries.forEach { option ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = option in layers,
                            onCheckedChange = { on -> layers = if (on) layers + option else layers - option },
                        )
                        Text(option.label)
                    }
                }
                Text(
                    text = if (layers.isEmpty()) "Choose at least one map."
                    else String.format(Locale.US, "About %.0f MB (up to %,d tiles)", estimate.bytes / 1_000_000.0, estimate.totalTiles),
                    style = MaterialTheme.typography.titleSmall,
                )
                if (estimate.tooLarge) {
                    Text(
                        "That area is too large. Zoom in a little and try again.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onStart(name.trim(), layers) }, enabled = canStart) { Text("Download") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
