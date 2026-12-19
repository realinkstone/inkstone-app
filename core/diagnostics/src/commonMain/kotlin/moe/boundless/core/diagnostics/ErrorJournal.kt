package moe.boundless.core.diagnostics

import kotlinx.coroutines.flow.StateFlow

/** The error log as the Error Log page reads it. */
public interface ErrorJournal {
    /** Every entry, newest first, now and after every change. At most [JournalLimits.MAX_ENTRIES] of the last [JournalLimits.RETENTION_DAYS] days. */
    public val entries: StateFlow<List<ErrorEntry>>

    /** Removes every entry, here and in the journal file. */
    public suspend fun clear()
}

/** What the journal keeps. */
public object JournalLimits {
    /** Entries older than this many days are dropped. */
    public const val RETENTION_DAYS: Int = 7

    /** The most entries kept; the oldest go first. */
    public const val MAX_ENTRIES: Int = 400

    /** The longest message kept, in characters. */
    public const val MAX_MESSAGE: Int = 20_000

    /** The same message again within this long folds into the entry before it. */
    public const val REPEAT_WINDOW_MILLIS: Long = 60_000
}
