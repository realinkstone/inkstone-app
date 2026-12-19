package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.embed.EmbedOpener
import moe.boundless.data.sources.embed.EmbedStreams
import moe.boundless.data.sources.engine.SourceEngine
import moe.boundless.data.sources.engine.SourceEngineLoader
import moe.boundless.data.sources.engine.SourceEngineSpec
import moe.boundless.data.sources.images.ImageAgentMemory
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.sources.state.SourceSettingsRepository
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * One loaded engine per installed source, created on first use. Callers that arrive while a source loads share that load,
 * every caller of a loaded source gets the same client until
 * the entry is invalidated. Before a new source loads, the least recently used idle engines are closed so that at most
 * [SourceLimits.MAX_LOADED_ENGINES] exist, because each holds both libraries and a heap. An engine with a call running is
 * never closed: the cap can be passed for a while when every loaded engine is busy. Only loaded engines count toward the cap,
 * so sources that are still loading never push out the engines readers hold, and the most recently used idle engine stays
 * while another can go. Evicted engines are closed in the background, never on the caller's path.
 *
 * A load that fails is remembered for its source and sha256, and answered at once from memory for 30 seconds, then 2 minutes,
 * then 10 minutes after each further failure, until the source is invalidated or its sha256 changes.
 *
 * A client from before an eviction or an invalidation is not left dead: its next call loads the source again and runs on the
 * new engine (see [RenewingSourceClient]), so a screen that keeps its client for a long session, the reader above all, goes on
 * working. It fails with `NotFound` only when the source was removed meanwhile.
 */
