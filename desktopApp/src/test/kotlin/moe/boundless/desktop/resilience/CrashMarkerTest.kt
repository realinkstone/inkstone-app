package moe.boundless.desktop.resilience

import java.nio.file.Files
import java.nio.file.attribute.FileTime
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CrashMarkerTest {
    private val directory = Files.createTempDirectory("marker")
    private val file = directory.resolve("running.marker")

    @Test
    fun `a first start finds no marker and leaves one`() {
        val marker = CrashMarker(file, now = { Instant.parse("2026-10-28T10:00:00Z") }, pid = { 42 })

        val previous = marker.begin("3.4.2")

        assertFalse(previous.diedUnexpectedly)
        assertTrue(Files.exists(file))
        assertTrue(Files.readString(file).contains("version=3.4.2"))
    }

    @Test
    fun `a clean exit removes the marker so the next start sees no crash`() {
        CrashMarker(file).begin("3.4.2")
        CrashMarker(file).end()

        assertFalse(Files.exists(file))
        assertFalse(CrashMarker(file).begin("3.4.2").diedUnexpectedly)
    }

    @Test
    fun `a marker left behind says the last run died and when it started`() {
        CrashMarker(file, now = { Instant.parse("2026-10-28T10:00:00Z") }).begin("3.4.1")

        val previous = CrashMarker(file).begin("3.4.2")

        assertTrue(previous.diedUnexpectedly)
        assertTrue(previous.describe().contains("2026-10-28T10:00:00Z"), previous.describe())
        assertNotNull(previous.detail)
    }

    @Test
    fun `ending twice and an unwritable folder do not throw`() {
        val marker = CrashMarker(file)
        marker.end()
        marker.end()
        val blocked = directory.resolve("file-not-folder")
        Files.writeString(blocked, "x")
        CrashMarker(blocked.resolve("inside").resolve("m")).begin("3.4.2")
    }

    @Test
    fun `a marker older than the last start of Windows is the PC's end, not a crash`() {
        val started = Instant.parse("2026-10-28T10:00:00Z")
        CrashMarker(file, now = { started }, pid = { 42 }).begin("3.4.2")

        val afterRestart = CrashMarker(file, bootedAt = { started.plusSeconds(3600) }).begin("3.4.2")

        assertFalse(afterRestart.diedUnexpectedly)
        assertTrue(afterRestart.describe().contains("PC"), afterRestart.describe())
    }

    @Test
    fun `a marker written after the last start of Windows is still a crash`() {
        val started = Instant.parse("2026-10-28T10:00:00Z")
        CrashMarker(file, now = { started }, pid = { 42 }).begin("3.4.2")

        val previous = CrashMarker(file, bootedAt = { started.minusSeconds(3600) }).begin("3.4.2")

        assertTrue(previous.diedUnexpectedly)
    }

    @Test
    fun `a marker whose run is still closing as the next one begins is not a crash`() {
        val started = Instant.parse("2026-10-28T10:00:00Z")
        CrashMarker(file, now = { started }, pid = { 42 }).begin("3.4.2")

        val previous = CrashMarker(file, pid = { 43 }, startedAt = { started.minusSeconds(2) }).begin("3.4.2")

        assertFalse(previous.diedUnexpectedly)
    }

    @Test
    fun `a marker whose process id now belongs to a newer process is a crash`() {
        val started = Instant.parse("2026-10-28T10:00:00Z")
        CrashMarker(file, now = { started }, pid = { 42 }).begin("3.4.2")

        val previous = CrashMarker(file, pid = { 43 }, startedAt = { started.plusSeconds(600) }).begin("3.4.2")

        assertTrue(previous.diedUnexpectedly)
    }

    @Test
    fun `a run that closes late leaves the marker of the run that began while it closed`() {
        val first = CrashMarker(file, pid = { 42 })
        first.begin("3.4.2")
        val second = CrashMarker(file, pid = { 43 })
        second.begin("3.4.2")

        first.end()

        assertTrue(Files.exists(file), "the marker belongs to the second run now")
        assertTrue(Files.readString(file).contains("pid=43"))
        second.end()
        assertFalse(Files.exists(file))
    }

    @Test
    fun `a marker nobody can read is a crash and is still removed at the end`() {
        Files.write(file, byteArrayOf(0x5c, 0x75, 0x31, 0x32))

        assertTrue(CrashMarker(file).begin("3.4.2").diedUnexpectedly)
        Files.write(file, byteArrayOf(0x5c, 0x75, 0x31, 0x32))
        CrashMarker(file).end()
        assertFalse(Files.exists(file))
    }

    @Test
    fun `the launcher folder is where the launcher is, and nothing when the app is not installed`() {
        val launcher = directory.resolve("Programs").resolve("Boundless").resolve("Boundless.exe")
        val installed = java.util.Properties().apply { setProperty("jpackage.app-path", launcher.toString()) }

        assertEquals("Boundless", CrashFiles.launcherFolder(installed)?.fileName?.toString())
        assertEquals(null, CrashFiles.launcherFolder(java.util.Properties()))
    }

    @Test
    fun `only the five newest crash files are kept`() {
        val base = Instant.parse("2026-10-28T10:00:00Z")
        for (index in 1..8) {
            val crash = directory.resolve("hs_err_$index.log")
            Files.writeString(crash, "crash $index")
            Files.setLastModifiedTime(crash, FileTime.from(base.plusSeconds(index * 60L)))
        }
        Files.writeString(directory.resolve("error_log.jsonl"), "{}")

        val deleted = CrashFiles.prune(directory)

        assertEquals(3, deleted.size)
        assertEquals(
            listOf("hs_err_8.log", "hs_err_7.log", "hs_err_6.log", "hs_err_5.log", "hs_err_4.log"),
            CrashFiles.list(directory).map { it.fileName.toString() },
        )
        assertTrue(Files.exists(directory.resolve("error_log.jsonl")))
    }

    @Test
    fun `crash files of another folder are gathered into the logs folder`() {
        val install = Files.createDirectories(directory.resolve("install-logs"))
        val data = directory.resolve("data-logs")
        Files.writeString(install.resolve("hs_err_7.log"), "crash")

        CrashFiles.gather(install, data)

        assertEquals(listOf("hs_err_7.log"), CrashFiles.list(data).map { it.fileName.toString() })
        assertTrue(CrashFiles.list(install).isEmpty())
    }
}
