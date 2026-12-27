package com.trailhead.app.ui.trails

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailhead.app.routing.RoutingDatabase
import com.trailhead.app.ui.map.PlanGuide

/** Manual import of the routing database prepared on a computer. */
@Composable
fun RoutingDatabaseSection() {
    val context = LocalContext.current
    val status by RoutingDatabase.status.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) RoutingDatabase.import(context, uris)
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                status.installed?.let { "${it.state} database ${it.databaseVersion}, ${it.segmentCount} segments" }
                    ?: "No routing database installed",
                style = MaterialTheme.typography.titleSmall,
            )
            status.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (status.installed != null) {
                OutlinedButton(enabled = !status.busy, onClick = {
                    PlanGuide.lines = emptyList()
                    RoutingDatabase.setPlanning(true)
                }) {
                    Text("Plan a route")
                }
            }
            Button(enabled = !status.busy, onClick = { picker.launch(arrayOf("*/*")) }) { Text("Import database") }
        }
    }
}
