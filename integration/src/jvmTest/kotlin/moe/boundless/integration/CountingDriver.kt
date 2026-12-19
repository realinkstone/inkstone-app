package moe.boundless.integration

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Wraps the database driver and remembers every query while [recording] is on, so a flow can say how many statements a
 * screen really sent, and which tables they read. Off, it costs a flag read, which keeps the scale tests honest.
 */
internal class CountingDriver(
    private val delegate: SqlDriver,
) : SqlDriver by delegate {
    @Volatile
    var recording: Boolean = false

    private val sent = CopyOnWriteArrayList<String>()

    /** The text of every query run while recording, in order. */
    val statements: List<String> get() = sent.toList()

    /** Forgets what was recorded. */
    fun forget() = sent.clear()

    /** The recorded queries that read [table]. */
    fun statementsOn(table: String): List<String> = sent.filter { it.contains(table) }

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> {
        if (recording) sent += sql
        return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
    }
}
