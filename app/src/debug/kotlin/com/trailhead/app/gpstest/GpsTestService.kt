package com.trailhead.app.gpstest

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.trailhead.core.diag.GpsLine
import com.trailhead.core.diag.GpsTestLog
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow

/** Records raw fixes from the chosen providers into its own file. It touches no hike data. */
class GpsTestService : Service() {
    private var out: FileOutputStream? = null
    private var lastSyncMs = 0L
    private var fixes = 0
    private val listeners = mutableListOf<LocationListener>()
    private var playCallback: LocationCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            stopSelf()
        } else if (intent != null && out == null) {
            begin(
                intent.getStringArrayListExtra(PROVIDERS).orEmpty(),
                intent.getLongExtra(INTERVAL_MS, 5_000L),
            )
        }
        return START_NOT_STICKY // Android does not let a location service restart itself in the background.
    }

    @SuppressLint("MissingPermission") // The activity starts this only with precise location granted.
    private fun begin(providers: List<String>, intervalMs: Long) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "GPS test", NotificationManager.IMPORTANCE_LOW),
        )
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("GPS test recording")
            .setContentText(providers.joinToString())
            .setOngoing(true)
            .build()
        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)

        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val file = File(directory(this).apply { mkdirs() }, "gps-$stamp.log")
        out = FileOutputStream(file, true)
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        write(
            line("start").copy(
                note = "providers=$providers intervalMs=$intervalMs app=$version " +
                    "device=${Build.MODEL} android=${Build.VERSION.SDK_INT}",
            ),
            sync = true,
        )

        val locations = getSystemService(LocationManager::class.java)
        providers.forEach { name ->
            try {
                if (name == PLAY) {
                    val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
                        .setMaxUpdateDelayMillis(0L)
                        .build()
                    val callback = object : LocationCallback() {
                        override fun onLocationResult(result: LocationResult) =
                            record(PLAY, result.locations)
                    }
                    playCallback = callback
                    LocationServices.getFusedLocationProviderClient(this)
                        .requestLocationUpdates(request, callback, Looper.getMainLooper())
                        .addOnFailureListener { event("$PLAY unavailable: ${it.javaClass.simpleName}") }
                } else {
                    val provider = if (name == GPS) LocationManager.GPS_PROVIDER else LocationManager.FUSED_PROVIDER
                    if (!locations.hasProvider(provider)) {
                        event("$name not supported on this phone")
                        return@forEach
                    }
                    val listener = object : LocationListener {
                        override fun onLocationChanged(location: Location) = record(name, listOf(location))
                        override fun onLocationChanged(batch: MutableList<Location>) = record(name, batch)
                        override fun onProviderEnabled(provider: String) = event("$name enabled")
                        override fun onProviderDisabled(provider: String) = event("$name disabled")
                    }
                    listeners += listener
                    val request = android.location.LocationRequest.Builder(intervalMs)
                        .setQuality(android.location.LocationRequest.QUALITY_HIGH_ACCURACY)
                        .build()
                    locations.requestLocationUpdates(provider, request, mainExecutor, listener)
                }
            } catch (e: Exception) {
                event("$name failed: ${e.javaClass.simpleName}")
            }
        }
        state.value = State(running = true, fixes = 0)
    }

    private fun record(provider: String, batch: List<Location>) {
        batch.forEach {
            write(
                line("fix").copy(
                    provider = provider,
                    fixWallMs = it.time,
                    fixNanos = it.elapsedRealtimeNanos,
                    lat = it.latitude,
                    lon = it.longitude,
                    accuracyM = if (it.hasAccuracy()) it.accuracy else null,
                    altitudeM = if (it.hasAltitude()) it.altitude else null,
                    verticalAccuracyM = if (it.hasVerticalAccuracy()) it.verticalAccuracyMeters else null,
                    speedMps = if (it.hasSpeed()) it.speed else null,
                    batchSize = batch.size,
                ),
            )
        }
        fixes += batch.size
        state.value = State(running = true, fixes = fixes)
    }

    private fun event(note: String) = write(line("event").copy(note = note), sync = true)

    private fun line(type: String): GpsLine {
        val battery = getSystemService(BatteryManager::class.java)
        val marker = type != "fix"
        return GpsLine(
            type, System.currentTimeMillis(), SystemClock.elapsedRealtimeNanos(),
            batteryPct = if (marker) battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) else null,
            charging = if (marker) battery.isCharging else null,
        )
    }

    /** Each line goes straight to the system; it is forced to storage about every 30 seconds. */
    private fun write(line: GpsLine, sync: Boolean = false) {
        val stream = out ?: return
        try {
            stream.write(GpsTestLog.encode(line).toByteArray())
            if (sync || line.wallMs - lastSyncMs >= 30_000L) {
                stream.fd.sync()
                lastSyncMs = line.wallMs
            }
        } catch (e: Exception) {
            state.value = State(running = true, fixes = fixes, writeFailed = true)
        }
    }

    override fun onDestroy() {
        listeners.forEach { getSystemService(LocationManager::class.java).removeUpdates(it) }
        playCallback?.let { LocationServices.getFusedLocationProviderClient(this).removeLocationUpdates(it) }
        write(line("end"), sync = true)
        runCatching { out?.close() }
        out = null
        state.value = State(fixes = fixes, writeFailed = state.value.writeFailed)
        super.onDestroy()
    }

    data class State(val running: Boolean = false, val fixes: Int = 0, val writeFailed: Boolean = false)

    companion object {
        const val PLAY = "play-fused"
        const val ANDROID = "android-fused"
        const val GPS = "gps"
        const val STOP = "com.trailhead.app.gpstest.STOP"
        const val PROVIDERS = "providers"
        const val INTERVAL_MS = "intervalMs"
        private const val CHANNEL = "gpstest"
        private const val NOTIFICATION_ID = 4201
        val state = MutableStateFlow(State())
        fun directory(context: Context) = File(context.filesDir, "gpstest")
    }
}
