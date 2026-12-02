package com.trailhead.app.ui.hike

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.trailhead.app.sync.WatchCommands
import com.trailhead.core.sync.HikeCommand
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Pause, resume and end, sent to the watch. Only shown while a hike is running. */
@Composable
fun WatchControlsCard(paused: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    var confirmEnd by remember { mutableStateOf(false) }

    fun send(command: HikeCommand, sentNote: String? = null) {
        scope.launch {
            note = try {
                if (WatchCommands.send(context, command)) sentNote else "No watch reachable"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Could not reach the watch"
            }
        }
    }

    if (confirmEnd) {
        AlertDialog(
            onDismissRequest = { confirmEnd = false },
            title = { Text("End the hike?") },
            text = { Text("This ends the hike running on your watch.") },
            confirmButton = { TextButton(onClick = { confirmEnd = false; send(HikeCommand.END, "End command sent. The watch is wrapping up your hike.") }) { Text("End hike") } },
            dismissButton = { TextButton(onClick = { confirmEnd = false }) { Text("Cancel") } },
        )
    }

    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Watch controls", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(
                    onClick = { send(if (paused) HikeCommand.RESUME else HikeCommand.PAUSE) },
                    modifier = Modifier.weight(1f),
                ) { Text(if (paused) "Resume" else "Pause") }
                Button(
                    onClick = { confirmEnd = true },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("End hike") }
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
