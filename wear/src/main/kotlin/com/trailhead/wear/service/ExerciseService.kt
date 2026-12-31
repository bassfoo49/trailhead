package com.trailhead.wear.service

import com.trailhead.wear.recording.Outbox
import com.trailhead.core.sync.TrailCodec
import androidx.health.services.client.data.BatchingMode
import androidx.health.services.client.data.DataPointContainer
import com.trailhead.core.model.TrackPoint
import kotlin.math.abs
import com.trailhead.core.model.HikePackage
import com.trailhead.core.recording.Journal
import com.trailhead.core.recording.JournalRecord
import com.trailhead.core.recording.JournalReplay
import com.trailhead.wear.recording.HikeJournal
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.IBinder
import android.util.Log
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.health.services.client.ExerciseClient
import androidx.health.services.client.ExerciseUpdateCallback
import androidx.health.services.client.HealthServices
import androidx.health.services.client.data.Availability
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.ExerciseConfig
import androidx.health.services.client.data.ExerciseLapSummary
import androidx.health.services.client.data.ExerciseType
import androidx.health.services.client.data.ExerciseUpdate
import androidx.health.services.client.data.LocationAccuracy
import androidx.health.services.client.data.LocationAvailability
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import com.trailhead.core.model.ExerciseState
import com.trailhead.core.model.StormAlertLevel
import com.trailhead.core.model.WatchTelemetry
import com.trailhead.wear.MainActivity
import com.trailhead.wear.R
import com.trailhead.wear.logic.BarometricAltitude
import com.trailhead.wear.logic.StormDropDetector
import com.trailhead.wear.sync.PhoneSync
import com.trailhead.wear.sync.WatchProgressRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import androidx.health.services.client.data.ExerciseState as HsExerciseState

/**
 * Foreground service that owns the Health Services hiking session and the barometer.
 * The UI never talks to Health Services or sensors directly: it sends commands here and
 * reads [ExerciseRepository]. Storm alerts (haptics + notification) also originate here,
 * so they still fire with the screen off.
 */
