package moe.boundless.core.diagnostics

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import okio.FileSystem
import okio.Path
import okio.buffer
import kotlin.time.Clock

/**
 * The error log: an [ErrorLog] that keeps what it is told in an append only journal (one JSON object a line) and an [ErrorJournal]
 * that offers it to the page. The journal outlives the process, so the entry that says what went wrong survives when the app dies a
 * moment later; [recordCrash] writes at once for that case. Repeats fold into counted entries, entries older than a week or past 400
 * are dropped, and the file is rewritten compact now and then. Nothing here throws: a journal that cannot be written still keeps the
 * entries of this run in memory.
 */
public class JournalErrorLog(
    private val fileSystem: FileSystem,
    private val file: Path,
    private val clock: Clock,
    dispatchers: DispatcherProvider,
    scope: CoroutineScope,
) : ErrorLog,
    ErrorJournal {
    private val io = dispatchers.io
    private val writing = Mutex()
    private val commands = Channel<Command>(Channel.UNLIMITED)
    private val mutableEntries = MutableStateFlow<List<ErrorEntry>>(emptyList())
    private var nextId = 1L
    private var appended = 0

    override val entries: StateFlow<List<ErrorEntry>> = mutableEntries.asStateFlow()

    init {
        scope.launch(io) {
            writing.withLock { load() }
            for (command in commands) {
                when (command) {
                    is Command.Record -> {
                        writing.withLock { add(command.level, command.message, command.at, command.source) }
                    }

                    is Command.Clear -> {
                        writing.withLock { wipe() }
                        command.done.complete(Unit)
                    }
                }
            }
        }
    }

    override fun record(
        message: String,
        level: LogLevel,
        source: String?,
    ) {
        commands.trySend(Command.Record(level, message, clock.now().toEpochMilliseconds(), source))
    }

    /**
     * Records [message] and returns when it is in the file. For the last words of a process that is about to die, such as an uncaught
     * exception, where a queued write would never run. Blocks the caller for a small append.
     */
    public fun recordCrash(message: String) {
        val at = clock.now().toEpochMilliseconds()
        runBlocking { withContext(NonCancellable) { writing.withLock { add(LogLevel.Error, message, at) } } }
    }

    override suspend fun clear() {
        val done = CompletableDeferred<Unit>()
        commands.send(Command.Clear(done))
        done.await()
    }

    // ---- the work, always under [writing] ----

    private fun load() {
        val now = clock.now().toEpochMilliseconds()
        val loaded = ArrayList<ErrorEntry>()
        runCatching {
            if (fileSystem.exists(file)) {
                fileSystem.read(file) {
                    while (true) {
                        val line = readUtf8Line() ?: break
                        parse(line)?.let { loaded += it }
                    }
                }
            }
        }
        // Oldest first on disk. Coalesce repeats the journal holds as separate lines (against the recent entries, not only the last: two
        // messages that alternate are two entries), drop what is too old, newest first.
        val folded = ArrayList<ErrorEntry>()
        for (entry in loaded) {
            val from = maxOf(0, folded.size - FOLD_LOOKBACK)
            val index =
                (folded.size - 1 downTo from).firstOrNull {
                    repeats(folded[it], entry.level, entry.message, entry.source, entry.firstSeenEpochMillis)
                }
            if (index != null) {
                val last = folded[index]
                folded[index] = last.copy(count = last.count + entry.count, lastSeenEpochMillis = entry.lastSeenEpochMillis)
            } else {
                folded += entry
            }
        }
        val cutoff = now - JournalLimits.RETENTION_DAYS * MILLIS_PER_DAY
        val kept =
            folded
                .filter { it.lastSeenEpochMillis >= cutoff }
                .asReversed()
                .sortedByDescending { it.lastSeenEpochMillis }
                .capped()
        mutableEntries.value = kept.map { it.copy(id = nextId++) }
        // A journal that lost entries is rewritten, so the file does not keep what the page no longer shows.
        if (kept.size != loaded.size) compact()
    }

    private fun add(
        level: LogLevel,
        raw: String,
        at: Long,
        source: String? = null,
    ) {
        val message = raw.take(JournalLimits.MAX_MESSAGE)
        val current = mutableEntries.value
        // The same message again anywhere among the recent entries is one more of that entry, which moves to the top: a flood of two
        // alternating warnings stays two entries instead of pushing every other entry out.
        val index = current.take(FOLD_LOOKBACK).indexOfFirst { repeats(it, level, message, source, at) }
        mutableEntries.value =
            if (index >= 0) {
                listOf(current[index].copy(count = current[index].count + 1, lastSeenEpochMillis = at)) +
                    current.filterIndexed { i, _ -> i != index }
            } else {
                (listOf(ErrorEntry(nextId++, level, message, at, at, source = source)) + current).capped()
            }
        runCatching {
            fileSystem.createDirectories(file.parent ?: return@runCatching)
            val sink = fileSystem.appendingSink(file).buffer()
            try {
                sink.writeUtf8(lineOf(level, message, at, at, 1, source)).writeUtf8("\n")
            } finally {
                sink.close()
            }
            appended++
        }
        if (appended >= COMPACT_AFTER) compact()
    }

    private fun wipe() {
        mutableEntries.value = emptyList()
        runCatching { fileSystem.delete(file) }
        appended = 0
    }

    // The entries as they are now, oldest first, one line each with its count; written beside the journal and moved over it.
    private fun compact() {
        runCatching {
            val temp = file.parent?.resolve(file.name + ".tmp") ?: return@runCatching
            fileSystem.createDirectories(file.parent ?: return@runCatching)
            fileSystem.write(temp) {
                for (entry in mutableEntries.value.asReversed()) {
                    writeUtf8(
                        lineOf(
                            entry.level,
                            entry.message,
                            entry.firstSeenEpochMillis,
                            entry.lastSeenEpochMillis,
                            entry.count,
                            entry.source,
                        ),
                    ).writeUtf8("\n")
                }
            }
            fileSystem.atomicMove(temp, file)
            appended = 0
        }
    }

    private fun repeats(
        previous: ErrorEntry,
        level: LogLevel,
        message: String,
        source: String?,
        at: Long,
    ): Boolean =
        previous.level == level &&
            previous.message == message &&
            previous.source == source &&
            at - previous.lastSeenEpochMillis < JournalLimits.REPEAT_WINDOW_MILLIS

    private fun lineOf(
        level: LogLevel,
        message: String,
        first: Long,
        last: Long,
        count: Int,
        source: String?,
    ): String =
        buildJsonObject {
            put("t", first)
            put("l", level.name.lowercase())
            put("m", message)
            if (source != null) put("o", source)
            if (count > 1) {
                put("n", count)
                put("s", last)
            }
        }.toString()

    private fun parse(line: String): ErrorEntry? {
        val json = runCatching { Json.parseToJsonElement(line) as? JsonObject }.getOrNull() ?: return null
        val message = (json["m"] as? JsonPrimitive)?.contentOrNull ?: return null
        val first = (json["t"] as? JsonPrimitive)?.longOrNull ?: return null
        val level = LogLevel.entries.firstOrNull { it.name.lowercase() == (json["l"] as? JsonPrimitive)?.contentOrNull } ?: LogLevel.Error
        val count = (json["n"] as? JsonPrimitive)?.intOrNull ?: 1
        val last = (json["s"] as? JsonPrimitive)?.longOrNull ?: first
        val source = (json["o"] as? JsonPrimitive)?.contentOrNull
        return ErrorEntry(0, level, message, first, last, count, source)
    }

    /**
     * At most [JournalLimits.MAX_ENTRIES], newest first, and when there are more the quiet ones go first: the oldest info and warning
     * entries, then the oldest error. A flood of warnings can no longer push out the one error or crash that explains a problem.
     */
    private fun List<ErrorEntry>.capped(): List<ErrorEntry> {
        if (size <= JournalLimits.MAX_ENTRIES) return this
        val result = ArrayList(this)
        while (result.size > JournalLimits.MAX_ENTRIES) {
            val quiet = result.indexOfLast { it.level == LogLevel.Info || it.level == LogLevel.Warning }
            result.removeAt(if (quiet >= 0) quiet else result.lastIndex)
        }
        return result
    }

    private sealed interface Command {
        class Record(
            val level: LogLevel,
            val message: String,
            val at: Long,
            val source: String?,
        ) : Command

        class Clear(
            val done: CompletableDeferred<Unit>,
        ) : Command
    }

    private companion object {
        const val MILLIS_PER_DAY = 24L * 60 * 60 * 1000
        const val COMPACT_AFTER = 500
        const val FOLD_LOOKBACK = 64
    }
}
