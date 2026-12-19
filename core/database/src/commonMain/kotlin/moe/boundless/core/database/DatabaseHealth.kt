package moe.boundless.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver

/**
 * The database file was written by a newer build of the app: [found] is the version the file carries and [known] the newest this
 * build reads. Such a file has tables and columns this build does not know, so nothing may open it for writing.
 */
public class DatabaseNewerException(
    public val found: Long,
    public val known: Long,
) : IllegalStateException("Database version $found newer than config version $known")

/** Whether this build can use the database file. */
public sealed interface DatabaseState {
    public data object Usable : DatabaseState

    /** The file belongs to a newer build: the app says so and offers its update, where every screen failed before. */
    public data class Newer(
        val found: Long,
        val known: Long,
    ) : DatabaseState
}

/**
 * Finds out once, by opening the database, whether this build can use it. An older build over a newer file (a release installed over
 * a beta, an older copy of the desktop app started by mistake) used to open nothing: every screen failed with "Database version 18
 * newer than config version 17" and the error log filled. The platforms ask this at launch, before anything else reads the database,
 * and show one screen that says what happened.
 */
public class DatabaseHealth internal constructor(
    private val driver: () -> SqlDriver,
) {
    /** Opens the database on first read, which also migrates an older file, and keeps the answer. */
    public val state: DatabaseState by lazy { check() }

    @Suppress("TooGenericExceptionCaught")
    private fun check(): DatabaseState =
        try {
            driver().executeQuery(null, "PRAGMA user_version", { QueryResult.Value(Unit) }, 0)
            DatabaseState.Usable
        } catch (failure: Throwable) {
            // Any other failure is the screens' to report, as before: only a newer file is known to be beyond every one of them.
            DatabaseVersions.newer(failure)?.let { DatabaseState.Newer(it.found, it.known) } ?: DatabaseState.Usable
        }
}

/** Reads what a driver said when it refused the file of a newer build. */
public object DatabaseVersions {
    // SQLiter on Apple and this module on the JVM, then the Android framework.
    private val refusals =
        listOf(
            Regex("""Database version (\d+) newer than config version (\d+)"""),
            Regex("""Can't downgrade database from version (\d+) to (\d+)"""),
        )

    /** The versions in [failure] or in what caused it, when a driver refused a newer file. Null for any other failure. */
    public fun newer(failure: Throwable): DatabaseNewerException? {
        var current: Throwable? = failure
        var depth = 0
        while (current != null && depth < MAX_CAUSES) {
            if (current is DatabaseNewerException) return current
            val message = current.message
            if (message != null) {
                for (refusal in refusals) {
                    val match = refusal.find(message) ?: continue
                    val found = match.groupValues[1].toLongOrNull() ?: continue
                    val known = match.groupValues[2].toLongOrNull() ?: continue
                    return DatabaseNewerException(found, known)
                }
            }
            current = current.cause
            depth += 1
        }
        return null
    }

    private const val MAX_CAUSES = 8
}
