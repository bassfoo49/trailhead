package com.trailhead.app.routing

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import com.trailhead.core.geo.MapArea
import com.trailhead.core.network.ImportOutcome
import com.trailhead.core.network.NetworkSegment
import com.trailhead.core.network.decodeCoordinates
import com.trailhead.core.network.RoutingInstaller
import com.trailhead.core.network.RoutingManifest
import com.trailhead.core.network.StartupResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/** Washington's routing database on this phone. Kept apart from routes, hikes and backups. */
object RoutingDatabase {
    data class Status(val installed: RoutingManifest? = null, val busy: Boolean = false, val message: String? = null)

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _planning = MutableStateFlow(false)
    /** True while Plan mode is open; the database is not replaced then. */
    val planning: StateFlow<Boolean> = _planning.asStateFlow()

    fun setPlanning(open: Boolean) {
        if (open && _status.value.busy) return
        _planning.value = open
    }

    /** Segments whose bounds meet the box, at most [limit]. Blocking; call off the main thread. */
    fun segments(context: Context, area: MapArea, limit: Int = 1500): List<NetworkSegment> {
        val manifest = _status.value.installed ?: return emptyList()
        val db = BundledSQLiteDriver().open(installer(context).fileFor(manifest).path, SQLITE_OPEN_READONLY)
        try {
            val main = db.query("segment", "NULL", area, limit)
            // Schema 1 databases have no connector table.
            return if (manifest.schemaVersion < 2) main else main + db.query("connector", "s.source", area, limit)
        } finally {
            db.close()
        }
    }

    private fun SQLiteConnection.query(table: String, source: String, area: MapArea, limit: Int): List<NetworkSegment> =
        prepare(
            "SELECT s.segment_id, s.way_id, s.from_node, s.to_node, s.length_m, s.coords, " +
                "s.access_status, s.highway, s.name, s.foot_oneway, $source " +
                "FROM segment_rtree r JOIN segment_key k ON k.key = r.key " +
                "JOIN $table s ON s.segment_id = k.segment_id " +
                "WHERE r.max_lat >= ? AND r.min_lat <= ? AND r.max_lon >= ? AND r.min_lon <= ? LIMIT ?"
        ).use { q ->
            q.bindDouble(1, area.south)
            q.bindDouble(2, area.north)
            q.bindDouble(3, area.west)
            q.bindDouble(4, area.east)
            q.bindLong(5, limit.toLong())
            buildList {
                while (q.step()) {
                    add(
                        NetworkSegment(
                            id = q.getText(0), wayId = q.getLong(1), fromNode = q.getLong(2), toNode = q.getLong(3),
                            lengthM = q.getDouble(4), points = decodeCoordinates(q.getBlob(5)),
                            access = q.getText(6), highway = q.getText(7),
                            name = if (q.isNull(8)) null else q.getText(8),
                            footOneway = if (q.isNull(9)) null else q.getText(9),
                            connectorSource = if (q.isNull(10)) null else q.getText(10),
                        )
                    )
                }
            }
        }

    // Its own scope, so leaving the screen does not abandon an import.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var startupDone = false
    private var installer: RoutingInstaller? = null

    @Synchronized
    private fun installer(context: Context): RoutingInstaller = installer ?: RoutingInstaller(
        File(context.applicationContext.noBackupFilesDir, "routing/WA"), "WA", ::problemWith,
    ).also { installer = it }

    /** Safe to call often: the restart check runs once per app process. */
    fun start(context: Context, hikeActive: Boolean) {
        val app = context.applicationContext
        scope.launch { startupCheck(app, hikeActive) }
    }

    @Synchronized
    private fun startupCheck(context: Context, hikeActive: Boolean) {
        if (startupDone) return
        startupDone = true
        val result = installer(context).onStartup(hikeActive)
        _status.value = Status(
            installed = installer(context).state().active,
            message = when (result) {
                StartupResult.ROLLED_BACK -> "The new database could not be used, so the previous one was restored."
                StartupResult.BROKEN -> "The database cannot be opened. Import it again."
                else -> null
            },
        )
    }

    /** [uris] are the two files picked together: the database and its manifest. */
    fun import(context: Context, uris: List<Uri>) {
        val app = context.applicationContext
        if (_status.value.busy || _planning.value) return
        _status.value = _status.value.copy(busy = true, message = "Copying and checking...")
        scope.launch {
            startupCheck(app, hikeActive = true) // if it has not run yet, delete nothing old
            val message = runCatching { runImport(app, uris) }
                .getOrElse { "The import failed: ${it.message ?: it.javaClass.simpleName}" }
            _status.value = Status(installed = installer(app).state().active, message = message)
        }
    }

    private fun runImport(context: Context, uris: List<Uri>): String {
        val named = uris.associateBy { displayName(context, it) }
        val manifestUri = named.entries.singleOrNull { it.key.endsWith(".json") }?.value
        val databaseUri = named.entries.singleOrNull { it.key.endsWith(".sqlite") }?.value
        if (uris.size != 2 || manifestUri == null || databaseUri == null) {
            return "Pick two files together: the .sqlite database and its .manifest.json."
        }
        val resolver = context.contentResolver
        val text = resolver.openInputStream(manifestUri)?.use { String(it.readNBytes(64 * 1024)) }
        val manifest = text?.let { installer(context).parseManifest(it) } ?: return "The manifest could not be read."
        val outcome = installer(context).install(manifest) {
            requireNotNull(resolver.openInputStream(databaseUri)) { "the database could not be opened" }
        }
        return when (outcome) {
            is ImportOutcome.Installed ->
                "Installed. You can delete the copied files from shared storage. Restart the app to finish an update."
            is ImportOutcome.Rejected -> outcome.reason
        }
    }

    private fun displayName(context: Context, uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()

    /** Opens read-only and runs the compatibility and spatial checks. Null means usable. */
    private fun problemWith(file: File, manifest: RoutingManifest): String? {
        if (!file.isFile) return "The database file is missing."
        return runCatching {
            val db = BundledSQLiteDriver().open(file.path, SQLITE_OPEN_READONLY)
            try {
                val schema = db.prepare("SELECT value FROM meta WHERE key='runtime_schema_version'").use {
                    if (it.step()) it.getText(0) else null
                }
                val p = manifest.probe
                val found = db.prepare(
                    "SELECT COUNT(*) FROM segment_rtree r JOIN segment_key k ON k.key = r.key " +
                        "JOIN segment s ON s.segment_id = k.segment_id " +
                        "WHERE r.max_lat >= ? AND r.min_lat <= ? AND r.max_lon >= ? AND r.min_lon <= ? " +
                        "AND k.segment_id = ?"
                ).use {
                    it.bindDouble(1, p.minLat)
                    it.bindDouble(2, p.maxLat)
                    it.bindDouble(3, p.minLon)
                    it.bindDouble(4, p.maxLon)
                    it.bindText(5, p.segmentId)
                    it.step() && it.getLong(0) == 1L
                }
                when {
                    schema != manifest.schemaVersion.toString() -> "The database layout is not supported."
                    !found -> "The database failed the map search check."
                    else -> null
                }
            } finally {
                db.close()
            }
        }.getOrElse { "The database could not be opened: ${it.message}" }
    }
}
