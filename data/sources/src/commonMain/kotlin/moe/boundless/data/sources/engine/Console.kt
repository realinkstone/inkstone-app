package moe.boundless.data.sources.engine

import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.data.sources.SourceLimits
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** The five `console` methods a source may call. */
internal enum class ConsoleLevel(
    val wire: String,
) {
    Log("log"),
    Info("info"),
    Warn("warn"),
    Error("error"),
    Debug("debug"),
    ;

    /** Whether the line also goes to the error log. */
    val isProblem: Boolean get() = this == Warn || this == Error

    companion object {
        /** The level for the script's text, [Log] for anything unknown. */
        fun fromWire(wire: String?): ConsoleLevel = entries.firstOrNull { it.wire == wire } ?: Log
    }
}

/** Where `console` output goes besides the error log: the platform log. */
internal fun interface ConsoleSink {
    fun write(
        sourceName: String,
        level: ConsoleLevel,
        text: String,
    )
}

/** Writes to standard output, which Logcat and Xcode both show, as the Flutter app's `console` did. */
internal object PrintlnConsoleSink : ConsoleSink {
    override fun write(
        sourceName: String,
        level: ConsoleLevel,
        text: String,
    ) {
        println("[$sourceName] ${level.wire}: $text")
    }
}

/**
 * A fixed window of [window] that lets [limit] lines through, so a chatty source cannot flood the error log. The window
 * starts with the first line after the previous window ended. Not thread safe: the engine calls it under its pump lock.
 */
internal class ConsoleLogGate(
    private val clock: Clock,
    private val limit: Int = SourceLimits.CONSOLE_LOG_LINES_PER_MINUTE,
    private val window: Duration = 1.minutes,
) {
    private var windowStart: Instant? = null
    private var used = 0

    /** True when one more line fits in the current window. */
    fun tryTake(): Boolean {
        val now = clock.now()
        val start = windowStart
        if (start == null || now - start >= window) {
            windowStart = now
            used = 0
        }
        if (used >= limit) return false
        used += 1
        return true
    }
}

/** Turns a `console` message into platform output, and a warning or error into a capped entry in the error log. */
internal class ConsoleRelay(
    private val sourceId: String,
    private val sourceName: String,
    private val errorLog: ErrorLog,
    private val sink: ConsoleSink,
    private val gate: ConsoleLogGate,
) {
    fun relay(payload: JsonObject) {
        val level = ConsoleLevel.fromWire(payload.textOrNull("level"))
        val text = payload.textOrNull("text").orEmpty()
        sink.write(sourceName, level, text)
        if (level.isProblem &&
            gate.tryTake()
        ) {
            errorLog.record("$sourceName: ${text.take(MAX_LOG_CHARACTERS)}", LogLevel.Warning, source = sourceId)
        }
    }

    private companion object {
        /** A source that logs a whole page must not park megabytes in the error log. */
        const val MAX_LOG_CHARACTERS = 2_000
    }
}
