package moe.boundless.desktop.platform

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.sql.Connection
import java.sql.DriverManager
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The first run of the Mac app over the SwiftUI app's data, in temporary folders only: never the real Application Support. */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class AppleDataMigrationTest {
    private val root: Path = Files.createTempDirectory("boundless-apple-import")
    private val source: Path = root.resolve("Application Support").also { Files.createDirectories(it) }
    private val paths = DesktopPaths(root.resolve("home").resolve("Boundless"))
    private val open = mutableListOf<Connection>()

    @AfterTest
    fun clean() {
        open.forEach { runCatching { it.close() } }
        root.deleteRecursively()
    }

    // The database of the SwiftUI app as it is while that app runs: WAL mode with the newest rows still in the log, connection open.
    private fun appleDatabase() {
        val folder = source.resolve("databases").also { Files.createDirectories(it) }
        val connection = DriverManager.getConnection("jdbc:sqlite:${folder.resolve("boundless.db")}")
        open += connection
        connection.createStatement().use {
            it.execute("PRAGMA journal_mode = WAL")
            it.execute("PRAGMA wal_autocheckpoint = 0")
            it.execute(
                "CREATE TABLE watchedFolderEntity (id TEXT NOT NULL PRIMARY KEY, kind TEXT NOT NULL, uri TEXT NOT NULL, bookmark TEXT)",
            )
            it.execute("CREATE TABLE libraryEntryEntity (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL)")
            it.execute("INSERT INTO libraryEntryEntity VALUES ('a', 'Berserk'), ('b', 'Vagabond')")
            it.execute(
                "INSERT INTO watchedFolderEntity VALUES ('f1', 'bookmark', '/Users/x/Comics', 'AAAA'), ('f2', 'path', '/Users/x/Books', NULL)",
            )
            it.execute("PRAGMA user_version = 17")
        }
    }

    private fun appleFiles() {
        source.resolve("app.preferences_pb").writeBytes(byteArrayOf(1, 2, 3))
        Files.createDirectories(source.resolve("custom_covers")).resolve("one.jpg").writeBytes(byteArrayOf(9))
        Files.createDirectories(source.resolve("downloads/src/title")).resolve("001.jpg").writeBytes(ByteArray(2000) { 5 })
        Files.createDirectories(source.resolve("local_imports/series")).resolve("cover.png").writeBytes(byteArrayOf(7))
        Files.createDirectories(source.resolve("AutoBackups")).resolve("b.bak").writeBytes(byteArrayOf(4))
        // What is not part of the copy stays where it is.
        Files.createDirectories(source.resolve("logs")).resolve("e.log").writeText("old log")
    }

    private fun Path.writeBytes(bytes: ByteArray) = Files.write(this, bytes)

    private fun fingerprint(): Map<String, String> =
        Files.walk(source).use { stream ->
            stream
                .filter { Files.isRegularFile(it) }
                .toList()
                .associate { file ->
                    source.relativize(file).toString() to
                        MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)).joinToString("") { "%02x".format(it) }
                }
        }

    private fun rows(sql: String): List<String> =
        DriverManager.getConnection("jdbc:sqlite:${paths.databaseFile}").use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery(sql).use { set ->
                    buildList { while (set.next()) add((1..set.metaData.columnCount).joinToString("|") { set.getString(it).orEmpty() }) }
                }
            }
        }

    @Test
    fun `every part is copied and the originals are not touched`() {
        appleDatabase()
        appleFiles()
        val before = fingerprint()

        val result = AppleDataMigration(source, paths).run()

        assertEquals(AppleDataMigration.PARTS, result.copied)
        assertTrue(result.failed.isEmpty())
        assertEquals(listOf("Berserk", "Vagabond"), rows("SELECT title FROM libraryEntryEntity ORDER BY id"))
        assertEquals(listOf("17"), rows("PRAGMA user_version"))
        assertEquals(listOf("ok"), rows("PRAGMA integrity_check"))
        assertEquals(listOf(1, 2, 3), Files.readAllBytes(paths.preferencesDirectory.resolve("app.preferences_pb")).map { it.toInt() })
        assertTrue(paths.preferencesDirectory.resolve("custom_covers/one.jpg").exists())
        assertEquals(2000, Files.size(paths.downloadsDirectory.resolve("src/title/001.jpg")).toInt())
        assertTrue(paths.dataDirectory.resolve("local_imports/series/cover.png").exists())
        assertTrue(paths.dataDirectory.resolve("AutoBackups/b.bak").exists())
        assertFalse(paths.dataDirectory.resolve("logs").exists())
        assertFalse(paths.dataDirectory.resolve("import-temp").exists())
        assertEquals(before, fingerprint())
    }

    @Test
    fun `a folder kept by a bookmark becomes a plain path folder`() {
        appleDatabase()

        AppleDataMigration(source, paths).run()

        assertEquals(
            listOf("f1|path|/Users/x/Comics|", "f2|path|/Users/x/Books|"),
            rows("SELECT id, kind, uri, bookmark FROM watchedFolderEntity ORDER BY id"),
        )
    }

    @Test
    fun `a finished copy is never repeated`() {
        appleDatabase()
        AppleDataMigration(source, paths).run()
        Files.delete(paths.databaseFile)

        val again = AppleDataMigration(source, paths).run()

        assertTrue(again.alreadyDone)
        assertFalse(paths.databaseFile.exists())
    }

    @Test
    fun `no earlier app means nothing is created and the run is over`() {
        val result = AppleDataMigration(source, paths).run()

        assertTrue(result.copied.isEmpty() && result.failed.isEmpty())
        assertFalse(paths.databaseFile.exists())
        assertEquals(
            AppleDataMigration.PARTS,
            paths.dataDirectory
                .resolve(AppleDataMigration.MARKER)
                .readText()
                .lines()
                .filter { it.isNotEmpty() },
        )
    }

    @Test
    fun `a library the new app already has is not overwritten`() {
        appleDatabase()
        Files.createDirectories(paths.dataDirectory)
        paths.databaseFile.writeText("the new app's own file")

        AppleDataMigration(source, paths).run()

        assertEquals("the new app's own file", paths.databaseFile.readText())
    }

    @Test
    fun `a part that fails is tried again at the next start and the others stay`() {
        appleDatabase()
        appleFiles()
        var failing = true
        val copier: (Path, Path) -> Unit = { from, to ->
            if (failing &&
                from.fileName.toString() == "downloads"
            ) {
                throw java.io.IOException("disk full")
            } else {
                AppleDataMigration.copyTreeByFile(from, to)
            }
        }

        val first = AppleDataMigration(source, paths, copier).run()

        assertEquals(listOf("downloads"), first.failed)
        assertFalse(paths.downloadsDirectory.resolve("src").exists())
        assertTrue(paths.databaseFile.exists())

        failing = false
        val second = AppleDataMigration(source, paths, copier).run()

        assertEquals(listOf("downloads"), second.copied)
        assertTrue(paths.downloadsDirectory.resolve("src/title/001.jpg").exists())
    }

    @Test
    fun `the copy runs only on a Mac and never over a named data folder`() {
        val home = root.resolve("home")
        assertNull(AppleDataMigration.runOnMac(HostOs.Windows, emptyMap(), home, paths))
        assertNull(AppleDataMigration.runOnMac(HostOs.Linux, emptyMap(), home, paths))
        assertNull(AppleDataMigration.runOnMac(HostOs.MacOs, mapOf("BOUNDLESS_DATA_DIR" to "/tmp/x"), home, paths))
        assertEquals(home.resolve("Library/Application Support"), AppleDataMigration.sourceFor(home))
    }

    @Test
    fun `the Mac data folder is Boundless and the Linux one still says desktop`() {
        val home = Path.of("/Users/x")

        assertEquals(
            home.resolve("Library/Application Support/Boundless"),
            DesktopPaths.resolve(HostOs.MacOs, emptyMap(), home).dataDirectory,
        )
        assertEquals(home.resolve(".local/share/Boundless Desktop"), DesktopPaths.resolve(HostOs.Linux, emptyMap(), home).dataDirectory)
        assertEquals(Path.of("/data"), DesktopPaths.resolve(HostOs.MacOs, mapOf("BOUNDLESS_DATA_DIR" to "/data"), home).dataDirectory)
    }
}
