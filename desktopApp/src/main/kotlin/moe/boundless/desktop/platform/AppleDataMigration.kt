package moe.boundless.desktop.platform

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.sql.DriverManager
import java.sql.SQLException
import java.util.concurrent.TimeUnit
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile

/**
 * The first run of the Compose Mac app over the data of the SwiftUI Mac app, which had the same bundle id. The SwiftUI app keeps its
 * files at the root of `Application Support` (the SQLiter and DataStore defaults); this copies them into the data folder of the
 * desktop app and never changes, moves or deletes a source file, so going back to the older app stays possible.
 *
 * Each part is copied on its own and written to the marker when it is whole, so a run that was cut short continues where it stopped
 * and a finished run is never repeated. A part whose source is missing is done. A part whose target already holds data is left alone:
 * nothing of the new app is ever overwritten.
 *
 * The account is not carried over: the SwiftUI app holds it in the Keychain, the desktop app in its own secret store, so the
 * Account page asks to sign in again.
 */
internal class AppleDataMigration(
    /** The `Application Support` folder the SwiftUI app wrote to. */
    private val source: Path,
    private val paths: DesktopPaths,
    private val copyTree: (Path, Path) -> Unit = ::cloneOrCopyTree,
    private val report: (String) -> Unit = {},
) {
    /** The parts that were copied and the ones that failed (and are tried again at the next start). */
    data class Result(
        val copied: List<String>,
        val failed: List<String>,
        val alreadyDone: Boolean,
    )

    private val marker: Path = paths.dataDirectory.resolve(MARKER)

    /** Runs what is left of the copy. Never throws: a part that fails is reported and tried again at the next start. */
    fun run(): Result {
        val done = doneParts()
        if (done.containsAll(PARTS)) return Result(emptyList(), emptyList(), alreadyDone = true)
        val copied = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for (part in PARTS) {
            if (part in done) continue
            try {
                if (copy(part)) copied += part
                markDone(part)
            } catch (e: IOException) {
                report("The $part of the earlier Mac app could not be copied: ${e.message}")
                failed += part
            } catch (e: SQLException) {
                report("The $part of the earlier Mac app could not be copied: ${e.message}")
                failed += part
            }
        }
        deleteTree(paths.dataDirectory.resolve(WORK))
        return Result(copied, failed, alreadyDone = false)
    }

    private fun doneParts(): Set<String> =
        runCatching {
            if (marker.isRegularFile()) {
                Files
                    .readAllLines(
                        marker,
                    ).map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .toSet()
            } else {
                null
            }
        }.getOrNull()
            .orEmpty()

    private fun markDone(part: String) {
        Files.createDirectories(marker.parent)
        Files.writeString(marker, part + "\n", java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND)
    }

    /** Copies one part. True when something was copied, false when there was nothing to copy or the target already had data. */
    private fun copy(part: String): Boolean =
        when (part) {
            PART_DATABASE -> copyDatabase()
            PART_PREFERENCES -> copyPreferences()
            else -> copyFolder(source.resolve(part), paths.dataDirectory.resolve(part))
        }

    // The database is the one file that may be in use by the older app, so a private snapshot of it (the file and its write-ahead log)
    // is opened by SQLite, which replays the log, and VACUUM INTO writes one consistent file from it. The snapshot is taken again if
    // the sources changed while they were copied.
    private fun copyDatabase(): Boolean {
        val original = source.resolve(DATABASES).resolve(DATABASE_FILE)
        val target = paths.databaseFile
        if (!original.isRegularFile() || target.exists()) return false
        val work = paths.dataDirectory.resolve(WORK)
        deleteTree(work)
        Files.createDirectories(work)
        val snapshot = work.resolve(DATABASE_FILE)
        val wal = original.resolveSibling("$DATABASE_FILE-wal")
        for (attempt in 1..SNAPSHOT_TRIES) {
            val before = stamp(original, wal)
            Files.copy(original, snapshot, StandardCopyOption.REPLACE_EXISTING)
            if (wal.isRegularFile()) Files.copy(wal, work.resolve("$DATABASE_FILE-wal"), StandardCopyOption.REPLACE_EXISTING)
            if (stamp(original, wal) == before) break
            if (attempt < SNAPSHOT_TRIES) Thread.sleep(SNAPSHOT_PAUSE_MILLIS)
        }
        val building = target.resolveSibling("${target.fileName}.importing")
        Files.deleteIfExists(building)
        DriverManager.getConnection("jdbc:sqlite:$snapshot").use { connection ->
            connection.createStatement().use { it.execute("VACUUM INTO '${building.toString().replace("'", "''")}'") }
        }
        DriverManager.getConnection("jdbc:sqlite:$building").use { connection ->
            connection.createStatement().use { statement ->
                // A folder the SwiftUI app held by a security bookmark is a plain path here, which the folder scan opens as it is.
                val hasFolders =
                    statement
                        .executeQuery(
                            "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'watchedFolderEntity'",
                        ).use { it.next() }
                if (hasFolders) {
                    statement.executeUpdate(
                        "UPDATE watchedFolderEntity SET kind = 'path', bookmark = NULL WHERE kind = 'bookmark'",
                    )
                }
                val verdict = statement.executeQuery("PRAGMA quick_check").use { if (it.next()) it.getString(1) else null }
                if (verdict != "ok") throw IOException("the copy of the database is not sound: $verdict")
            }
        }
        Files.move(building, target, StandardCopyOption.ATOMIC_MOVE)
        return true
    }

    private fun copyPreferences(): Boolean {
        val file = source.resolve(PREFERENCES_FILE)
        val folder = paths.preferencesDirectory
        Files.createDirectories(folder)
        var copied = false
        if (file.isRegularFile() && !folder.resolve(PREFERENCES_FILE).exists()) {
            val building = folder.resolve("$PREFERENCES_FILE.importing")
            Files.copy(file, building, StandardCopyOption.REPLACE_EXISTING)
            Files.move(building, folder.resolve(PREFERENCES_FILE), StandardCopyOption.ATOMIC_MOVE)
            copied = true
        }
        return copyFolder(source.resolve(COVERS), folder.resolve(COVERS)) || copied
    }

    // A folder is copied beside its target under another name and renamed when whole, so a target that exists is a complete one.
    private fun copyFolder(
        from: Path,
        to: Path,
    ): Boolean {
        if (!from.isDirectory()) return false
        if (to.isDirectory() && hasEntries(to)) return false
        val building = to.resolveSibling("${to.fileName}.importing")
        deleteTree(building)
        Files.createDirectories(to.parent)
        copyTree(from, building)
        if (to.exists()) Files.delete(to)
        Files.move(building, to, StandardCopyOption.ATOMIC_MOVE)
        return true
    }

    private fun hasEntries(folder: Path): Boolean = Files.list(folder).use { it.findAny().isPresent }

    // The size and time of the database and of its log: equal before and after a copy means no write happened in between.
    private fun stamp(
        file: Path,
        wal: Path,
    ): List<Long> =
        listOf(
            file,
            wal,
        ).flatMap { if (it.isRegularFile()) listOf(Files.size(it), Files.getLastModifiedTime(it).toMillis()) else listOf(-1L) }

    companion object {
        const val MARKER = "apple-import.txt"
        const val PART_DATABASE = "database"
        const val PART_PREFERENCES = "preferences"

        /** The parts, in the order they are copied: what the app cannot start well without first. */
        val PARTS: List<String> = listOf(PART_DATABASE, PART_PREFERENCES, "local_imports", "downloads", "AutoBackups")

        private const val WORK = "import-temp"
        private const val DATABASES = "databases"
        private const val DATABASE_FILE = "boundless.db"
        private const val PREFERENCES_FILE = "app.preferences_pb"
        private const val COVERS = "custom_covers"
        private const val SNAPSHOT_TRIES = 3
        private const val SNAPSHOT_PAUSE_MILLIS = 500L
        private const val CLONE_MINUTES = 30L

        /** Where the SwiftUI app kept its data on [home]. */
        fun sourceFor(home: Path): Path = home.resolve("Library").resolve("Application Support")

        /**
         * Runs the copy for a Mac start over the folders of [paths]. Nothing happens on another system, or when `BOUNDLESS_DATA_DIR`
         * names the data folder (a side by side or test run, which must never read the real one).
         */
        fun runOnMac(
            os: HostOs,
            env: Map<String, String>,
            home: Path,
            paths: DesktopPaths,
            report: (String) -> Unit = {},
        ): Result? {
            // Inkstone never had a SwiftUI app: copying Application Support would import the Boundless Reader library.
            return null
        }

        /** `cp -c` clones a folder on APFS (no second copy on the disk, and instant); anything else is copied file by file. */
        fun cloneOrCopyTree(
            from: Path,
            to: Path,
        ) {
            val cloned =
                runCatching {
                    val process = ProcessBuilder("/bin/cp", "-cR", from.toString(), to.toString()).redirectErrorStream(true).start()
                    process.inputStream.readAllBytes()
                    process.waitFor(CLONE_MINUTES, TimeUnit.MINUTES) && process.exitValue() == 0
                }.getOrDefault(false)
            if (cloned) return
            deleteTree(to)
            copyTreeByFile(from, to)
        }

        fun copyTreeByFile(
            from: Path,
            to: Path,
        ) {
            Files.walk(from).use { stream ->
                for (entry in stream) {
                    val target = to.resolve(from.relativize(entry).toString())
                    if (Files.isDirectory(
                            entry,
                        )
                    ) {
                        Files.createDirectories(target)
                    } else {
                        Files.copy(entry, target, StandardCopyOption.COPY_ATTRIBUTES)
                    }
                }
            }
        }

        private fun deleteTree(folder: Path) {
            if (!Files.exists(folder)) return
            Files.walk(folder).use { stream -> stream.sorted(Comparator.reverseOrder()).forEach { runCatching { Files.delete(it) } } }
        }
    }
}
