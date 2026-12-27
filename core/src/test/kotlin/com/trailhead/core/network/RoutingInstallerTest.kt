package com.trailhead.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.security.MessageDigest

class RoutingInstallerTest {
    @get:Rule val folder = TemporaryFolder()

    private val broken = mutableSetOf<String>()
    private var free = Long.MAX_VALUE

    private val installer by lazy {
        RoutingInstaller(
            folder.root, "WA",
            check = { file, m -> if (!file.exists() || m.databaseVersion in broken) "unusable" else null },
            freeBytes = { free },
        )
    }

    private fun manifest(version: String): RoutingManifest {
        val bytes = version.toByteArray()
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        return RoutingManifest(1, "WA", version, 1, bytes.size.toLong(), hash, 1, SpatialProbe("s", 0.0, 1.0, 0.0, 1.0))
    }

    private fun install(version: String, content: String = version) =
        installer.install(manifest(version)) { content.byteInputStream() }

    private fun rejected(outcome: ImportOutcome) = assertTrue("$outcome", outcome is ImportOutcome.Rejected)

    @Test fun firstInstall() {
        assertEquals(ImportOutcome.Installed(manifest("v1")), install("v1"))
        assertEquals(InstallState(active = manifest("v1")), installer.state())
        assertEquals(StartupResult.OK, installer.onStartup(false))
    }

    @Test fun firstInstallMeasuresRealFreeSpaceBeforeTheFolderExists() {
        val fresh = RoutingInstaller(folder.root.resolve("routing/WA"), "WA", check = { _, _ -> null })
        assertEquals(ImportOutcome.Installed(manifest("v1")), fresh.install(manifest("v1")) { "v1".byteInputStream() })
    }

    @Test fun updateKeepsOldUntilRestartCheckPasses() {
        install("v1"); install("v2")
        assertTrue(installer.fileFor(manifest("v1")).exists())
        rejected(install("v3")) // one pending update at a time
        assertEquals(StartupResult.CONFIRMED, installer.onStartup(false))
        assertFalse(installer.fileFor(manifest("v1")).exists())
    }

    @Test fun oldVersionIsKeptDuringASession() {
        install("v1"); install("v2")
        assertEquals(StartupResult.OK, installer.onStartup(true))
        assertTrue(installer.fileFor(manifest("v1")).exists())
    }

    @Test fun oldVersionGoesOnceIdleWithoutAnotherRestart() {
        install("v1"); install("v2")
        assertFalse(installer.cleanUpIfIdle(false)) // not validated after a restart yet
        installer.onStartup(true)
        assertFalse(installer.cleanUpIfIdle(true))
        assertTrue(installer.cleanUpIfIdle(false))
        assertFalse(installer.fileFor(manifest("v1")).exists())
        assertEquals(InstallState(active = manifest("v2")), installer.state())
    }

    @Test fun requiredSpaceGrowsWithTheFile() {
        val mb = 1L shl 20
        assertEquals(150 * mb, RoutingInstaller.requiredBytes(50 * mb))
        assertEquals(2200 * mb, RoutingInstaller.requiredBytes(2000 * mb))
    }

    @Test fun rollsBackWhenNewVersionFailsAfterRestart() {
        install("v1"); install("v2")
        broken += "v2"
        assertEquals(StartupResult.ROLLED_BACK, installer.onStartup(false))
        assertEquals(InstallState(active = manifest("v1")), installer.state())
        assertFalse(installer.fileFor(manifest("v2")).exists())
    }

    @Test fun badImportsLeaveTheActiveVersion() {
        install("v1")
        rejected(install("v2", content = "xx")) // wrong hash
        rejected(install("v2", content = "v2 and more")) // wrong size
        rejected(installer.install(manifest("v2")) { throw IOException("unplugged") })
        broken += "v3"
        rejected(install("v3"))
        free = 0
        rejected(install("v4"))
        assertEquals(InstallState(active = manifest("v1")), installer.state())
        assertFalse(folder.root.resolve("incoming.part").exists())
    }

    @Test fun rejectsAnotherStateAndAReinstall() {
        install("v1")
        rejected(install("v1"))
        rejected(installer.install(manifest("v2").copy(state = "OR")) { "v2".byteInputStream() })
    }

    @Test fun aBrokenOnlyCopyCanBeImportedAgain() {
        install("v1")
        installer.fileFor(manifest("v1")).delete()
        assertEquals(StartupResult.BROKEN, installer.onStartup(false))
        assertEquals(ImportOutcome.Installed(manifest("v1")), install("v1"))
    }
}
