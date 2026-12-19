package moe.boundless.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import kotlin.coroutines.cancellation.CancellationException

/**
 * The three SQLite settings every connection of the app runs under (ADR 0003 and 0008), as data the platform drivers apply:
 * write ahead logging, `synchronous=NORMAL` and foreign keys. Each platform has its own way to set them (connection
 * properties on the JVM, an open callback on Android, the driver configuration on Apple), but all of them read from here, so
 * the three can never drift apart. Nothing in the library code relies on foreign keys or on WAL: the schema declares its keys
 * and every writer deletes children first.
 */
internal object DatabaseConfig {
    const val JOURNAL_MODE: String = "WAL"
    const val SYNCHRONOUS: String = "NORMAL"
    const val FOREIGN_KEYS: Boolean = true

    /** The one statement Android runs itself: it has typed calls for the other two, and `PRAGMA journal_mode` returns a row. */
    const val SYNCHRONOUS_STATEMENT: String = "PRAGMA synchronous=$SYNCHRONOUS"

    /** What SQLite reports once the three settings are on: `PRAGMA synchronous` reads 1 for NORMAL, `foreign_keys` 1 for ON. */
    val expected: DatabaseSettings = DatabaseSettings(journalMode = "wal", synchronous = 1L, foreignKeys = 1L)

    /** One statement per setting, in this order, for a connection whose driver has no typed way to set them. */
    fun statements(): List<String> =
        listOf(
            "PRAGMA journal_mode=$JOURNAL_MODE",
            SYNCHRONOUS_STATEMENT,
            "PRAGMA foreign_keys=${if (FOREIGN_KEYS) "ON" else "OFF"}",
        )
}

/** The three values read back from an open database: what a device log shows and what the platform tests compare. */
internal data class DatabaseSettings(
    val journalMode: String,
    val synchronous: Long,
    val foreignKeys: Long,
) {
    /** True when all three are what [DatabaseConfig] asks for. */
    val isAsConfigured: Boolean get() = this == DatabaseConfig.expected

    /** The line a debug build logs, e.g. `journal_mode=wal synchronous=1 foreign_keys=1`. */
    fun describe(): String = "journal_mode=$journalMode synchronous=$synchronous foreign_keys=$foreignKeys"
}

/**
 * Reads the three settings through [query], which returns the first column of the first row of a statement as text, or null
 * when there is none. A value that is missing or not a number reads as unset (-1), so a log line never hides a failed read.
 */
internal fun readDatabaseSettings(query: (String) -> String?): DatabaseSettings =
    DatabaseSettings(
        journalMode = query("PRAGMA journal_mode")?.lowercase().orEmpty(),
        synchronous = query("PRAGMA synchronous")?.toLongOrNull() ?: UNSET,
        foreignKeys = query("PRAGMA foreign_keys")?.toLongOrNull() ?: UNSET,
    )

/** The three settings of the database behind this driver, from the connection a plain query would use. */
internal fun SqlDriver.readSettings(): DatabaseSettings =
    readDatabaseSettings { sql ->
        executeQuery(
            identifier = null,
            sql = sql,
            mapper = { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getString(0) else null) },
            parameters = 0,
        ).value
    }

/**
 * Runs one settings step. A step that throws is reported through [report] and skipped, because a database that cannot turn
 * WAL or foreign keys on must still open: nothing relies on them. Cancellation is never swallowed.
 */
internal inline fun applySetting(
    name: String,
    report: (String) -> Unit,
    step: () -> Unit,
) {
    try {
        step()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        report("Could not set $name: ${failure.message ?: failure::class.simpleName}")
    }
}

private const val UNSET: Long = -1L
