package moe.boundless.data.servers.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.ServerSourceIds
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.RemoteMark
import moe.boundless.data.servers.ServerConfig
import moe.boundless.data.servers.ServerRepository
import moe.boundless.data.servers.komga.BooksSeen
import moe.boundless.data.servers.komga.KomgaBook
import moe.boundless.data.sources.runtime.SourceProgressSink
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** One thing the server has not heard yet. */
@Serializable
internal data class PendingProgress(
    val serverId: String,
    val bookId: String,
    val kind: Kind,
    val page: Int? = null,
    val atEpochMillis: Long,
    val attempts: Int = 0,
) {
    @Serializable
    enum class Kind { Complete, Unread, Page }

    val key: String get() = "$serverId/$bookId"
}

/** A book or chapter a server says is finished, with when, when it says. */
internal data class FinishedBook(
    val id: String,
    val atEpochMillis: Long?,
)

/** Called with the finished books of a series each time they are read, so the reading progress a server holds can be brought in. */
internal fun interface FinishedSeen {
    suspend fun finished(
        seriesId: String,
        books: List<FinishedBook>,
    )
}

/** What waits for a server, kept on the device so an app closed before it was sent still sends it. */
internal interface PendingProgressStore {
    suspend fun load(): List<PendingProgress>

    suspend fun save(list: List<PendingProgress>)
}

internal class DataStorePendingProgress(
    private val store: DataStore<Preferences>,
) : PendingProgressStore {
    override suspend fun load(): List<PendingProgress> =
        try {
            store.data
                .first()[KEY]
                ?.let { json.decodeFromString<List<PendingProgress>>(it) }
                .orEmpty()
        } catch (_: kotlinx.serialization.SerializationException) {
            emptyList()
        }

    override suspend fun save(list: List<PendingProgress>) {
        store.edit { it[KEY] = json.encodeToString(kotlinx.serialization.builtins.ListSerializer(PendingProgress.serializer()), list) }
    }

    private companion object {
        val KEY = stringPreferencesKey("server_sync_pending_v1")
        val json = Json { ignoreUnknownKeys = true }
    }
}

/** How one write to a server ended. */
internal sealed interface PushResult {
    data object Done : PushResult

    /** The server has no such book any more: the entry is dropped. */
    data object Gone : PushResult

    /** The login was refused: the entry waits for the next visit. */
    data object Refused : PushResult

    /** Offline or a server error: try again later. */
    data object Retry : PushResult
}

/** Sends one write to the server of [config]. Behind a seam so the queue is tested without a network. */
internal fun interface ProgressPusher {
    suspend fun push(
        config: ServerConfig,
        entry: PendingProgress,
    ): PushResult
}

/**
 * Two way reading progress with the reader's servers. A chapter marked read or unread, and the page the reader is on, are queued on
 * the device, sent a few seconds later and retried with a growing wait. The progress a server holds is brought when a series is opened.
 * A mark still waiting to be sent beats a pulled one; otherwise the server's finished chapters are applied as the other device's marks,
 * which the read marks keep only when they are newer. Nothing here talks to anyone but the reader's own servers.
 */
