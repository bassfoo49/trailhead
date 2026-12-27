package com.trailhead.app.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailhead.app.catalog.CatalogState
import com.trailhead.app.catalog.TrailCatalogs
import com.trailhead.app.maps.OfflineMaps
import com.trailhead.app.ui.common.ComingSoonCard
import com.trailhead.app.ui.trails.baseMapMessage
import kotlinx.coroutines.launch
import java.util.Locale

private enum class StorageAction { CLEAR_CACHE, DELETE_ALL }

/** Tab 4: map storage now; safety and preference settings are built in a later step. */
@Composable
fun SettingsTab() {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("Settings", style = MaterialTheme.typography.headlineSmall) }
        item { MapStorageCard() }
        item {
            ComingSoonCard(
                "Safety",
                listOf(
                    "Overdue check-in: texts your contacts your last position and route if you are late",
                    "Emergency contacts",
                    "Low-battery safe mode",
                ),
            )
        }
        item {
            ComingSoonCard(
                "Preferences",
                listOf("Units", "Maximum heart rate for your zones"),
            )
        }
        item { AboutCard() }
    }
}

@Composable
private fun MapStorageCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allPacks by OfflineMaps.packs.collectAsStateWithLifecycle()
    val packs = allPacks.filter { !it.isBase } // the basic map is never counted, cleared or deleted here
    val base = allPacks.firstOrNull { it.isBase }
    var confirm by remember { mutableStateOf<StorageAction?>(null) }

    LaunchedEffect(Unit) { OfflineMaps.refresh(context) }

    confirm?.let { action ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (action == StorageAction.CLEAR_CACHE) "Clear the map cache?" else "Delete all offline maps?") },
            text = {
                Text(
                    if (action == StorageAction.CLEAR_CACHE) "Maps you only looked at will need a connection again. Your downloaded areas are kept."
                    else "Every downloaded area will be removed from this phone. You can download them again later. The basic US map is kept.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    scope.launch {
                        if (action == StorageAction.CLEAR_CACHE) {
                            val ok = OfflineMaps.clearCache(context)
                            Toast.makeText(context, if (ok) "Map cache cleared" else "Could not clear the map cache", Toast.LENGTH_SHORT).show()
                        } else {
                            OfflineMaps.deleteAll(context)
                            Toast.makeText(context, "Offline maps deleted", Toast.LENGTH_SHORT).show()
                        }
                    }
                }) { Text(if (action == StorageAction.CLEAR_CACHE) "Clear" else "Delete all") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Map storage", style = MaterialTheme.typography.titleMedium)
            Text(
                text = if (packs.isEmpty()) "No downloaded areas"
                else String.format(Locale.US, "%d downloaded area%s \u00B7 %.0f MB", packs.size, if (packs.size == 1) "" else "s", packs.sumOf { it.bytes } / 1_000_000.0),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                "Maps you simply look at are also kept in a temporary cache, so an area you deleted can still look sharp for a while. " +
                    "Clearing the cache removes those; downloaded areas are not affected.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = when {
                    base == null -> "Basic US map: not downloaded yet"
                    base.complete -> "Basic US map: ready, always kept"
                    else -> "Basic US map: downloading ${(base.fraction * 100).toInt()}%"
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (base == null || !base.complete) {
                OutlinedButton(onClick = {
                    scope.launch {
                        val status = OfflineMaps.ensureBaseMap(context, allowMetered = true)
                        Toast.makeText(context, baseMapMessage(status), Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Download the basic map") }
            }
            OutlinedButton(onClick = { confirm = StorageAction.CLEAR_CACHE }) { Text("Clear map cache") }
            OutlinedButton(onClick = { confirm = StorageAction.DELETE_ALL }, enabled = packs.isNotEmpty()) { Text("Delete all offline maps") }
        }
    }
}

/** Data credits. The maps also keep their own credit button. */
@Composable
private fun AboutCard() {
    val catalog by TrailCatalogs.state.collectAsStateWithLifecycle()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("About", style = MaterialTheme.typography.titleMedium)
            (catalog as? CatalogState.Ready)?.let {
                Text(
                    String.format(Locale.US, "Offline catalog: %,d trails, no internet needed to search.", it.trailCount),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            listOf(
                "Trail catalog \u00A9 OpenStreetMap contributors, stored on this phone.",
                "Route planning network \u00A9 OpenStreetMap contributors.",
                "Place lookup: OpenStreetMap Nominatim.",
                "Terrain heights: Copernicus DEM via Open-Meteo.",
                "Base maps: USGS The National Map.",
            ).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
