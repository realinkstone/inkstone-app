package moe.boundless.data.library

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ReadingAnchor

/** What the reader has read of one series. */
public data class ReadState(
    /** The ids of the chapters the reader finished. */
    val readChapterIds: Set<String> = emptySet(),
    /**
     * The id history points the Continue button at, or null when the reader has not started. It is [anchor]'s chapter, kept
     * so a screen that only needs the id does not read the anchor. The chapter can be gone from the live list: resolving it
     * (by id, then number, then label) is [moe.boundless.core.model.library.ResumeResolver]'s job, with the chapter list.
     */
    val resumeChapterId: String? = null,
    /** The furthest chapter the reader opened, with where they stopped in it, or null when they never opened one. */
    val anchor: ReadingAnchor? = null,
    /**
     * Chapters opened but not finished, to how far the reader got, 0 to 1 in steps of 0.01 (so a reader that saves its place
     * every few seconds wakes the chapter list at most a hundred times a chapter).
     */
    val inProgress: Map<String, Double> = emptyMap(),
) {
    /** The state of a series nobody has opened. */
    public companion object {
        /** The reader has read nothing of this series. */
        public val None: ReadState = ReadState()
    }
}

/** A read or unread the reader made, as the account sync sends it: which chapters, which way and when. */
public data class ReadMarkChange(
    val series: SeriesRef,
    val chapterIds: List<String>,
    /** True when the chapters were marked read, false when they were marked unread. */
    val read: Boolean,
    val atEpochMillis: Long,
)

/** A read or unread another device made, as the account sync brings it. [atEpochMillis] is when that device did it. */
public data class RemoteMark(
    val chapterId: String,
    val read: Boolean,
    val atEpochMillis: Long,
)

/** Who marked a chapter, which decides whether the mark counts as reading activity. */
public enum class ReadOrigin {
    /** The reader finished the chapter. */
    Reader,

    /** The reader marked it by hand: a menu action or a bulk action. */
    Manual,

    /** A backup, a tracker or another device supplied the mark. It is stored with a read time of zero. */
    Backfill,
}

/**
 * What the reader has read, per chapter, for any title saved or not (the Flutter `ReadChaptersStore`). The series page shows
 * and edits it, the Library tab bulk edits it, the readers mark a chapter finished through it. Every write returns an
 * [Outcome] and keeps the maintained counts of a saved title (read, unread, progress) in step, in the same transaction.
 */
public interface ReadMarks {
    /** The read state of [series] now and after every change. */
    public fun observe(series: SeriesRef): Flow<ReadState>

    /**
     * What the reader marks read or unread, as it happens: a finished chapter, a menu action, a bulk action. A mark a backup, a
     * tracker, another device or a prune makes is not announced, so nothing echoes. Nothing is replayed to a late collector.
     */
    public val changes: Flow<ReadMarkChange> get() = emptyFlow()

    /**
     * Applies what another device did to [series]. A read is stored as a backfilled mark. An unread removes the mark only when
     * the other device did it after this one marked the chapter (a mark of read time zero is the oldest). Never announced in
     * [changes]. Success carries how many marks changed.
     */
    public suspend fun applyRemote(
        series: SeriesRef,
        marks: List<RemoteMark>,
    ): Outcome<Int> = Outcome.Success(0)

    /** Marks [chapterIds] read. Success carries how many were not read before. */
    public suspend fun markRead(
        series: SeriesRef,
        chapterIds: Collection<String>,
        origin: ReadOrigin = ReadOrigin.Reader,
    ): Outcome<Int>

    /** Marks [chapterIds] unread. Success carries how many were read before. */
    public suspend fun markUnread(
        series: SeriesRef,
        chapterIds: Collection<String>,
    ): Outcome<Int>

    /** Marks every chapter of each of [series] unread, in one transaction. Success carries how many marks were removed. */
    public suspend fun markAllUnread(series: Collection<SeriesRef>): Outcome<Int>

    /**
     * Drops the marks of chapters a source no longer lists. An empty [liveChapterIds] drops nothing: it is a failed fetch far
     * more often than a title with no chapters. Success carries how many marks were dropped.
     */
    public suspend fun prune(
        series: SeriesRef,
        liveChapterIds: Set<String>,
    ): Outcome<Int>
}

/** Reads nothing and writes nothing. For a graph that has no database, such as a test of one screen. */
internal object NoReadMarks : ReadMarks {
    override fun observe(series: SeriesRef): Flow<ReadState> = flowOf(ReadState.None)

    override suspend fun markRead(
        series: SeriesRef,
        chapterIds: Collection<String>,
        origin: ReadOrigin,
    ): Outcome<Int> = Outcome.Success(0)

    override suspend fun markUnread(
        series: SeriesRef,
        chapterIds: Collection<String>,
    ): Outcome<Int> = Outcome.Success(0)

    override suspend fun markAllUnread(series: Collection<SeriesRef>): Outcome<Int> = Outcome.Success(0)

    override suspend fun prune(
        series: SeriesRef,
        liveChapterIds: Set<String>,
    ): Outcome<Int> = Outcome.Success(0)
}