@OptIn(FlowPreview::class)
internal class ServerSyncCoordinator(
    private val servers: ServerRepository,
    private val readMarks: ReadMarks,
    private val pending: PendingProgressStore,
    private val pusher: ProgressPusher,
    private val errorLog: ErrorLog,
    private val clock: Clock,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob()),
    private val quiet: Duration = QUIET,
    private val pagePush: Duration = PAGE_EVERY,
) : SourceProgressSink,
    BooksSeen {
    private val lock = Mutex()
    private val queue = LinkedHashMap<String, PendingProgress>()
    private val lastPage = HashMap<String, Long>()
    private val wake = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            lock.withLock { pending.load().forEach { queue[it.key] = it } }
            if (queue.isNotEmpty()) wake.tryEmit(Unit)
        }
        scope.launch {
            readMarks.changes.collect { change ->
                val serverId = ServerSourceIds.configIdOf(change.series.sourceId) ?: return@collect
                val kind = if (change.read) PendingProgress.Kind.Complete else PendingProgress.Kind.Unread
                lock.withLock {
                    for (chapter in change.chapterIds) {
                        val entry = PendingProgress(serverId, chapter, kind, atEpochMillis = change.atEpochMillis)
                        queue[entry.key] = entry
                    }
                    save()
                }
                wake.tryEmit(Unit)
            }
        }
        scope.launch { wake.debounce(quiet).collect { flush() } }
    }

    override suspend fun progress(
        chapter: ChapterRef,
        fraction: Double,
        page: Int?,
        pageCount: Int?,
    ) {
        val serverId = ServerSourceIds.configIdOf(chapter.series.sourceId) ?: return
        val config = servers.get(serverId) ?: return
        if (!config.syncProgress || page == null || pageCount == null || pageCount <= 0) return
        val now = clock.now().toEpochMilliseconds()
        val key = "$serverId/${chapter.chapterId}"
        lock.withLock {
            // A finished or unread mark waiting is newer than a position.
            val waiting = queue[key]
            if (waiting != null && waiting.kind != PendingProgress.Kind.Page) return
            val last = lastPage[key]
            if (last != null && now - last < pagePush.inWholeMilliseconds) return
            lastPage[key] = now
            queue[key] = PendingProgress(serverId, chapter.chapterId, PendingProgress.Kind.Page, page.coerceIn(1, pageCount), now)
            save()
        }
        wake.tryEmit(Unit)
    }

    /** Sends what waits now. The test calls it directly; the app lets the debounce call it. */
    suspend fun flush() {
        val batch = lock.withLock { queue.values.toList() }
        var retry = false
        for (entry in batch) {
            val config = servers.get(entry.serverId)
            if (config == null || !config.syncProgress) {
                drop(entry)
                continue
            }
            when (pusher.push(config, entry)) {
                PushResult.Done, PushResult.Gone -> {
                    drop(entry)
                }

                PushResult.Refused -> {
                    errorLog.record("Your server refused the login while sending reading progress.", LogLevel.Warning)
                }

                PushResult.Retry -> {
                    retry = true
                    lock.withLock {
                        queue[entry.key]?.takeIf { it.atEpochMillis == entry.atEpochMillis }?.let {
                            queue[entry.key] =
                                it.copy(attempts = it.attempts + 1)
                        }
                        save()
                    }
                }
            }
        }
        if (retry) {
            val attempts = lock.withLock { queue.values.maxOfOrNull { it.attempts } ?: 1 }
            scope.launch {
                delay(backoff(attempts))
                wake.tryEmit(Unit)
            }
        }
    }

    // A mark made while this one was on its way stays for the next send.
    private suspend fun drop(entry: PendingProgress) {
        lock.withLock {
            if (queue[entry.key]?.atEpochMillis == entry.atEpochMillis) queue.remove(entry.key)
            save()
        }
    }

    private suspend fun save() {
        pending.save(queue.values.toList())
    }

    /** How many entries wait. */
    suspend fun waiting(): Int = lock.withLock { queue.size }

    /** A series was read: [pull] brings its finished books, so there is nothing more to do here. */
    override suspend fun seen(
        seriesId: String,
        books: List<KomgaBook>,
    ) = Unit

    /** Brings the finished books of [books] for server [config]. */
    suspend fun pull(
        config: ServerConfig,
        seriesId: String,
        books: List<KomgaBook>,
    ) = pullFinished(
        config,
        seriesId,
        books.filter { it.readProgress?.completed == true }.map { FinishedBook(it.id, readTime(it)) },
    )

    /** Brings the books a server says are finished, as the other device's marks. */
    suspend fun pullFinished(
        config: ServerConfig,
        seriesId: String,
        finished: List<FinishedBook>,
    ) {
        if (!config.syncProgress) return
        val waiting = lock.withLock { queue.keys.toSet() }
        val now = clock.now().toEpochMilliseconds()
        val marks =
            finished
                .filter { "${config.id}/${it.id}" !in waiting }
                .map { RemoteMark(it.id, read = true, atEpochMillis = it.atEpochMillis ?: now) }
        if (marks.isEmpty()) return
        val applied = readMarks.applyRemote(SeriesRef(config.sourceId, seriesId), marks)
        if (applied is Outcome.Failure) {
            errorLog.record("Applying the reading progress of your server failed. ${applied.error.message}", LogLevel.Warning)
        }
    }

    private fun readTime(book: KomgaBook): Long {
        val text = book.readProgress?.readDate ?: book.readProgress?.lastModified
        return try {
            text?.let { Instant.parse(it).toEpochMilliseconds() }
        } catch (_: IllegalArgumentException) {
            null
        } ?: clock.now().toEpochMilliseconds()
    }

    companion object {
        val QUIET = 3.seconds
        val PAGE_EVERY = 20.seconds
        private val MAX_BACKOFF = 15.minutes

        fun backoff(attempts: Int): Duration {
            var wait = 30.seconds
            repeat((attempts - 1).coerceIn(0, 6)) { wait *= 2 }
            return if (wait > MAX_BACKOFF) MAX_BACKOFF else wait
        }
    }
}
