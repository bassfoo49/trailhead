package com.trailhead.app.ui.trails

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailhead.app.routing.RoutingDatabase
import com.trailhead.app.ui.map.PlanRouteScreen
import com.trailhead.app.ui.map.PlanSession

/** The planner's place at the top of My routes: a button, or the map once opened. */
@Composable
fun PlannerSection(beside: @Composable () -> Unit) {
    val database by RoutingDatabase.status.collectAsStateWithLifecycle()
    val planning by RoutingDatabase.planning.collectAsStateWithLifecycle()
    val installed = database.installed != null
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (installed && !planning) {
            Button(enabled = !database.busy, onClick = { PlanSession.open() }) { Text("Plan a route") }
        }
        beside()
    }
    when {
        !installed -> Text("To plan routes, import a routing database in Settings.")
        // Full screen is drawn over the whole app, so only one map exists at a time.
        planning && !PlanSession.fullScreen -> Card(Modifier.fillMaxWidth()) {
            PlanRouteScreen(onClose = { RoutingDatabase.setPlanning(false) }, embedded = true)
        }
    }
}
