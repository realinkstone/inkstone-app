package moe.boundless.data.sources.images

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.database.sql.BoundlessDatabase

/**
 * The `User-Agent` a source declared for the pictures of one image host, kept for the pictures of that source and host that are
 * asked for with none (ADR 0011, rule 5). A title saved before its source declared an agent, and every History row (which keeps
 * no headers at all), would otherwise go out with the device web view's agent, and a host that turns a browser agent away, as
 * MangaDex's covers do, answers a redirect to its security check instead of the picture.
 *
 * Only the agent is kept. It is learned from what a source returns, it holds no credential, and a host a source may not reach is
 * never learned or served (the resolver asks first). Nothing here throws but cancellation.
 */
internal interface ImageAgentMemory {
    /** The agent to send to [origin] for a picture of [sourceId], or null when none was learned. */
    suspend fun agentFor(
        sourceId: String,
        origin: String,
    ): String?

    /** Learns that [sourceId] declares [userAgent] for [origin], or, with null, that it declares none there any more. */
    suspend fun learn(
        sourceId: String,
        origin: String,
        userAgent: String?,
    )

    /** Drops everything learned for [sourceId], when the source is removed. */
    suspend fun forget(sourceId: String)

    /** The memory of a graph with no database: nothing is learned, so every picture keeps the order it had. */
    companion object None : ImageAgentMemory {
        override suspend fun agentFor(
            sourceId: String,
            origin: String,
        ): String? = null

        override suspend fun learn(
            sourceId: String,
            origin: String,
            userAgent: String?,
        ) = Unit

        override suspend fun forget(sourceId: String) = Unit
    }
}

/**
 * [ImageAgentMemory] over SQLite. The rows are read once into memory, because a grid asks for dozens of pictures at once, and
 * a write happens only when what is learned differs from what is known, so a page of results that all declare the same agent
 * costs no write. A refused read or write is logged as a warning and the memory goes on working in memory for this run.
 */
internal class SqlImageAgentMemory(
    database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
) : ImageAgentMemory {
    private val queries = database.sourceImageAgentEntityQueries
    private val lock = Mutex()
    private var known: MutableMap<Pair<String, String>, String>? = null

    override suspend fun agentFor(
        sourceId: String,
        origin: String,
    ): String? = lock.withLock { loaded()[sourceId to origin] }

    override suspend fun learn(
        sourceId: String,
        origin: String,
        userAgent: String?,
    ) {
        val agent = userAgent?.trim()?.takeIf { it.isNotEmpty() }
        lock.withLock {
            val rows = loaded()
            val key = sourceId to origin
            if (rows[key] == agent) return
            if (agent == null) rows.remove(key) else rows[key] = agent
            write("save the image agent of $sourceId") {
                if (agent == null) queries.deleteOne(sourceId, origin) else queries.upsert(sourceId, origin, agent)
            }
        }
    }

    override suspend fun forget(sourceId: String) {
        lock.withLock {
            val rows = loaded()
            if (rows.keys.none { it.first == sourceId }) return
            rows.keys.removeAll { it.first == sourceId }
            write("forget the image agents of $sourceId") { queries.deleteForSource(sourceId) }
        }
    }

    // Called under the lock.
    private suspend fun loaded(): MutableMap<Pair<String, String>, String> {
        known?.let { return it }
        val rows = mutableMapOf<Pair<String, String>, String>()
        try {
            withContext(dispatchers.io) { queries.selectAll().executeAsList() }.forEach { rows[it.sourceId to it.origin] = it.userAgent }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            errorLog.record("The image agents could not be read: ${failure.message.orEmpty()}", LogLevel.Warning)
        }
        known = rows
        return rows
    }

    private suspend fun write(
        what: String,
        action: () -> Unit,
    ) {
        try {
            withContext(dispatchers.io) { action() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            errorLog.record("Could not $what: ${failure.message.orEmpty()}", LogLevel.Warning)
        }
    }
}
