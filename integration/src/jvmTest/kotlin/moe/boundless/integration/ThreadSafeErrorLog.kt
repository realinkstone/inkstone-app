package moe.boundless.integration

import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import java.util.concurrent.CopyOnWriteArrayList

/** An [ErrorLog] that is safe to write from the engine's threads and to read from the test's. */
internal class ThreadSafeErrorLog : ErrorLog {
    data class Entry(
        val message: String,
        val level: LogLevel,
        val source: String? = null,
    )

    val entries = CopyOnWriteArrayList<Entry>()

    override fun record(
        message: String,
        level: LogLevel,
        source: String?,
    ) {
        entries += Entry(message, level, source)
    }

    /** The entries of one level, as their messages. */
    fun messages(level: LogLevel): List<String> = entries.filter { it.level == level }.map { it.message }
}
