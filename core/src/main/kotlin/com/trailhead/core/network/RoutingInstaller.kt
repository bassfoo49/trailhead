package com.trailhead.core.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** A box holding a known segment, used to check that spatial queries work. */
@Serializable
data class SpatialProbe(
    val segmentId: String,
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double,
)

/** Written next to the database by tools/osm_pipeline/build_runtime.py. */
@Serializable
data class RoutingManifest(
    val format: Int,
    val state: String,
    val databaseVersion: String,
    val schemaVersion: Int,
    val sizeBytes: Long,
    val sha256: String,
    val segmentCount: Long,
    val probe: SpatialProbe,
    /** Reviewed connectors included; 0 before schema 2. */
    val connectorCount: Long = 0,
)

@Serializable
data class InstallState(
    val active: RoutingManifest? = null,
    /** Kept until [active] passes a check after an app restart. */
    val previous: RoutingManifest? = null,
    /** [active] has passed its check after a restart, so [previous] may go as soon as the app is idle. */
    val validated: Boolean = false,
)

sealed interface ImportOutcome {
    data class Installed(val manifest: RoutingManifest) : ImportOutcome
    data class Rejected(val reason: String) : ImportOutcome
}

enum class StartupResult { NOTHING_INSTALLED, OK, CONFIRMED, ROLLED_BACK, BROKEN }

/**
 * Staged, verified, atomic installation of one state's routing database (Decision 8).
 * [check] opens a database and returns why it cannot be used, or null if it can.
 */
class RoutingInstaller(
    private val dir: File,
    private val state: String,
    private val check: (File, RoutingManifest) -> String?,
    private val freeBytes: () -> Long = { dir.usableSpace },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val stateFile = File(dir, "state.json")
    private val incoming = File(dir, "incoming.part")

    fun fileFor(manifest: RoutingManifest) = File(dir, "${manifest.sha256}.sqlite")

    @Synchronized
    fun state(): InstallState =
        runCatching { json.decodeFromString<InstallState>(stateFile.readText()) }.getOrDefault(InstallState())

    /** Null if the text is not a manifest this app understands. */
    fun parseManifest(text: String): RoutingManifest? =
        runCatching { json.decodeFromString<RoutingManifest>(text) }.getOrNull()

    /** [open] supplies the database bytes; it is streamed, never held in memory. */
    @Synchronized
    fun install(manifest: RoutingManifest, open: () -> InputStream): ImportOutcome {
        dir.mkdirs() // first: a folder that does not exist reports no free space
        val current = state()
        rejection(manifest, current)?.let { return ImportOutcome.Rejected(it) }
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            open().use { input ->
                incoming.outputStream().use { output ->
                    val buffer = ByteArray(1 shl 16)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        size += n
                        if (size > manifest.sizeBytes) break
                        digest.update(buffer, 0, n)
                        output.write(buffer, 0, n)
                    }
                }
            }
            if (size != manifest.sizeBytes) return ImportOutcome.Rejected("The file size does not match the manifest.")
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (hash != manifest.sha256) return ImportOutcome.Rejected("The file is damaged or is not the one in the manifest.")
            check(incoming, manifest)?.let { return ImportOutcome.Rejected(it) }

            move(incoming, fileFor(manifest))
            // The same file again (repairing a broken copy) has nothing to fall back to.
            val previous = current.active?.takeIf { it.sha256 != manifest.sha256 }
            save(InstallState(active = manifest, previous = previous))
            return ImportOutcome.Installed(manifest)
        } catch (e: Exception) {
            return ImportOutcome.Rejected("The import did not finish: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            incoming.delete()
        }
    }

    private fun rejection(m: RoutingManifest, current: InstallState): String? = when {
        m.format != 1 || m.schemaVersion !in 1..2 -> "This database needs a different version of the app."
        m.state != state -> "This database is for ${m.state}, not $state."
        !m.sha256.matches(Regex("[0-9a-f]{64}")) || m.sizeBytes <= 0 -> "The manifest is not valid."
        current.previous != null && current.validated -> "The old version is removed once no hike or planning is active."
        current.previous != null -> "Restart the app to finish the last update first."
        current.active?.sha256 == m.sha256 && check(fileFor(m), m) == null -> "This database is already installed."
        freeBytes() < requiredBytes(m.sizeBytes) ->
            "Not enough free storage: ${megabytes(requiredBytes(m.sizeBytes))} MB needed, ${megabytes(freeBytes())} MB free."
        else -> null
    }

    /**
     * Call once per app process, before anything opens the database and never after an import
     * in the same process. The old version is kept while [sessionActive].
     */
    @Synchronized
    fun onStartup(sessionActive: Boolean): StartupResult {
        incoming.delete() // left by an interrupted import
        val current = state()
        val active = current.active ?: return StartupResult.NOTHING_INSTALLED
        val previous = current.previous
        if (check(fileFor(active), active) != null) {
            if (previous == null || check(fileFor(previous), previous) != null) return StartupResult.BROKEN
            save(InstallState(active = previous))
            fileFor(active).delete()
            return StartupResult.ROLLED_BACK
        }
        if (previous != null) save(current.copy(validated = true))
        val removed = cleanUpIfIdle(sessionActive)
        removeUnreferenced()
        return if (removed) StartupResult.CONFIRMED else StartupResult.OK
    }

    /** Removes the old version once the new one has been validated and nothing is using the database. */
    @Synchronized
    fun cleanUpIfIdle(sessionActive: Boolean): Boolean {
        val current = state()
        if (current.previous == null || !current.validated || sessionActive) return false
        save(InstallState(active = current.active))
        removeUnreferenced()
        return true
    }

    private fun removeUnreferenced() {
        val saved = state()
        val keep = listOfNotNull(saved.active, saved.previous).map { fileFor(it).name }
        dir.listFiles()?.filter { it.extension == "sqlite" && it.name !in keep }?.forEach { it.delete() }
    }

    private fun save(next: InstallState) {
        val temp = File(dir, "state.tmp")
        temp.writeText(json.encodeToString(next))
        move(temp, stateFile)
    }

    private fun move(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    companion object {
        private const val MIN_MARGIN_BYTES = 100L * 1024 * 1024

        /** Space for the incoming copy, plus a tenth of its size (at least 100 MB) to spare. */
        fun requiredBytes(sizeBytes: Long) = sizeBytes + maxOf(MIN_MARGIN_BYTES, sizeBytes / 10)

        private fun megabytes(bytes: Long) = (bytes + (1 shl 20) - 1) shr 20
    }
}