internal class DefaultSourceRuntime(
    private val installed: InstalledSourceRepository,
    private val settings: SourceSettingsRepository,
    private val loader: SourceEngineLoader,
    private val cache: ChapterContentCache,
    private val errorLog: ErrorLog,
    private val dispatchers: DispatcherProvider,
    private val builtIn: BuiltInSources? = null,
    private val imageAgents: ImageAgentMemory = ImageAgentMemory.None,
    private val books: BookResolver = BookResolver.None,
    private val streamClearance: StreamClearance = StreamClearance.None,
    private val embeds: EmbedStreams = EmbedStreams.None,
    private val embedOpener: EmbedOpener = EmbedOpener.None,
    /** Milliseconds on a clock that only moves forward. */
    private val now: () -> Long = monotonicMillis(),
    /** An engine no call has used for this long is closed. */
    private val idleAfter: Duration = IDLE_AFTER,
    /** How often a sweep looks for idle engines while any is loaded, or null for no sweep (the next call still looks). */
    private val sweepEvery: Duration? = null,
) : SourceRuntime {
    /** What a loaded source needs to stay alive: its engine, the client over it and the scope of its background work. */
    private class Loaded(
        val engine: SourceEngine,
        val client: SourceClient,
        val scope: CoroutineScope,
    ) {
        /** Stops new calls, lets the ones running finish, then ends the background work, which dies with the engine. */
        suspend fun close() {
            withContext(NonCancellable) {
                engine.close()
                scope.cancel()
            }
        }
    }

    /** One source's slot. Everything but [load] is read and written under the runtime's lock. */
    private class Entry(
        val sourceId: String,
    ) {
        lateinit var load: Deferred<Outcome<Loaded>>
        var loaded: Loaded? = null
        var inUse = 0
        var lastUsed = 0L

        /** The sha256 of the listing this entry loaded, read for the failure memory. */
        var sha: String? = null

        /** When a call last began or ended on the engine, on the runtime's clock. */
        var usedAtMs = 0L

        /** Set once the entry has left the map, so a caller that was waiting for its load asks again. */
        @Volatile
        var retired = false
    }

    private class Acquired(
        val entry: Entry,
        val evicted: List<Loaded>,
    )

    /** A failed load of one source at one sha256: when it may be tried again, and how many times in a row it failed. */
    private class Failure(
        val sha: String?,
        val retryAtMs: Long,
        val count: Int,
        val outcome: Outcome.Failure,
    )

    private val lock = Mutex()
    private val entries = mutableMapOf<String, Entry>()
    private val failures = mutableMapOf<String, Failure>()
    private var tick = 0L

    // Loads outlive the caller that started them, because other callers share them.
    private val loads = CoroutineScope(SupervisorJob() + dispatchers.io)

    // A snapshot of the ids in [entries] for [isLoaded], which cannot take the lock.
    @Volatile
    private var present: Set<String> = emptySet()

    override suspend fun clientFor(sourceId: String): Outcome<SourceClient> {
        // A source built into the app has no engine to load.
        builtIn?.clientFor(sourceId)?.let { return Outcome.Success(it) }
        rememberedFailure(sourceId)?.let { return it }
        while (true) {
            val acquired = acquire(sourceId)
            closeInBackground(acquired.evicted)
            val entry = acquired.entry
            when (val loaded = entry.load.await()) {
                is Outcome.Failure -> {
                    return loaded
                }

                is Outcome.Success -> {
                    // An engine that gave up on its runtime answers nothing more: the next caller gets a fresh one.
                    if (loaded.value.engine.isDead) retireDead(entry)
                    if (!entry.retired) return Outcome.Success(loaded.value.client)
                }
            }
        }
    }

    /** The failure to answer with while [sourceId]'s last failed load is inside its backoff and the source has not changed. */
    private suspend fun rememberedFailure(sourceId: String): Outcome.Failure? {
        val known = lock.withLock { failures[sourceId] } ?: return null
        if (now() >= known.retryAtMs) return null
        val sha = installed.get(sourceId)?.sha256
        if (sha != known.sha) {
            lock.withLock { if (failures[sourceId] === known) failures.remove(sourceId) }
            return null
        }
        return known.outcome
    }

    private suspend fun noteFailure(
        entry: Entry,
        outcome: Outcome.Failure,
    ) {
        // A source that is gone is not a failed load: the next call finds that out for itself.
        if (outcome.error is AppError.NotFound) return
        lock.withLock {
            if (entry.retired) return@withLock
            val count = (failures[entry.sourceId]?.takeIf { it.sha == entry.sha }?.count ?: 0) + 1
            failures[entry.sourceId] = Failure(entry.sha, now() + backoffFor(count), count, outcome)
        }
    }

    /** Closes engines on the load scope: an engine that waits for its pump to stop must not hold the caller up. */
    private fun closeInBackground(engines: List<Loaded>) {
        if (engines.isEmpty()) return
        loads.launch { engines.forEach { it.close() } }
    }

    override fun isLoaded(sourceId: String): Boolean = builtIn?.clientFor(sourceId) != null || sourceId in present

    override suspend fun invalidate(sourceId: String) {
        // Retired first: a call still running on the old engine can then write nothing back (see [RetiredAwareCache]), so what is
        // cleared below stays cleared.
        val loaded =
            lock.withLock {
                failures.remove(sourceId)
                val entry = entries.remove(sourceId) ?: return@withLock null
                entry.retired = true
                publish()
                entry.loaded
            }
        // New code or a changed setting may answer a chapter's pages differently, so the pages kept for the source are forgotten with its
        // engine. The details and chapter list kept for a title are not: the page asks the source again behind them and what it says
        // replaces them, and until it does they are all that opens a title with no connection. A source that was removed takes them with
        // it, except those of a title the library saves.
        try {
            cache.clearContent(sourceId)
            if (installed.get(sourceId) == null) cache.clearSnapshots(sourceId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            errorLog.record("The kept chapters of $sourceId could not be cleared: ${failure.message.orEmpty()}", LogLevel.Warning)
        }
        loaded?.close()
        // A source that was removed leaves no image agent behind; an update or a changed setting keeps what was learned.
        if (installed.get(sourceId) == null) imageAgents.forget(sourceId)
    }

    /** Takes a dead engine's entry out of the map, once, and lets its runtime go. */
    private suspend fun retireDead(entry: Entry) {
        val loaded =
            lock.withLock {
                if (entry.retired) return@withLock null
                entry.retired = true
                if (entries[entry.sourceId] === entry) entries.remove(entry.sourceId)
                publish()
                entry.loaded
            }
        loaded?.close()
    }

    private suspend fun acquire(sourceId: String): Acquired =
        lock.withLock {
            // An engine left alone for a long time is let go on the next call, whichever source it is for.
            val stale = takeStale(idleAfter)
            entries[sourceId]?.let {
                it.lastUsed = ++tick
                it.usedAtMs = now()
                return@withLock Acquired(it, stale)
            }
            val evicted = stale + takeIdle(room = SourceLimits.MAX_LOADED_ENGINES - 1, keep = sourceId)
            val entry = Entry(sourceId)
            entry.lastUsed = ++tick
            entry.usedAtMs = now()
            // Lazy, so the load starts on the first await, after the entry is in the map.
            entry.load = loads.async(start = CoroutineStart.LAZY) { load(entry) }
            entries[sourceId] = entry
            publish()
            Acquired(entry, evicted)
        }

    /** Removes the engines with no call running that nobody used for [idle], and returns them to be closed. */
    private fun takeStale(idle: Duration): List<Loaded> {
        val at = now()
        val taken = mutableListOf<Loaded>()
        for (entry in entries.values.toList()) {
            val loaded = entry.loaded ?: continue
            if (entry.inUse != 0 || at - entry.usedAtMs < idle.inWholeMilliseconds) continue
            entries.remove(entry.sourceId)
            entry.retired = true
            taken += loaded
        }
        if (taken.isNotEmpty()) publish()
        return taken
    }

    /** Closes the engines nobody used for [idleAfter]. The sweep runs it; a test calls it. */
    internal suspend fun releaseStale() {
        lock.withLock { takeStale(idleAfter) }.forEach { it.close() }
    }

    override suspend fun trimMemory() {
        lock.withLock { takeStale(TRIM_IDLE) }.forEach { it.close() }
    }

    private var sweep: Job? = null

    // While any engine is loaded, one slow loop looks for idle ones. It ends when none is left and starts again with the next load.
    private fun ensureSweep() {
        val every = sweepEvery ?: return
        if (sweep?.isActive == true) return
        sweep =
            loads.launch {
                while (true) {
                    val before = now()
                    delay(every)
                    // A clock that did not move across the wait is not the wall (virtual time): nothing could be idle, so stop.
                    if (now() - before < every.inWholeMilliseconds / 2) break
                    releaseStale()
                    if (lock.withLock { entries.isEmpty() }) break
                }
            }
    }

    /**
     * Removes the least recently used idle engines until at most [room] loaded ones remain, and returns them to be closed.
     * Entries still loading do not count, so a burst of loads cannot push out the engines readers hold. The most recently
     * used idle engine and [keep] stay while another can go.
     */
    private fun takeIdle(
        room: Int,
        keep: String? = null,
    ): List<Loaded> {
        val taken = mutableListOf<Loaded>()
        while (entries.values.count { it.loaded != null } > room) {
            // Oldest first, so the engine used last is the last to go: it is only taken when it is the only idle one left.
            val victim =
                entries.values.filter { it.loaded != null && it.inUse == 0 && it.sourceId != keep }.minByOrNull { it.lastUsed } ?: break
            entries.remove(victim.sourceId)
            victim.retired = true
            victim.loaded?.let { taken += it }
        }
        publish()
        return taken
    }

    private suspend fun load(entry: Entry): Outcome<Loaded> {
        val outcome =
            try {
                build(entry)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                Outcome.Failure(AppError.Source("${entry.sourceId} failed to load: ${failure.message ?: "unknown error"}"))
            }
        when (outcome) {
            is Outcome.Failure -> {
                noteFailure(entry, outcome)
                forget(entry)
            }

            is Outcome.Success -> {
                adopt(entry, outcome.value)
            }
        }
        return outcome
    }

    private suspend fun build(entry: Entry): Outcome<Loaded> {
        val id = entry.sourceId
        val source = installed.get(id) ?: return notInstalled(id)
        entry.sha = source.sha256
        val code = installed.sourceCode(id) ?: return notInstalled(id)
        val spec = SourceEngineSpec(sourceId = id, sourceName = source.name, sourceCode = code, settings = settings.all(id))
        return when (val started = loader.load(spec)) {
            is Outcome.Failure -> started
            is Outcome.Success -> Outcome.Success(attach(entry, source.name, started.value))
        }
    }

    private fun attach(
        entry: Entry,
        sourceName: String,
        engine: SourceEngine,
    ): Loaded {
        val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
        val client =
            InstalledSourceClient(
                engine,
                sourceName,
                RetiredAwareCache(cache) {
                    entry.retired
                },
                errorLog,
                scope,
                imageAgents,
                books,
                streamClearance,
                embeds,
                embedOpener,
            )
        val tracked = TrackedSourceClient(client, begin = { enter(entry) }, end = { leave(entry) })
        return Loaded(
            engine,
            RenewingSourceClient(tracked, closed = {
                entry.retired || engine.isDead
            }, renewed = { clientFor(entry.sourceId) }),
            scope,
        )
    }

    private fun notInstalled(sourceId: String) = Outcome.Failure(AppError.NotFound("$sourceId is not installed."))

    /** A failed load leaves nothing behind, so the next call loads again. */
    private suspend fun forget(entry: Entry) {
        lock.withLock {
            if (entries[entry.sourceId] === entry) entries.remove(entry.sourceId)
            publish()
        }
    }

    /** Keeps the engine, unless the entry was invalidated while it loaded: then nobody can reach it, so it is closed. */
    private suspend fun adopt(
        entry: Entry,
        loaded: Loaded,
    ) {
        val (orphaned, evicted) =
            lock.withLock {
                entry.loaded = loaded
                entry.usedAtMs = now()
                failures.remove(entry.sourceId)
                // Loads that ran together may have left more engines than the cap: the idle ones past it go, this one stays.
                entry.retired to if (entry.retired) emptyList() else takeIdle(room = SourceLimits.MAX_LOADED_ENGINES, keep = entry.sourceId)
            }
        closeInBackground(evicted)
        if (orphaned) loaded.close() else ensureSweep()
    }

    private suspend fun enter(entry: Entry) {
        lock.withLock {
            entry.inUse += 1
            entry.lastUsed = ++tick
            entry.usedAtMs = now()
        }
    }

    private suspend fun leave(entry: Entry) {
        lock.withLock {
            entry.inUse -= 1
            entry.lastUsed = ++tick
            entry.usedAtMs = now()
        }
    }

    private fun publish() {
        present = entries.keys.toSet()
    }
}

/** Pause after the first, second and later failed loads of one source. */
private val LOAD_BACKOFF = listOf(30.seconds, 2.minutes, 10.minutes)

private fun backoffFor(failedInARow: Int): Long = LOAD_BACKOFF[(failedInARow - 1).coerceIn(0, LOAD_BACKOFF.lastIndex)].inWholeMilliseconds

private val IDLE_AFTER = 10.minutes
private val TRIM_IDLE = 1.minutes

private fun monotonicMillis(): () -> Long {
    val origin = TimeSource.Monotonic.markNow()
    return { origin.elapsedNow().inWholeMilliseconds }
}
