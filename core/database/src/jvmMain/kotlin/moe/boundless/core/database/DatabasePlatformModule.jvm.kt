package moe.boundless.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import org.koin.core.module.Module
import org.koin.dsl.module
import java.util.Properties

public actual val databasePlatformModule: Module =
    module {
        single<SqlDriver> { createInMemoryDriver() }
    }

/** A fresh in-memory database with the real schema, for JVM tests and tools. */
public fun createInMemoryDriver(): SqlDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { BoundlessDatabase.Schema.create(it) }

/**
 * The database file at [path] with the real schema, under the settings of a device (WAL, `synchronous=NORMAL`, foreign keys
 * on), for JVM tests and tools and for the Windows app. A new file gets the schema, an older one is migrated and a current one is
 * opened as it is. Transactions begin immediately, as on Android and Apple (see [ImmediateSqliteDriver]).
 *
 * A file from a newer build is refused with [DatabaseNewerException] and left exactly as it is. It used to be opened and stamped
 * with this build's older version, so the newer build then ran its migrations a second time over tables that already had them.
 *
 * The settings are connection properties and not statements: the JDBC driver opens a connection when a thread needs one, and
 * a `PRAGMA` run through `execute` only reaches the connection that ran it.
 */
public fun createFileDriver(path: String): SqlDriver = openFileDriver(path, BoundlessDatabase.Schema)

/** [createFileDriver] over any [schema], so what happens to a new, an older, a current and a newer file is tested without the real one. */
internal fun openFileDriver(
    path: String,
    schema: SqlSchema<QueryResult.Value<Unit>>,
): SqlDriver {
    val driver = ImmediateSqliteDriver("jdbc:sqlite:$path", connectionProperties())
    val stored = driver.userVersion()
    if (stored > schema.version) {
        driver.close()
        throw DatabaseNewerException(found = stored, known = schema.version)
    }
    if (stored == 0L) {
        schema.create(driver)
    } else if (stored < schema.version) {
        schema.migrate(driver, stored, schema.version)
    }
    if (stored != schema.version) driver.run("PRAGMA user_version = ${schema.version}")
    return driver
}

/** The three settings in the names the SQLite JDBC driver reads from its connection properties. */
internal fun connectionProperties(): Properties =
    Properties().apply {
        setProperty("journal_mode", DatabaseConfig.JOURNAL_MODE)
        setProperty("synchronous", DatabaseConfig.SYNCHRONOUS)
        setProperty("foreign_keys", DatabaseConfig.FOREIGN_KEYS.toString())
    }

private fun SqlDriver.userVersion(): Long =
    executeQuery(
        identifier = null,
        sql = "PRAGMA user_version",
        mapper = { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L) },
        parameters = 0,
    ).value

private fun SqlDriver.run(sql: String) {
    execute(null, sql, 0, null)
}
