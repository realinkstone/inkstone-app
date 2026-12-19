package moe.boundless.data.library

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.HistoryRemoval
import moe.boundless.core.model.library.ReadingAnchor
import moe.boundless.core.model.library.ReadingPosition
import moe.boundless.core.model.library.ReadingSession

/** The newest row of the history, or null when it is empty, and how many rows it holds. */
public data class HistoryHead(
    val newest: HistoryRecord?,
    val rows: Int,
)

/**
 * The history the History tab shows and the Continue button resumes from (the Flutter `HistoryStore`): one row per chapter
 * the reader opened, newest first, at most 3000 rows. Reading time of rows that are removed or trimmed moves into a bank, so
 * the total never drops when history does. Writes return an [Outcome]. The reads that return a plain value or a flow cannot, so
 * when the database refuses they give null, an empty list or zero and put the detail in the `ErrorLog`; nothing throws out of
 * the module.
 */
public interface ReadingHistory {
    /** Every row, newest first, now and after every change. At most 3000, so one query reads them all. */
    public val records: Flow<List<HistoryRecord>>

    /**
     * The newest row and how many rows there are, now and after every change: for a watcher that needs no other row, since every
     * page turn rewrites a row and [records] then reads all of them again.
     */
    public val head: Flow<HistoryHead> get() = records.map { HistoryHead(it.firstOrNull(), it.size) }

    /** Every row of [series], newest first, now and after every change. */
    public fun observeSeries(series: SeriesRef): Flow<List<HistoryRecord>> = records.map { rows -> rows.filter { it.series == series } }

    /**
     * The time read in each hour since the app began keeping it, keyed by the UTC hour (epoch milliseconds divided by 3,600,000). A
     * zero is a chapter opened in that hour. Empty before then, and the rows of [records] stand for those days.
     */
    public val readingHours: Flow<Map<Long, Long>> get() = kotlinx.coroutines.flow.flowOf(emptyMap())

    /** All reading time ever recorded: the rows plus the bank. */
    public val totalTimeReadMs: Flow<Long>

    /** The furthest chapter opened of [series] now and after every change, or null. */
    public fun observeAnchor(series: SeriesRef): Flow<ReadingAnchor?>

    /** The furthest chapter opened of [series] now, or null. */
    public suspend fun anchorFor(series: SeriesRef): ReadingAnchor?

    /** Every row of [series], newest first. */
    public suspend fun recordsFor(series: SeriesRef): List<HistoryRecord>

    /** Where the reader stood in [chapter] and how long they read it, or null if it was never opened. */
    public suspend fun positionOf(chapter: ChapterRef): ReadingPosition?

    /** Removes one row; its reading time moves into the bank. */
    public suspend fun remove(record: HistoryRecord): Outcome<HistoryRemoval>

    /** Removes every row of [series]. */
    public suspend fun removeTitle(series: SeriesRef): Outcome<HistoryRemoval>

    /**
     * Removes the rows of a range: the last two hours or today (from [nowEpochMillis] and [startOfTodayEpochMillis]), titles
     * that are not in the library, or everything. Everything zeroes the bank too; [HistoryRemoval.zeroedBankMs] gives it back.
     */
    public suspend fun clear(
        range: HistoryClearRange,
        nowEpochMillis: Long,
        startOfTodayEpochMillis: Long,
    ): Outcome<HistoryRemoval>

    /**
     * Puts back what a removal took out, for Undo. Each row is stamped as touched now (a removal queued a tombstone for sync
     * and an old stamp would lose to it), a chapter read again since keeps its new row, and the bank gives back what it took.
     */
    public suspend fun restore(removal: HistoryRemoval): Outcome<Int>
}

/** What [ReadingRecorder.record] did. */
public enum class RecordResult {
    /** The row was written. */
    Recorded,

    /** Incognito is on for the session or the source, so nothing was written. */
    Incognito,
}

