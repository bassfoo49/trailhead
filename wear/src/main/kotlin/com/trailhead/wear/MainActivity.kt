package com.trailhead.wear

import com.trailhead.wear.recording.Outbox
import com.trailhead.wear.sync.PhoneSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import android.app.AlertDialog
import kotlinx.coroutines.guava.await
import androidx.health.services.client.HealthServices
import androidx.health.services.client.data.ExerciseTrackedStatus
import com.trailhead.wear.recording.HikeJournal
import android.content.ActivityNotFoundException
import com.trailhead.wear.sync.WatchProgressRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.withContext
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.trailhead.wear.service.ExerciseService
import com.trailhead.wear.ui.TrailheadWearApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (filesDir.usableSpace < LOW_STORAGE_BYTES) {
            Toast.makeText(this, "Watch storage is low. A hike may not be saved.", Toast.LENGTH_LONG).show()
        }
        val app = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            Outbox(app.filesDir).recoverFinished()
            PhoneSync.flushOutbox(app)
            if (!rejoinRunningHike()) withContext(Dispatchers.Main) { offerRecovery() }
        }
        // Emulators get the simulated hike by default. Force either mode on any device with:
        //   adb shell am start -n com.trailhead.hike/com.trailhead.wear.MainActivity --ez simulate true
        val simulate = intent.getBooleanExtra("simulate", isEmulator())
        setContent { TrailheadWearApp(onDial = ::openDialer, useSimulation = simulate) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDebugCommand(intent)
    }

    /**
     * Debug builds only. With a hike running on the watch:
     *   adb shell am start -n com.trailhead.hike/com.trailhead.wear.MainActivity --es debug storm
     * replays a rapid pressure drop so the alert, haptics and notification can be checked.
     */
    private fun handleDebugCommand(intent: Intent) {
        val debuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!debuggable) return
        when (intent.getStringExtra("debug")) {
            "storm" -> ExerciseService.debugStorm(this)
        }
    }

    private fun isEmulator(): Boolean =
        Build.FINGERPRINT.startsWith("generic") ||
            Build.FINGERPRINT.contains("emulator", ignoreCase = true) ||
            Build.HARDWARE.contains("ranchu") ||
            Build.HARDWARE.contains("goldfish") ||
            Build.MODEL.contains("sdk", ignoreCase = true)

    /** ACTION_DIAL only opens the dialer pre-filled, so a stray tap can't place a call. */
    private fun openDialer(number: String) {
        try {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No phone app on this watch", Toast.LENGTH_LONG).show()
        }
    }

    /** True if a hike is running: either here already, or picked up again after the app stopped. */
    private suspend fun rejoinRunningHike(): Boolean {
        if (HikeJournal.busy.isNotEmpty()) return true
        val client = HealthServices.getClient(applicationContext).exerciseClient
        val info = runCatching { client.getCurrentExerciseInfoAsync().await() }.getOrNull() ?: return false
        if (info.exerciseTrackedStatus != ExerciseTrackedStatus.OWNED_EXERCISE_IN_PROGRESS) return false
        val id = Outbox(applicationContext.filesDir).openJournalId()
        return if (id != null) {
            withContext(Dispatchers.Main) { ExerciseService.rejoin(this@MainActivity, id) }
            true
        } else {
            // Nothing to attach it to, so stop it rather than leave the sensors running.
            runCatching { client.endExerciseAsync().await() }
            false
        }
    }

    /** Asks about one interrupted hike at a time. Nothing is removed unless the person confirms. */
    private fun offerRecovery() {
        val outbox = Outbox(applicationContext.filesDir)
        val date = SimpleDateFormat("MMM d, h:mm a", Locale.US)
        val pkg = outbox.recoverable { "Partial hike ${date.format(Date(it))}" }.firstOrNull() ?: return
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this)
            .setTitle("Interrupted hike")
            .setMessage("Started ${date.format(Date(pkg.summary.startedAtMs))}, ${pkg.track.size} points")
            .setPositiveButton("Save partial") { _, _ ->
                val app = applicationContext
                CoroutineScope(Dispatchers.IO).launch {
                    val saved = runCatching { outbox.add(pkg) }.isSuccess
                    if (saved) {
                        WatchProgressRepository.hikeEnded(app)
                        PhoneSync.flushOutbox(app)
                        withContext(Dispatchers.Main) { offerRecovery() }
                    }
                }
            }
            .setNeutralButton("Later", null)
            .setNegativeButton("Discard") { _, _ ->
                AlertDialog.Builder(this)
                    .setMessage("Delete this hike for good?")
                    .setPositiveButton("Delete") { _, _ -> outbox.discard(pkg.summary.id); offerRecovery() }
                    .setNegativeButton("Keep", null)
                    .show()
            }
            .show()
    }

    private companion object {
        const val LOW_STORAGE_BYTES = 100L * 1024 * 1024
    }
}
