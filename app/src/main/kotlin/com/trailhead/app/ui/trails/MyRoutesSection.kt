package com.trailhead.app.ui.trails

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.trailhead.core.network.planFromSaved
import com.trailhead.core.network.editDraft
import com.trailhead.core.network.PlanDraft
import com.trailhead.core.network.EditLoad
import com.trailhead.app.ui.map.PlanSession
import com.trailhead.app.routing.RoutingDatabase
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import com.trailhead.app.routes.ImportResult
import com.trailhead.app.routes.RouteRepository
import com.trailhead.app.ui.common.Fmt
import com.trailhead.core.model.RouteSummary
import kotlinx.coroutines.launch

/** Imported GPX routes: import, follow (shows on the map and goes to the watch), and delete. */
@Composable
fun MyRoutesSection(onFollowed: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val routes by RouteRepository.routes.collectAsStateWithLifecycle()
    val active by RouteRepository.activeRoute.collectAsStateWithLifecycle()
    val watchConfirmed by RouteRepository.watchConfirmed.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf<RouteSummary?>(null) }
    val database by RoutingDatabase.status.collectAsStateWithLifecycle()
    var opening by remember { mutableStateOf<PlanDraft?>(null) }
    var accessNote by remember { mutableStateOf<String?>(null) }

    fun edit(id: String) {
        val version = database.installed?.databaseVersion
        if (version == null) {
            Toast.makeText(context, "Import a routing database in Settings first.", Toast.LENGTH_LONG).show()
            return
        }
        scope.launch {
            val route = RouteRepository.load(context, id) ?: return@launch
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val ids = route.segments.mapTo(HashSet()) { it.segmentId }
                    planFromSaved(route, RoutingDatabase.segmentsById(context, ids), version)
                }
            }.getOrElse { EditLoad.NotEditable("The database could not be read.") }
            when (result) {
                is EditLoad.NotEditable -> Toast.makeText(context, result.reason, Toast.LENGTH_LONG).show()
                is EditLoad.Ready -> {
                    PlanSession.load(context)
                    val unsaved = PlanSession.draft?.plan?.legs.orEmpty().isNotEmpty()
                    val next = editDraft(route, result.plan)
                    val changed = result.changedAccess
                    accessNote = if (changed == 0) null
                    else "Access has changed on $changed path${if (changed == 1) "" else "s"} since this route was saved."
                    if (unsaved || changed > 0) opening = next else PlanSession.openForEdit(context, next)
                }
            }
        }
    }

    opening?.let { next ->
        val unsaved = PlanSession.draft?.plan?.legs.orEmpty().isNotEmpty()
        AlertDialog(
            onDismissRequest = { opening = null },
            title = { Text("Edit \u201C${next.editingName}\u201D?") },
            text = {
                Text(
                    listOfNotNull(
                        "Your unsaved plan will be replaced.".takeIf { unsaved },
                        accessNote?.let { "$it The map shows the current status; check it before saving." },
                    ).joinToString("\n\n")
                )
            },
            confirmButton = {
                TextButton(onClick = { opening = null; PlanSession.openForEdit(context, next) }) { Text("Open") }
            },
            dismissButton = { TextButton(onClick = { opening = null }) { Text("Cancel") } },
        )
    }

    LaunchedEffect(Unit) { RouteRepository.refresh(context) }

    // Any file type is allowed because phones disagree on a GPX file's type, and a strict filter would grey the file out.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            when (val result = RouteRepository.importGpx(context, uri)) {
                is ImportResult.Success ->
                    Toast.makeText(context, "Imported \u201C${result.route.name}\u201D", Toast.LENGTH_SHORT).show()
                is ImportResult.Failure ->
                    Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    deleting?.let { route ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this route?") },
            text = { Text("\u201C${route.name}\u201D will be removed from this phone and, if you were following it, from your watch.") },
            confirmButton = { TextButton(onClick = { deleting = null; scope.launch { RouteRepository.delete(context, route.id) } }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Plan a route and Import GPX share a row; an open planner appears below it.
            PlannerSection {
                Button(onClick = { picker.launch(arrayOf("*/*")) }) {
                    Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Import GPX")
                }
            }
            Text(
                text = if (routes.isEmpty()) "No routes yet" else "${routes.size} route${if (routes.size == 1) "" else "s"}",
                style = MaterialTheme.typography.titleMedium,
            )
            if (routes.isEmpty()) {
                Text(
                    "Import a .gpx file from your Files or a download. Follow it to see it on the map in orange and on your watch, " +
                        "and its name becomes the name of the hike.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            routes.forEachIndexed { index, route ->
                if (index > 0) HorizontalDivider()
                RouteRow(
                    route = route,
                    following = active?.id == route.id,
                    watchConfirmed = watchConfirmed,
                    onFollow = {
                        scope.launch {
                            val queued = RouteRepository.follow(context, route.id)
                            Toast.makeText(
                                context,
                                if (queued) "Sending to your watch" else "Following it here. It could not be sent to the watch yet.",
                                Toast.LENGTH_SHORT,
                            ).show()
                            onFollowed()
                        }
                    },
                    onStop = { scope.launch { RouteRepository.stopFollowing(context) } },
                    onDelete = { deleting = route },
                    onEdit = if (route.planned == true) ({ edit(route.id) }) else null,
                )
            }
        }
    }
}

@Composable
private fun RouteRow(route: RouteSummary, following: Boolean, watchConfirmed: Boolean, onFollow: () -> Unit, onStop: () -> Unit, onDelete: () -> Unit, onEdit: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(route.name, style = MaterialTheme.typography.titleSmall)
            Text(
                buildString {
                    append(Fmt.miles(route.distanceM))
                    if (route.hasElevation) {
                        append("  \u00B7  ").append(if (route.elevationEstimated) "~+" else "+").append(Fmt.feet(route.elevationGainM))
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (route.hasProhibited == true) {
                Text(
                    "Includes prohibited paths",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium,
                )
            }
            if (route.hasGaps == true) Text("Has gaps", style = MaterialTheme.typography.labelMedium)
            if (following) {
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)) {
                    Text(
                        "Following",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                    )
                }
                Text(
                    if (watchConfirmed) "Watch confirmed progress distance" else "Watch has not confirmed yet",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        if (following) OutlinedButton(onClick = onStop) { Text("Stop") } else Button(onClick = onFollow) { Text("Follow") }
        onEdit?.let {
            IconButton(onClick = it) { Icon(Icons.Default.Edit, contentDescription = "Edit ${route.name}") }
        }
        IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Delete ${route.name}") }
    }
}