class ExerciseService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var exerciseClient: ExerciseClient
    private var tickerJob: Job? = null
    private var running = false
    private var checkpoint: ExerciseUpdate.ActiveDurationCheckpoint? = null

    // Fallback accumulators, used only when a device offers delta types but no aggregate type.
    private var accDistanceM = 0.0
    private var accSteps = 0L
    private var accKcal = 0.0
    private var accGainM = 0.0

    // Barometer / storm monitor
    private val detector = StormDropDetector()
    private val baroAltitude = BarometricAltitude()
    private var sensorManager: SensorManager? = null
    private var latestPressureHpa: Double? = null
    private var latestGpsAltitudeM: Double? = null
    private var debugOffsetHpa = 0.0
    private var debugOffsetUntilMs = 0L
    private var lastLoggedLevel = StormAlertLevel.NONE

    // Phone sync
    @Volatile private var sending = false
    private var finishing = false

    private var session = 0
    private var journal: HikeJournal? = null
    private var hikeId = ""
    private var bootMs = 0L
    private var lastTotalsMs = 0L
    private val pressureLog = ArrayDeque<Pair<Long, Double>>() // for samples that arrive late
    private val heartLog = ArrayDeque<Pair<Long, Double>>() // readings can arrive apart from locations
    private val speedLog = ArrayDeque<Pair<Long, Double>>()
    private val elevationLog = ArrayDeque<Pair<Long, Double>>()
    private var lastElevationLogMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        exerciseClient = HealthServices.getClient(this).exerciseClient
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startHike()
            ACTION_REJOIN -> startHike(rejoinId = intent?.getStringExtra(EXTRA_HIKE_ID))
            ACTION_PAUSE -> scope.launch { runCatching { exerciseClient.pauseExerciseAsync().await() } }
            ACTION_RESUME -> scope.launch { runCatching { exerciseClient.resumeExerciseAsync().await() } }
            ACTION_END -> endHike()
            ACTION_DEBUG_STORM -> if (running) debugStorm() else stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopPressure()
        scope.cancel()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- lifecycle

    /** [rejoinId] picks up a hike whose exercise kept running after the app stopped. */
    private fun startHike(rejoinId: String? = null) {
        if (running) return
        val type = HikePermissions.foregroundServiceType(this)
        if (type == 0) {
            fail("Allow sensor and location permissions to start a hike.")
            return
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
        } catch (e: Exception) {
            fail("Could not start the hike service (${e.javaClass.simpleName}).")
            return
        }

        running = true
        accDistanceM = 0.0; accSteps = 0L; accKcal = 0.0; accGainM = 0.0
        checkpoint = null
        detector.reset()
        baroAltitude.reset()
        latestPressureHpa = null
        latestGpsAltitudeM = null
        debugOffsetHpa = 0.0
        debugOffsetUntilMs = 0L
        lastLoggedLevel = StormAlertLevel.NONE
        finishing = false
        session++
        bootMs = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        pressureLog.clear()
        heartLog.clear()
        lastTotalsMs = 0L
        speedLog.clear()
        elevationLog.clear()
        lastElevationLogMs = 0L
        ExerciseRepository.reset()
        val journalFile = rejoinId?.let { File(filesDir, "recording/$it.journal") }
        val saved = journalFile?.let { runCatching { Journal.read(it.readBytes()) }.getOrNull() }
        val header = saved?.header
        if (rejoinId != null && header == null) {
            shutdown()
            return
        }
        val startedAtMs = header?.startedAtMs ?: System.currentTimeMillis()
        HikeRecorder.shared.reset(startedAtMs)
        WatchProgressRepository.hikeStarted(this, startedAtMs)
        hikeId = rejoinId ?: UUID.randomUUID().toString()
        HikeJournal.busy += hikeId
        val opened = HikeJournal(File(filesDir, "recording/$hikeId.journal"))
        journal = opened
        if (saved == null) {
            opened.append(JournalRecord.Header(hikeId, startedAtMs), force = true)
        } else {
            // Cut a half-written last line before adding anything after it.
            runCatching { RandomAccessFile(opened.file, "rw").use { it.setLength(saved.wholeBytes.toLong()) } }
            HikeRecorder.shared.restore(saved.records)
            saved.records.filterIsInstance<JournalRecord.Totals>().lastOrNull()?.let {
                accDistanceM = it.distanceM; accSteps = it.steps; accKcal = it.activeKcal; accGainM = it.elevationGainM
            }
            opened.append(JournalRecord.Rejoined(System.currentTimeMillis()), force = true)
        }
        HikeRecorder.shared.sink = { record ->
            opened.append(record, force = record is JournalRecord.Pin || record is JournalRecord.Pause)
        }
        ExerciseRepository.update { it.copy(state = ExerciseState.PREPARING, clockMs = System.currentTimeMillis()) }
        startTicker()
        startPressure()

        scope.launch {
            try {
                if (saved == null) beginExercise() else exerciseClient.setUpdateCallback(callback)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                fail("Could not start tracking: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private suspend fun beginExercise() {
        val capabilities = exerciseClient.getCapabilitiesAsync().await()
        val type = listOf(ExerciseType.HIKING, ExerciseType.WALKING, ExerciseType.WORKOUT)
            .firstOrNull { it in capabilities.supportedExerciseTypes }
        if (type == null) {
            fail("This watch does not support hiking tracking.")
            return
        }
        val supported = capabilities.getExerciseTypeCapabilities(type).supportedDataTypes

        val hasAr = HikePermissions.hasActivityRecognition(this)
        val hasHr = HikePermissions.hasHeartRate(this)
        val hasLoc = HikePermissions.hasLocation(this)

        val wanted = mutableSetOf<DataType<*, *>>()
        fun request(dataType: DataType<*, *>): Boolean {
            if (dataType !in supported) return false
            wanted += dataType
            return true
        }

        if (hasHr) request(DataType.HEART_RATE_BPM)
        if (hasAr) {
            if (!request(DataType.DISTANCE_TOTAL)) request(DataType.DISTANCE)
            if (!request(DataType.STEPS_TOTAL)) request(DataType.STEPS)
            if (!request(DataType.CALORIES_TOTAL)) request(DataType.CALORIES)
            if (!request(DataType.ELEVATION_GAIN_TOTAL)) request(DataType.ELEVATION_GAIN)
            request(DataType.SPEED)
        }
        if (hasLoc) request(DataType.LOCATION)
        request(DataType.ABSOLUTE_ELEVATION)
        // Diagnostic: track points have had no height, so check what else this watch offers.
        Log.i("TrailheadGps", "absoluteElevationSupported=${DataType.ABSOLUTE_ELEVATION in supported}")

        if (wanted.isEmpty()) {
            fail("No supported sensors are available with the granted permissions.")
            return
        }

        // Trial: ask for heart rate every 5 s with the screen off, and see whether locations follow.
        val fastHeartRate = BatchingMode.HEART_RATE_5_SECONDS
            .takeIf { hasHr && it in capabilities.supportedBatchingModeOverrides }
        Log.i("TrailheadGps", "heartRate5sSupported=${fastHeartRate != null}")
        val config = ExerciseConfig(
            batchingModeOverrides = setOfNotNull(fastHeartRate),
            exerciseType = type,
            dataTypes = wanted,
            isAutoPauseAndResumeEnabled = false,
            isGpsEnabled = hasLoc,
        )
        exerciseClient.setUpdateCallback(callback)
        exerciseClient.startExerciseAsync(config).await()
    }

    private fun endHike() {
        if (!running) {
            shutdown()
            return
        }
        val ending = session
        scope.launch {
            runCatching { exerciseClient.endExerciseAsync().await() }
            // The ENDED update carries the last samples and finishes the hike; this is the fallback.
            delay(END_UPDATE_WAIT_MS)
            if (ending == session) finishUp()
        }
    }

    /** Marks the hike ended, queues the finished hike for the phone, then stops the service. */
    private fun finishUp() {
        if (finishing) return
        finishing = true
        ExerciseRepository.update { it.copy(state = ExerciseState.ENDED) }
        WatchProgressRepository.hikeEnded(this)
        val finalSnapshot = ExerciseRepository.snapshot.value
        val endedAtMs = System.currentTimeMillis()
        // Close off the journal now, so a hike started straight afterwards cannot take it over.
        val title = hikeTitle(endedAtMs)
        val id = hikeId
        val done = journal
        journal = null
        HikeRecorder.shared.sink = null
        done?.let {
            appendTotalsTo(it, finalSnapshot, endedAtMs)
            it.append(JournalRecord.End(endedAtMs, title), force = true)
        }
        scope.launch {
            // Telemetry stops after this, so tell the phone explicitly that the hike is over.
            val endedTelemetry = TelemetryMapper.fromSnapshot(finalSnapshot, endedAtMs, batteryPct = batteryPercent())
                .copy(hikeId = id)
            withContext(Dispatchers.IO) { PhoneSync.sendTelemetry(applicationContext, endedTelemetry) }

            val pkg = withContext(Dispatchers.IO) { finishedPackage(done, id, finalSnapshot, endedAtMs, title) }
            if (pkg != null) {
                val queued = withContext(Dispatchers.IO) {
                    val saved = runCatching { Outbox(filesDir).add(pkg) }.isSuccess
                    if (saved) pkg.summary.id in PhoneSync.flushOutbox(applicationContext)
                    else PhoneSync.sendHikePackage(applicationContext, pkg.summary.id, TrailCodec.encode(pkg))
                }
                ExerciseRepository.update { it.copy(packageQueued = queued) }
            }
            HikeJournal.busy -= id
            shutdown()
        }
    }

    /** Called from the ticker and from sensor deliveries: the ticker slows when the screen is off. */
    private fun saveTotalsIfDue(s: ExerciseSnapshot) {
        val now = System.currentTimeMillis()
        if (now - lastTotalsMs < TOTALS_INTERVAL_MS) return
        journal?.let {
            appendTotalsTo(it, s, now)
            lastTotalsMs = now
        }
    }

    private fun appendTotalsTo(target: HikeJournal, s: ExerciseSnapshot, atMs: Long) {
        val r = HikeRecorder.shared.recording.value
        target.append(
            JournalRecord.Totals(
                atMs, s.distanceM, s.elapsedMovingMs, s.elevationGainM, s.steps, s.activeKcal,
                r.avgHeartRateBpm, r.peakHeartRateBpm, r.maxPressureDropHpa,
            ),
        )
    }

    /**
     * The full-resolution hike from the journal. If the journal failed, the thinned list in memory is
     * sent instead and marked incomplete. Journals are kept until the phone can acknowledge them.
     */
    private fun finishedPackage(
        current: HikeJournal?, id: String, s: ExerciseSnapshot, endedAtMs: Long, title: String,
    ): HikePackage? {
        current?.close()
        if (current != null && !current.failed) {
            val result = runCatching { JournalReplay.build(Journal.read(current.file.readBytes()), title) }.getOrNull()
            if (result is JournalReplay.Result.Built) return result.pkg
            if (result == JournalReplay.Result.NothingToKeep) {
                current.file.delete()
                return null
            }
        }
        Log.w(TAG, "Journal unusable; sending the reduced-detail track")
        return HikeRecorder.shared.buildPackage(s, endedAtMs, title, id)
            ?.let { it.copy(summary = it.summary.copy(incomplete = true)) }
    }

    private fun hikeTitle(epochMs: Long): String =
        "Hike " + DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a", Locale.getDefault())
            .format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))

    private fun fail(message: String) {
        WatchProgressRepository.hikeAborted(this)
        journal?.let { failing ->
            val empty = HikeRecorder.shared.recording.value.track.isEmpty()
            HikeRecorder.shared.sink = null
            journal = null
            HikeJournal.busy -= hikeId
            Thread { failing.close(); if (empty) failing.file.delete() }.start()
        }
        ExerciseRepository.update { it.copy(state = ExerciseState.IDLE, message = message) }
        shutdown()
    }

    private fun shutdown() {
        tickerJob?.cancel()
        stopPressure()
        if (running) {
            runCatching { exerciseClient.clearUpdateCallbackAsync(callback) }
        }
        running = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ---------------------------------------------------------------- Health Services updates

    private val callback = object : ExerciseUpdateCallback {
        override fun onExerciseUpdateReceived(update: ExerciseUpdate) = handleUpdate(update)

        override fun onLapSummaryReceived(lapSummary: ExerciseLapSummary) = Unit

        override fun onRegistered() = Unit

        override fun onRegistrationFailed(throwable: Throwable) {
            fail("Could not connect to Health Services (${throwable.javaClass.simpleName}).")
        }

        override fun onAvailabilityChanged(dataType: DataType<*, *>, availability: Availability) {
            if (availability is LocationAvailability) {
                val status = when (availability) {
                    LocationAvailability.ACQUIRED_TETHERED,
                    LocationAvailability.ACQUIRED_UNTETHERED -> GpsStatus.ACQUIRED
                    LocationAvailability.ACQUIRING -> GpsStatus.ACQUIRING
                    else -> GpsStatus.UNAVAILABLE
                }
                ExerciseRepository.update { it.copy(gpsStatus = status) }
                journal?.append(JournalRecord.Gps(status == GpsStatus.ACQUIRED, System.currentTimeMillis()))
            }
        }
    }

    private fun handleUpdate(update: ExerciseUpdate) {
        val hsState = update.exerciseStateInfo.state
        checkpoint = update.activeDurationCheckpoint
        val metrics = update.latestMetrics

        val hr = metrics.getData(DataType.HEART_RATE_BPM).lastOrNull()?.value?.roundToInt()
        val speed = metrics.getData(DataType.SPEED).lastOrNull()?.value
        val locPoint = metrics.getData(DataType.LOCATION).lastOrNull()
        val location = locPoint?.value
        // Health Services marks "unavailable" values with sentinels (e.g. Double.MAX_VALUE), not just NaN.
        val altitude = location?.altitude?.takeIf { it.isFinite() && it > -1_000.0 && it < 12_000.0 }
        val accuracy = (locPoint?.accuracy as? LocationAccuracy)?.horizontalPositionErrorMeters
            ?.toFloat()
            ?.takeIf { it.isFinite() && it >= 0f && it < 10_000f }

        // GPS altitude feeds both the storm detector's "not climbing" gate and barometer calibration.
        if (altitude != null) {
            latestGpsAltitudeM = altitude
            val pressure = latestPressureHpa
            if (pressure != null && (accuracy == null || accuracy <= CALIBRATION_MAX_ACCURACY_M)) {
                baroAltitude.calibrate(pressure, altitude)
            }
        }

        // Prefer aggregate totals; accumulate deltas only if that is all the device reports.
        val distanceDeltas = metrics.getData(DataType.DISTANCE)
        if (distanceDeltas.isNotEmpty()) accDistanceM += distanceDeltas.sumOf { it.value }
        val newDistance = metrics.getData(DataType.DISTANCE_TOTAL)?.total
            ?: if (distanceDeltas.isNotEmpty()) accDistanceM else null

        val stepDeltas = metrics.getData(DataType.STEPS)
        if (stepDeltas.isNotEmpty()) accSteps += stepDeltas.sumOf { it.value }
        val newSteps = metrics.getData(DataType.STEPS_TOTAL)?.total
            ?: if (stepDeltas.isNotEmpty()) accSteps else null

        val kcalDeltas = metrics.getData(DataType.CALORIES)
        if (kcalDeltas.isNotEmpty()) accKcal += kcalDeltas.sumOf { it.value }
        val newKcal = metrics.getData(DataType.CALORIES_TOTAL)?.total
            ?: if (kcalDeltas.isNotEmpty()) accKcal else null

        val gainDeltas = metrics.getData(DataType.ELEVATION_GAIN)
        if (gainDeltas.isNotEmpty()) accGainM += gainDeltas.sumOf { it.value }
        val newGain = metrics.getData(DataType.ELEVATION_GAIN_TOTAL)?.total
            ?: if (gainDeltas.isNotEmpty()) accGainM else null

        val changedAtMs = checkpoint?.time?.toEpochMilli()
        if (changedAtMs != null && (hsState.isPaused || hsState == HsExerciseState.ACTIVE)) {
            HikeRecorder.shared.setPaused(hsState.isPaused, changedAtMs)
        }
        recordLocations(metrics)

        ExerciseRepository.update { s ->
            val coreState = when {
                hsState.isEnded -> ExerciseState.ENDED
                hsState.isPaused -> ExerciseState.PAUSED
                hsState == HsExerciseState.ACTIVE -> ExerciseState.ACTIVE
                hsState == HsExerciseState.PREPARING -> ExerciseState.PREPARING
                else -> s.state
            }
            s.copy(
                state = coreState,
                message = null,
                heartRateBpm = hr ?: s.heartRateBpm,
                speedMps = speed ?: s.speedMps,
                distanceM = newDistance ?: s.distanceM,
                steps = newSteps ?: s.steps,
                activeKcal = newKcal ?: s.activeKcal,
                elevationGainM = newGain ?: s.elevationGainM,
                latitude = location?.latitude ?: s.latitude,
                longitude = location?.longitude ?: s.longitude,
                gpsAltitudeM = altitude ?: s.gpsAltitudeM,
                horizontalAccuracyM = accuracy ?: s.horizontalAccuracyM,
                elapsedMovingMs = elapsedNow(coreState),
                clockMs = System.currentTimeMillis(),
            )
        }

        if (hsState.isEnded) finishUp()
        saveTotalsIfDue(ExerciseRepository.snapshot.value)
    }

    /** Keeps every delivered sample: with the screen off they arrive in batches. */
    private fun recordLocations(metrics: DataPointContainer) {
        fun timeOf(fromBoot: Duration) = bootMs + fromBoot.toMillis()
        // Remember readings from every delivery, including ones with no location in them.
        metrics.getData(DataType.HEART_RATE_BPM).forEach { heartLog.addLast(timeOf(it.timeDurationFromBoot) to it.value) }
        metrics.getData(DataType.SPEED).forEach { speedLog.addLast(timeOf(it.timeDurationFromBoot) to it.value) }
        while (heartLog.size > SENSOR_LOG_SIZE) heartLog.removeFirst()
        while (speedLog.size > SENSOR_LOG_SIZE) speedLog.removeFirst()
        // Recorded and logged only: the storm detector and barometer calibration do not use it.
        metrics.getData(DataType.ABSOLUTE_ELEVATION)
            .filter { it.value.isFinite() && it.value > -1_000.0 && it.value < 12_000.0 }
            .forEach { elevationLog.addLast(timeOf(it.timeDurationFromBoot) to it.value) }
        while (elevationLog.size > SENSOR_LOG_SIZE) elevationLog.removeFirst()
        val nowMs = System.currentTimeMillis()
        val latestElevation = elevationLog.lastOrNull()?.second
        if (latestElevation != null && nowMs - lastElevationLogMs >= ELEVATION_LOG_INTERVAL_MS) {
            lastElevationLogMs = nowMs
            Log.i("TrailheadGps", "elevation=${latestElevation}m pressure=${latestPressureHpa}hPa")
        }
        val heartCount = metrics.getData(DataType.HEART_RATE_BPM).size
        if (heartCount > 0) Log.i("TrailheadGps", "heart=$heartCount")
        val fixes = metrics.getData(DataType.LOCATION)
        if (fixes.isEmpty()) return
        fun nearest(log: ArrayDeque<Pair<Long, Double>>, t: Long): Double? =
            log.minByOrNull { abs(it.first - t) }?.takeIf { abs(it.first - t) <= MATCH_SAMPLE_MS }?.second
        val points = fixes.map { fix ->
            val t = timeOf(fix.timeDurationFromBoot)
            val altitude = fix.value.altitude.takeIf { it.isFinite() && it > -1_000.0 && it < 12_000.0 }
            val pressure = pressureLog.minByOrNull { abs(it.first - t) }?.takeIf { abs(it.first - t) <= MATCH_PRESSURE_MS }
            TrackPoint(
                timestampMs = t,
                latitude = fix.value.latitude,
                longitude = fix.value.longitude,
                altitudeGpsM = altitude,
                altitudeWatchM = nearest(elevationLog, t),
                altitudeBaroM = pressure?.let { baroAltitude.altitudeM(it.second) },
                horizontalAccuracyM = (fix.accuracy as? LocationAccuracy)?.horizontalPositionErrorMeters
                    ?.toFloat()?.takeIf { it.isFinite() && it >= 0f && it < 10_000f },
                speedMps = nearest(speedLog, t)?.toFloat(),
                heartRateBpm = nearest(heartLog, t)?.roundToInt(),
            )
        }
        val kept = HikeRecorder.shared.addPoints(points)
        val now = System.currentTimeMillis()
        Log.i("TrailheadGps", "batch=${points.size} kept=$kept " +
            "span=${(points.maxOf { it.timestampMs } - points.minOf { it.timestampMs }) / 1000}s " +
            "oldest=${(now - points.minOf { it.timestampMs }) / 1000}s ago")
    }

    /** Active duration anchored to Health Services' checkpoint, so it matches the watch's own timer. */
    private fun elapsedNow(state: ExerciseState): Long {
        val cp = checkpoint ?: return 0L
        val base = cp.activeDuration.toMillis()
        if (state != ExerciseState.ACTIVE) return base
        return base + Duration.between(cp.time, Instant.now()).toMillis().coerceAtLeast(0L)
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            var tick = 0
            while (isActive) {
                delay(1_000L)
                ExerciseRepository.update {
                    it.copy(elapsedMovingMs = elapsedNow(it.state), clockMs = System.currentTimeMillis())
                }
                val snapshot = ExerciseRepository.snapshot.value
                val telemetry = TelemetryMapper.fromSnapshot(snapshot, snapshot.clockMs, batteryPct = batteryPercent())
                    .copy(hikeId = hikeId.ifEmpty { null })
                HikeRecorder.shared.record(snapshot, telemetry, takePoint = false)

                tick++
                saveTotalsIfDue(snapshot)
                if (journal?.failed == true && !snapshot.journalFailed) {
                    Log.w(TAG, "Journal write failed; recording continues in memory")
                    ExerciseRepository.update { it.copy(journalFailed = true) }
                }
                val live = snapshot.state == ExerciseState.ACTIVE || snapshot.state == ExerciseState.PAUSED
                if (live && tick % TELEMETRY_EVERY_TICKS == 0) pushTelemetry(telemetry)
            }
        }
    }

    /** Streams one packet to the phone; skipped if the previous one is still in flight. */
    private fun pushTelemetry(telemetry: WatchTelemetry) {
        if (sending) return
        sending = true
        scope.launch(Dispatchers.IO) {
            try {
                val delivered = PhoneSync.sendTelemetry(applicationContext, telemetry)
                ExerciseRepository.update { it.copy(phoneLinked = delivered) }
            } finally {
                sending = false
            }
        }
    }

    private fun batteryPercent(): Int? =
        getSystemService(BatteryManager::class.java)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 }

    // ---------------------------------------------------------------- barometer + storm monitor

    private val pressureListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val hpa = event.values.firstOrNull()?.toDouble() ?: return
            // Sensor timestamps are nanoseconds since boot, which also stays correct for batched events.
            val bootEpochMs = System.currentTimeMillis() - SystemClock.elapsedRealtime()
            onPressure(bootEpochMs + event.timestamp / 1_000_000L, hpa)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private fun startPressure() {
        val manager = getSystemService(SensorManager::class.java) ?: return
        val sensor = manager.getDefaultSensor(Sensor.TYPE_PRESSURE) ?: return
        sensorManager = manager
        // Weather changes slowly: sample every 5 s and let the hardware batch up to 30 s of readings,
        // so the main processor is not woken for every sample.
        manager.registerListener(pressureListener, sensor, PRESSURE_PERIOD_US, PRESSURE_MAX_LATENCY_US)
    }

    private fun stopPressure() {
        sensorManager?.unregisterListener(pressureListener)
        sensorManager = null
    }

    private fun onPressure(tMs: Long, rawHpa: Double) {
        latestPressureHpa = rawHpa
        pressureLog.addLast(tMs to rawHpa)
        if (pressureLog.size > PRESSURE_LOG_SIZE) pressureLog.removeFirst()
        val effective = if (System.currentTimeMillis() < debugOffsetUntilMs) rawHpa + debugOffsetHpa else rawHpa
        val assessment = detector.update(tMs, effective, latestGpsAltitudeM)
        publishPressure(effective, rawHpa, assessment)
        if (assessment.level != lastLoggedLevel) {
            Log.i(TAG, "Storm level $lastLoggedLevel -> ${assessment.level} " +
                "(delta=${assessment.deltaHpa}, altDelta=${assessment.altitudeDeltaM}, window=${assessment.windowMinutes}m)")
            lastLoggedLevel = assessment.level
        }
        if (assessment.newlyEscalated) alertStorm(assessment)
    }

    private fun publishPressure(shownHpa: Double, rawHpa: Double, assessment: StormDropDetector.Assessment) {
        val altitude = baroAltitude.altitudeM(rawHpa)
        ExerciseRepository.update {
            it.copy(
                pressureHpa = shownHpa.toFloat(),
                baroAltitudeM = altitude ?: it.baroAltitudeM,
                storm = assessment,
            )
        }
    }

    private fun alertStorm(assessment: StormDropDetector.Assessment) {
        val vibrator = getSystemService(Vibrator::class.java)
        if (vibrator != null && vibrator.hasVibrator()) {
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 200, 500, 200, 800), -1))
        }
        val title = if (assessment.level == StormAlertLevel.WARNING) "Rapid pressure drop" else "Pressure falling"
        val detail = assessment.deltaHpa?.let {
            String.format(Locale.US, "%+.1f hPa in %d min", it, assessment.windowMinutes)
        } ?: "Weather may be changing"
        val notification = NotificationCompat.Builder(this, STORM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_hike)
            .setContentTitle("\u26A0 $title")
            .setContentText(detail)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(tapIntent())
            .build()
        getSystemService(NotificationManager::class.java).notify(STORM_NOTIFICATION_ID, notification)
    }

    /**
     * Debug only (see MainActivity): replays 90 minutes of a steady 4.5 hPa drop at a fixed
     * altitude, and keeps shifting live readings by the same amount for 10 minutes so the
     * alert does not clear immediately.
     */
    private fun debugStorm() {
        val now = System.currentTimeMillis()
        val basePressure = latestPressureHpa ?: 1013.0
        val altitude = latestGpsAltitudeM ?: 100.0
        detector.reset()
        var escalated: StormDropDetector.Assessment? = null
        var last: StormDropDetector.Assessment? = null
        for (i in 0..90) {
            val a = detector.update(now - (90 - i) * 60_000L, basePressure - i * 0.05, altitude)
            if (a.newlyEscalated) escalated = a
            last = a
        }
        Log.i(TAG, "Debug storm injected (base=${basePressure}, alt=${altitude})")
        debugOffsetHpa = -90 * 0.05
        debugOffsetUntilMs = now + 10 * 60_000L
        last?.let { publishPressure(basePressure + debugOffsetHpa, basePressure, it) }
        escalated?.let { alertStorm(it) }
    }

    // ---------------------------------------------------------------- notification

    private fun createChannels() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Hike in progress", NotificationManager.IMPORTANCE_LOW)
        )
        manager.createNotificationChannel(
            NotificationChannel(STORM_CHANNEL_ID, "Storm alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(false) // the service vibrates explicitly so it works even if notifications are off
            }
        )
    }

    private fun tapIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildNotification(): Notification {
        val tapIntent = tapIntent()
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_hike)
            .setContentTitle("Trailhead")
            .setContentText("Hike in progress")
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setOngoing(true)
            .setContentIntent(tapIntent)

        // Shows a "return to hike" indicator on the watch face and recents.
        OngoingActivity.Builder(applicationContext, NOTIFICATION_ID, builder)
            .setStaticIcon(R.drawable.ic_hike)
            .setTouchIntent(tapIntent)
            .setStatus(Status.Builder().addTemplate("Hiking").build())
            .build()
            .apply(applicationContext)

        return builder.build()
    }

    companion object {
        private const val TAG = "TrailheadStorm"
        private const val CHANNEL_ID = "hike_session"
        private const val STORM_CHANNEL_ID = "storm_alerts"
        private const val NOTIFICATION_ID = 1001
        private const val STORM_NOTIFICATION_ID = 1002
        private const val CALIBRATION_MAX_ACCURACY_M = 30f
        private const val TOTALS_INTERVAL_MS = 30_000L
        private const val END_UPDATE_WAIT_MS = 3_000L
        private const val MATCH_PRESSURE_MS = 30_000L
        private const val MATCH_SAMPLE_MS = 10_000L
        private const val ELEVATION_LOG_INTERVAL_MS = 10_000L
        private const val SENSOR_LOG_SIZE = 3_000
        private const val PRESSURE_LOG_SIZE = 3_000
        private const val TELEMETRY_EVERY_TICKS = 3 // one packet to the phone every 3 s
        private const val PRESSURE_PERIOD_US = 5_000_000
        private const val PRESSURE_MAX_LATENCY_US = 30_000_000
        private const val ACTION_REJOIN = "com.trailhead.wear.action.REJOIN"
        private const val EXTRA_HIKE_ID = "hikeId"
        private const val ACTION_START = "com.trailhead.wear.action.START"
        private const val ACTION_PAUSE = "com.trailhead.wear.action.PAUSE"
        private const val ACTION_RESUME = "com.trailhead.wear.action.RESUME"
        private const val ACTION_END = "com.trailhead.wear.action.END"
        private const val ACTION_DEBUG_STORM = "com.trailhead.wear.action.DEBUG_STORM"

        private fun intentFor(context: Context, action: String) =
            Intent(context, ExerciseService::class.java).setAction(action)

        fun rejoin(context: Context, hikeId: String) {
            val intent = intentFor(context, ACTION_REJOIN).putExtra(EXTRA_HIKE_ID, hikeId)
            ContextCompat.startForegroundService(context, intent)
        }

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, intentFor(context, ACTION_START))
        }

        fun pause(context: Context) { context.startService(intentFor(context, ACTION_PAUSE)) }
        fun resume(context: Context) { context.startService(intentFor(context, ACTION_RESUME)) }
        fun end(context: Context) { context.startService(intentFor(context, ACTION_END)) }
        fun debugStorm(context: Context) { context.startService(intentFor(context, ACTION_DEBUG_STORM)) }
    }
}
