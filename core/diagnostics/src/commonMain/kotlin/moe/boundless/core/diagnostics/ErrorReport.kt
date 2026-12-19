package moe.boundless.core.diagnostics

import moe.boundless.core.common.LogLevel
import kotlin.time.Instant

/**
 * The error log as a bug report, in the shape of Mihon's crash log: a header of who, what and where (app, build, OS, device,
 * locale), then every entry newest first with its time, level and count.
 */
public object ErrorReport {
    /** The report of [entries] under the [header] lines of the platform, written at [nowEpochMillis]. */
    public fun of(
        entries: List<ErrorEntry>,
        header: List<String>,
        nowEpochMillis: Long,
    ): String =
        buildString {
            for (line in header) appendLine(line)
            appendLine("Current time: ${stamp(nowEpochMillis)}")
            appendLine()
            if (entries.any { it.source != null }) {
                appendLine("Entries marked [source] came from an installed source, not from Boundless.")
                appendLine()
            }
            appendLine("--------- beginning of log (${entries.size} ${if (entries.size == 1) "entry" else "entries"}, newest first)")
            for (entry in entries) {
                appendLine()
                append("${stamp(entry.firstSeenEpochMillis)} ${label(entry.level)}")
                if (entry.source != null) append(" [source ${entry.source}]")
                if (entry.count > 1) append(" (x${entry.count}, last ${stamp(entry.lastSeenEpochMillis)})")
                appendLine()
                appendLine(entry.message)
            }
        }.trimEnd() + "\n"

    /** The word for a level in the report and on the page. */
    public fun label(level: LogLevel): String =
        when (level) {
            LogLevel.Info -> "INFO"
            LogLevel.Warning -> "WARNING"
            LogLevel.Error -> "ERROR"
            LogLevel.Crash -> "CRASH"
        }

    // 2026-10-22 11:41:07 UTC: the report is read by someone else, so the time zone is stated and the form sorts.
    private fun stamp(epochMillis: Long): String =
        Instant
            .fromEpochMilliseconds(epochMillis)
            .toString()
            .replace('T', ' ')
            .substringBefore('.')
            .removeSuffix("Z") + " UTC"
}