/**
 * The write side the readers use. It applies the incognito rule, keeps one row per chapter, carries a chapter's reading time
 * forward when its row is replaced, trims the table to its cap into the bank, and keeps the last read time and the progress
 * of a saved title in step.
 */
public interface ReadingRecorder {
    /** Records where the reader is. A second call for the same chapter replaces the row and keeps its reading time. */
    public suspend fun record(session: ReadingSession): Outcome<RecordResult>

    /**
     * Adds [deltaMs] of reading time to the row of [chapter]. Nothing is added for a non positive delta, a row that has gone,
     * or while incognito is on. Success carries the row's new total, or null when nothing was added.
     */
    public suspend fun addReadingTime(
        chapter: ChapterRef,
        deltaMs: Long,
        sourceAlwaysIncognito: Boolean,
    ): Outcome<Long?>
}

/**
 * The reader's Incognito switch for this launch, and the holds the Source Safety rule puts on it. The switch is never saved: it starts
 * off every time the app starts. A reading can also hold a lease, which turns Incognito on for that one reading (a Mature title with
 * the rule on Always, or one the reader chose to read in Incognito); [set] with false while a lease is held opts that reading out
 * without touching the switch. Called from the main thread.
 */
public interface IncognitoSession {
    /** Whether Incognito is on: the switch, or a lease the reader has not opted out of. */
    public val active: StateFlow<Boolean>

    /** Why a lease has Incognito on, finishing "On for this title because ...", or null when no lease is doing so. */
    public val leaseReason: StateFlow<String?>

    /** Turns Incognito on or off. With a lease held, off opts the leased reading out and on opts it back in. */
    public fun set(active: Boolean)

    /** Holds Incognito on for one reading until [releaseLease]. [reason] finishes "On for this title because ...". */
    public fun acquireLease(reason: String): IncognitoLease

    /** Ends [lease]. The reading is no longer held, and a later lease starts opted in again. */
    public fun releaseLease(lease: IncognitoLease)

    /** The reader's answer to the Ask question for the title under [key] in this launch, or null when it was not asked. */
    public fun askAnswerFor(key: String): Boolean?

    /** Remembers the answer to the Ask question for [key]. */
    public fun rememberAskAnswer(
        key: String,
        incognito: Boolean,
    )
}

/** A hold on Incognito for one reading, taken from [IncognitoSession.acquireLease]. */
public class IncognitoLease(
    public val reason: String,
)

/** [IncognitoSession] in memory. The app binds one, and tests use it directly. */
public class MemoryIncognitoSession : IncognitoSession {
    private var sessionOn = false
    private var overridden = false
    private val leases = ArrayList<IncognitoLease>()
    private val answers = HashMap<String, Boolean>()
    private val mutableActive = MutableStateFlow(false)
    private val mutableReason = MutableStateFlow<String?>(null)

    override val active: StateFlow<Boolean> = mutableActive.asStateFlow()
    override val leaseReason: StateFlow<String?> = mutableReason.asStateFlow()

    override fun set(active: Boolean) {
        if (active) {
            if (leases.isNotEmpty() && overridden) overridden = false else sessionOn = true
        } else {
            sessionOn = false
            if (leases.isNotEmpty()) overridden = true
        }
        publish()
    }

    override fun acquireLease(reason: String): IncognitoLease {
        val lease = IncognitoLease(reason)
        if (leases.isEmpty()) overridden = false
        leases += lease
        publish()
        return lease
    }

    override fun releaseLease(lease: IncognitoLease) {
        if (!leases.remove(lease)) return
        if (leases.isEmpty()) overridden = false
        publish()
    }

    override fun askAnswerFor(key: String): Boolean? = answers[key]

    override fun rememberAskAnswer(
        key: String,
        incognito: Boolean,
    ) {
        answers[key] = incognito
    }

    private fun publish() {
        val held = leases.isNotEmpty() && !overridden
        mutableActive.value = sessionOn || held
        mutableReason.value = if (held && !sessionOn) leases.last().reason else null
    }
}
