package moe.boundless.core.database

import app.cash.sqldelight.Query
import app.cash.sqldelight.driver.jdbc.ConnectionManager
import app.cash.sqldelight.driver.jdbc.JdbcDriver
import java.sql.Connection
import java.sql.DriverManager
import java.util.Properties
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A SQLDelight driver over the SQLite JDBC driver that begins every transaction with `BEGIN IMMEDIATE`. The driver SQLDelight
 * ships for the JVM begins each one with the literal statement `BEGIN TRANSACTION`, which is deferred, and no connection property
 * changes that. A deferred transaction that reads first and writes after fails with `SQLITE_BUSY_SNAPSHOT` when another connection
 * wrote in between, which is how an update check lost what it found while the reader marked a chapter. Android (a non exclusive
 * transaction) and Apple (`BEGIN IMMEDIATE`) take the write lock at the start, and so does this: the next writer waits its turn
 * for the busy timeout of the connection instead of failing.
 *
 * It keeps what the SQLDelight driver does otherwise: one connection per thread, opened when the thread first needs it and closed
 * when no transaction is open on it, and the same listeners for the queries that watch a table.
 */
internal class ImmediateSqliteDriver(
    private val url: String,
    private val properties: Properties,
) : JdbcDriver() {
    private val threadConnection = ThreadLocal<Connection>()
    private val open = CopyOnWriteArrayList<Connection>()
    private val listeners = LinkedHashMap<String, MutableSet<Query.Listener>>()

    override fun getConnection(): Connection {
        threadConnection.get()?.let { return it }
        val connection = DriverManager.getConnection(url, properties)
        open += connection
        threadConnection.set(connection)
        return connection
    }

    override fun closeConnection(connection: Connection) {
        check(connection === threadConnection.get()) { "Connections must be closed on the thread that opened them" }
        if (transaction == null) {
            open -= connection
            connection.close()
            threadConnection.remove()
        }
    }

    // A connection stays with its transaction and goes with it, as with the driver this one stands in for.
    override var transaction: ConnectionManager.Transaction?
        get() = super.transaction
        set(value) {
            val previous = super.transaction
            super.transaction = value
            if (value == null && previous != null) closeConnection(previous.connection)
        }

    override fun Connection.beginTransaction() {
        createStatement().use { it.execute("BEGIN IMMEDIATE TRANSACTION") }
    }

    override fun Connection.endTransaction() {
        createStatement().use { it.execute("END TRANSACTION") }
    }

    override fun Connection.rollbackTransaction() {
        createStatement().use { it.execute("ROLLBACK TRANSACTION") }
    }

    override fun close() {
        open.toList().forEach { runCatching { it.close() } }
        open.clear()
    }

    override fun addListener(
        vararg queryKeys: String,
        listener: Query.Listener,
    ) {
        synchronized(listeners) { queryKeys.forEach { listeners.getOrPut(it) { LinkedHashSet() }.add(listener) } }
    }

    override fun removeListener(
        vararg queryKeys: String,
        listener: Query.Listener,
    ) {
        synchronized(listeners) { queryKeys.forEach { listeners[it]?.remove(listener) } }
    }

    override fun notifyListeners(vararg queryKeys: String) {
        val toNotify = LinkedHashSet<Query.Listener>()
        synchronized(listeners) { queryKeys.forEach { key -> listeners[key]?.let(toNotify::addAll) } }
        toNotify.forEach(Query.Listener::queryResultsChanged)
    }
}
