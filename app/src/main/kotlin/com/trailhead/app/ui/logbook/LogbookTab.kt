package com.trailhead.app.ui.logbook

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailhead.app.share.HikeSharing
import com.trailhead.app.sync.PhoneRepository
import com.trailhead.app.ui.common.Fmt
import com.trailhead.core.model.HikeSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Tab 3: chronological hike history with open, share and delete. The 3D path viewer will be
 * added to the detail screen later.
 *
 * [appScope] outlives this tab, so an undo window keeps running if the user switches tabs.
 */
@Composable
fun LogbookTab(snackbar: SnackbarHostState, appScope: CoroutineScope) {
    val context = LocalContext.current
    val hikes by PhoneRepository.hikes.collectAsStateWithLifecycle()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<HikeSummary?>(null) }

    fun deleteWithUndo(hike: HikeSummary) {
        if (openId == hike.id) openId = null
        appScope.launch {
            val moved = PhoneRepository.deleteHike(context, hike.id)
            if (!moved) return@launch
            snackbar.currentSnackbarData?.dismiss() // a newer delete replaces the older undo prompt
            val result = snackbar.showSnackbar(
                message = "Deleted hike",
                actionLabel = "Undo",
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                PhoneRepository.restoreHike(context, hike.id)
            } else {
                PhoneRepository.purgeDeleted(context, hike.id)
            }
        }
    }

    val open = hikes.firstOrNull { it.id == openId }
    if (open != null) {
        HikeDetailScreen(hike = open, onBack = { openId = null }, onDelete = ::deleteWithUndo)
        return
    }

    pendingDelete?.let { hike ->
        DeleteHikeDialog(
            hike = hike,
            onConfirm = { pendingDelete = null; deleteWithUndo(hike) },
            onDismiss = { pendingDelete = null },
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("Logbook", style = MaterialTheme.typography.headlineSmall) }
        if (hikes.isEmpty()) {
            item {
                Text(
                    "No hikes yet. A hike appears here after you end it on the watch.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        items(hikes, key = { it.id }) { hike ->
            HikeCard(
                hike = hike,
                onOpen = { openId = hike.id },
                onShare = { HikeSharing.shareSummary(context, hike) },
                onShareGpx = {
                    if (!HikeSharing.shareGpx(context, hike)) {
                        Toast.makeText(context, "This hike has no GPX file", Toast.LENGTH_SHORT).show()
                    }
                },
                onDelete = { pendingDelete = hike },
            )
        }
    }
}

@Composable
private fun HikeCard(
    hike: HikeSummary,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onShareGpx: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(
            Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (hike.incomplete) "${hike.title} (incomplete)" else hike.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${Fmt.miles(hike.distanceM)}  \u00B7  ${Fmt.duration(hike.movingTimeMs)}  \u00B7  +${Fmt.feet(hike.elevationGainM)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                val extras = listOfNotNull(
                    hike.avgHeartRateBpm?.let { "avg $it bpm" },
                    hike.maxPressureDropHpa?.let { String.format(Locale.US, "max pressure drop %.1f hPa", it) },
                )
                if (extras.isNotEmpty()) {
                    Text(extras.joinToString("  \u00B7  "), style = MaterialTheme.typography.bodySmall)
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Hike options") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Share summary") }, onClick = { menuOpen = false; onShare() })
                    DropdownMenuItem(text = { Text("Share GPX file") }, onClick = { menuOpen = false; onShareGpx() })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menuOpen = false; onDelete() })
                }
            }
        }
    }
}
