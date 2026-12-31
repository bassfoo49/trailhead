package com.trailhead.app.gpstest

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.trailhead.core.diag.GpsTestLog
import java.io.File
import java.util.Locale

class GpsTestActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { Screen() } } }
    }

    @Composable
    private fun Screen() {
        val state by GpsTestService.state.collectAsStateWithLifecycle()
        var chosen by remember { mutableStateOf(setOf(GpsTestService.PLAY)) }
        var fast by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf("") }
        var changes by remember { mutableIntStateOf(0) }
        val files = remember(state.running, changes) {
            GpsTestService.directory(this).listFiles().orEmpty().sortedByDescending { it.name }
        }
        var exporting by remember { mutableStateOf<File?>(null) }
        var deleting by remember { mutableStateOf<File?>(null) }
        var report by remember { mutableStateOf("") }

        fun start() {
            val intent = Intent(this, GpsTestService::class.java)
                .putStringArrayListExtra(GpsTestService.PROVIDERS, ArrayList(chosen))
                .putExtra(GpsTestService.INTERVAL_MS, if (fast) 1_000L else 5_000L)
            ContextCompat.startForegroundService(this, intent)
        }

        val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                start()
            } else {
                message = "Precise location is needed."
            }
        }
        val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            val source = exporting
            if (uri != null && source != null) {
                message = runCatching {
                    contentResolver.openOutputStream(uri)!!.use { out -> source.inputStream().use { it.copyTo(out) } }
                    "Exported ${source.name}"
                }.getOrElse { "Export failed" }
            }
        }

        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("EXPERIMENT: not a hike recording", style = MaterialTheme.typography.titleLarge)
            for (name in listOf(GpsTestService.PLAY, GpsTestService.ANDROID, GpsTestService.GPS)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(name in chosen, { chosen = if (it) chosen + name else chosen - name }, enabled = !state.running)
                    Text(name)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(fast, { fast = it }, enabled = !state.running)
                Text("Ask every 1 s (otherwise 5 s)")
            }
            Button(
                onClick = {
                    message = ""
                    if (state.running) {
                        startService(Intent(this@GpsTestActivity, GpsTestService::class.java).setAction(GpsTestService.STOP))
                    } else {
                        permissions.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ),
                        )
                    }
                },
                enabled = state.running || chosen.isNotEmpty(),
            ) { Text(if (state.running) "Stop (${state.fixes} fixes)" else "Start") }
            if (state.writeFailed) Text("WRITING TO STORAGE FAILED", color = MaterialTheme.colorScheme.error)
            Text(message)
            for (file in files) {
                Text("${file.name}  ${file.length() / 1024} KB")
                if (!state.running) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { report = summary(file) }) { Text("Summary") }
                        TextButton(onClick = { exporting = file; export.launch(file.name) }) { Text("Export") }
                        TextButton(onClick = {
                            if (deleting == file) {
                                file.delete()
                                changes++
                            } else {
                                deleting = file
                            }
                        }) { Text(if (deleting == file) "Tap again to delete" else "Delete") }
                    }
                }
            }
            Text(report)
        }
    }

    private fun summary(file: File): String {
        val lines = GpsTestLog.read(file.readText())
        val marks = lines.filter { it.batteryPct != null }
        val head = "${file.name}\nBattery ${marks.firstOrNull()?.batteryPct}% to ${marks.lastOrNull()?.batteryPct}%" +
            if (lines.none { it.type == "end" }) "\nNo end line: the run was cut off." else ""
        return head + GpsTestLog.summarize(lines).joinToString("") {
            String.format(
                Locale.US,
                "\n\n%s (experimental)\n%d fixes, %d duplicate, %d out of order\nFirst fix %.0f s\n" +
                    "Gap median %.0f s, max %.0f s, %d over 15 s\nDelay median %.1f s, max %.0f s\n" +
                    "Accuracy median %.0f m, 95th %.0f m\nDistance %.0f m, spread %.0f m",
                it.provider, it.fixes, it.duplicates, it.outOfOrder, it.firstFixSec ?: -1.0,
                it.medianGapSec, it.maxGapSec, it.gapsOver15, it.medianDelaySec, it.maxDelaySec,
                it.medianAccuracyM ?: -1f, it.p95AccuracyM ?: -1f, it.distanceM, it.spreadM,
            )
        }
    }
}
