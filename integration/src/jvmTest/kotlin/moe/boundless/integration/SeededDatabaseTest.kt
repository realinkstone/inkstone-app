package moe.boundless.integration

import app.cash.sqldelight.db.SqlDriver
import moe.boundless.core.database.createFileDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.feature.library.LibraryEvent
import org.koin.dsl.module
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `scripts/seed-library-db.sh`, the database of the deep page check on a device (design section 20, item 4): it writes the
 * schema of the app and the same ten thousand titles and half a million marks as [LibrarySeed], the maintained columns are true,
 * the app's own driver opens the file as it is, and the Library reads it. The tests need `sqlite3` on the path, as the script
 * does, and say so by passing when it is not there: a machine without it cannot run the script either.
 */
class SeededDatabaseTest {
    private val seed = LibrarySeed(titles = 10_000, sources = 10, readToEndPerBlock = 10, chaptersWhenRead = 500)

    private class Run(
        val exit: Int,
        val output: String,
    )

    private fun hasSqlite(): Boolean =
        try {
            ProcessBuilder("sqlite3", "--version").redirectErrorStream(true).start().waitFor(10, TimeUnit.SECONDS)
        } catch (_: java.io.IOException) {
            false
        }

    private fun repositoryRoot(): Path {
        var folder: Path? = Path.of(System.getProperty("user.dir")).toAbsolutePath()
        while (folder != null && !Files.exists(folder.resolve("scripts/seed-library-db.sh"))) folder = folder.parent
        return checkNotNull(folder) { "scripts/seed-library-db.sh was not found above ${System.getProperty("user.dir")}" }
    }

    private fun script(vararg arguments: String): Run {
        val process =
            ProcessBuilder(listOf("sh", repositoryRoot().resolve("scripts/seed-library-db.sh").toString()) + arguments)
                .redirectErrorStream(true)
                .start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor(120, TimeUnit.SECONDS)) { "the script did not finish: $output" }
        return Run(process.exitValue(), output.trim())
    }

    private fun withScriptDatabase(
        vararg arguments: String,
        block: (Path) -> Unit,
    ) {
        val file = Files.createTempFile("boundless-seed", ".db")
        try {
            val run = script("--out", file.toString(), *arguments)
            assertEquals(0, run.exit, run.output)
            block(file)
        } finally {
            listOf("", "-wal", "-shm", "-journal").forEach { Files.deleteIfExists(Path.of("$file$it")) }
        }
    }

    @Test
    fun `the script writes ten thousand titles and half a million marks whose counts are true`() {
        if (!hasSqlite()) return
        withScriptDatabase { file ->
            val driver = createFileDriver(file.toString())
            try {
                assertEquals(10_000L, driver.scalar("SELECT COUNT(*) FROM libraryEntryEntity"))
                assertEquals(500_000L, driver.scalar("SELECT COUNT(*) FROM readChapterEntity"))
                assertEquals(1_000L, driver.scalar("SELECT COUNT(*) FROM libraryEntryEntity WHERE readCount = knownChapterCount"))
                assertEquals(10L, driver.scalar("SELECT COUNT(DISTINCT sourceId) FROM libraryEntryEntity"))
                assertEquals(200L, driver.scalar("SELECT COUNT(*) FROM libraryEntryEntity WHERE status = 'Hiatus'"))
                assertEquals(0L, driver.inconsistentTitles())
                assertEquals(BoundlessDatabase.Schema.version, driver.scalar("PRAGMA user_version"))
            } finally {
                driver.close()
            }
        }
    }

    @Test
    fun `the script and the Kotlin seeder write the same rows`() {
        if (!hasSqlite()) return
        withScriptDatabase { file ->
            val scripted = createFileDriver(file.toString())
            try {
                flowTest { graph ->
                    graph.sql.seedLibrary(seed)
                    val entries = "SELECT * FROM libraryEntryEntity ORDER BY sourceId, mangaId"
                    val columns = 24
                    assertEquals(scripted.rows(entries, columns), graph.sql.rows(entries, columns))
                    val marks =
                        "SELECT sourceId, mangaId, COUNT(*), MIN(chapterId), MAX(chapterId), SUM(readAtEpochMillis) " +
                            "FROM readChapterEntity GROUP BY sourceId, mangaId ORDER BY sourceId, mangaId"
                    assertEquals(scripted.rows(marks, 6), graph.sql.rows(marks, 6))
                    assertEquals(
                        scripted.scalar("SELECT COUNT(*) FROM readChapterEntity"),
                        graph.sql.scalar("SELECT COUNT(*) FROM readChapterEntity"),
                    )
                }
            } finally {
                scripted.close()
            }
        }
    }

    @Test
    fun `the script takes the size from its options`() {
        if (!hasSqlite()) return
        withScriptDatabase("--titles", "300", "--sources", "3", "--read-per-hundred", "5", "--chapters", "40") { file ->
            val driver = createFileDriver(file.toString())
            try {
                assertEquals(300L, driver.scalar("SELECT COUNT(*) FROM libraryEntryEntity"))
                assertEquals(3L, driver.scalar("SELECT COUNT(DISTINCT sourceId) FROM libraryEntryEntity"))
                assertEquals(15L, driver.scalar("SELECT COUNT(*) FROM libraryEntryEntity WHERE readCount = 40"))
                assertEquals(600L, driver.scalar("SELECT COUNT(*) FROM readChapterEntity"))
                assertEquals(0L, driver.inconsistentTitles())
            } finally {
                driver.close()
            }
        }
    }

    @Test
    fun `the script refuses an option it does not know and a count that is not a number`() {
        if (!hasSqlite()) return
        assertEquals(2, script("--nothing").exit)
        assertEquals(2, script("--titles", "many").exit)
        assertEquals(2, script("--titles").exit)
        assertEquals(2, script("--titles", "0").exit)
        val help = script("--help")
        assertEquals(0, help.exit)
        assertTrue(help.output.startsWith("Usage: scripts/seed-library-db.sh"), help.output)
    }

    @Test
    fun `the Library reads the database of the script as it stands`() {
        if (!hasSqlite()) return
        withScriptDatabase { file ->
            val driver = createFileDriver(file.toString())
            try {
                flowTest(extra = module { single<SqlDriver> { driver } }) { graph ->
                    val library = graph.libraryScreen()
                    val first = library.await("the first page") { it.cards.size == 60 }
                    assertEquals(10_000, first.totalTitles)
                    assertEquals(10, first.sourcePills.size)

                    library.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.Completed))
                    library.await("the thousand titles read to the end") {
                        it.narrowing.progress == LibraryProgressFilter.Completed && it.cards.size == 60
                    }
                    assertEquals(1_000, library.loadEverything(1_000).cards.size)
                }
            } finally {
                driver.close()
            }
        }
    }
}
