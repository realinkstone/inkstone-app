package moe.boundless.core.diagnostics

import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

private class Kept : ErrorLog {
    class Entry(
        val message: String,
        val level: LogLevel,
    )

    val entries = ArrayList<Entry>()

    override fun record(
        message: String,
        level: LogLevel,
        source: String?,
    ) {
        entries += Entry(message, level)
    }
}

class CrashWatchTest {
    private val fileSystem = FileSystem.SYSTEM
    private val dir: Path = Files.createTempDirectory("boundless-crash-watch").toString().toPath()
    private var now = 1_800_000_000_000L
    private val clock =
        object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(now)
        }
    private val log = Kept()
    private val trail = FileBreadcrumbs(fileSystem, dir / "trail.log", clock)

    private fun watch() = CrashWatch(fileSystem, dir / "session.txt", clock, log, trail)

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(dir)
    }

    @Test
    fun `the first launch has no previous run and says nothing`() {
        val watch = watch()
        val previous = watch.begin()

        watch.report(previous)

        assertNull(previous)
        assertTrue(log.entries.isEmpty())
    }

    @Test
    fun `a run that ended in front with no goodbye is reported with what it was doing`() {
        val first = watch()
        first.report(first.begin())
        now += 1_000
        trail.note("open chapter Book (pdf, 412 MB)")
        now += 500
        trail.note("pdf page count book.pdf")
        now += 500

        val second = watch()
        second.report(second.begin())

        val entry = log.entries.single()
        assertEquals(LogLevel.Error, entry.level)
        assertTrue(entry.message.contains("ended while it was open"))
        assertTrue(entry.message.contains("open chapter Book (pdf, 412 MB)"))
        assertTrue(entry.message.contains("pdf page count book.pdf"))
    }

    @Test
    fun `a run that was in the background or finished is not a crash`() {
        val first = watch()
        first.begin()
        first.background()
        val second = watch()
        second.report(second.begin())
        second.exit()
        val third = watch()
        third.report(third.begin())

        assertTrue(log.entries.isEmpty())
    }

    @Test
    fun `what the system said is in the entry, and a quiet kill in the background is only a warning`() {
        val first = watch()
        first.begin()
        first.background()

        val second = watch()
        second.report(second.begin(), OsExit("killed for low memory, 812 MB in use", severe = false))
        assertEquals(LogLevel.Warning, log.entries.single().level)
        assertTrue(
            log.entries
                .single()
                .message
                .contains("killed for low memory, 812 MB in use"),
        )
        assertTrue(
            log.entries
                .single()
                .message
                .contains("in the background"),
        )
    }

    @Test
    fun `the trail keeps only the newest steps and survives a restart`() {
        repeat(1500) {
            now += 1
            trail.note("step $it " + "x".repeat(60))
        }

        val reread = FileBreadcrumbs(fileSystem, dir / "trail.log", clock).since(0, limit = 5)

        assertEquals(5, reread.size)
        assertTrue(reread.last().text.startsWith("step 1499"))
    }
}
