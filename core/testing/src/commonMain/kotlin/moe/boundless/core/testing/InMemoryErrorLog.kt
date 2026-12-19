package moe.boundless.core.testing

import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel

/** An [ErrorLog] that keeps what it is given, so a test can assert on it. */
public class InMemoryErrorLog : ErrorLog {
    public data class Entry(
        val message: String,
        val level: LogLevel,
        val source: String? = null,
    )

    public val entries: MutableList<Entry> = mutableListOf()

    override fun record(
        message: String,
        level: LogLevel,
        source: String?,
    ) {
        entries += Entry(message, level, source)
    }
}
