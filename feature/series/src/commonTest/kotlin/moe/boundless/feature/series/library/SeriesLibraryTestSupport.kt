package moe.boundless.feature.series.library

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.core.model.library.ReadingAnchor
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadOrigin
import moe.boundless.data.library.ReadState
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeReadMarks

/**
 * The furthest chapter the reader opened, as the history reports it. [label] is "Chapter ?" unless a test cares, so a row
 * that is found by id never depends on it. [progress] defaults to the middle of the chapter, which is not finished.
 */
internal fun anchorAt(
    chapterId: String,
    number: Double? = null,
    label: String = "Chapter ?",
    progress: Double = 0.4,
): ReadingAnchor =
    ReadingAnchor(
        chapterId = chapterId,
        chapterNumber = number,
        chapterLabel = label,
        chapterIndex = 0,
        progressFraction = progress,
        timestampEpochMillis = 1_000L,
    )

/** What the read marks report: the finished chapters, where the reader is, and the chapters begun and not finished. */
internal fun readState(
    read: Set<String> = emptySet(),
    at: ReadingAnchor? = null,
    inProgress: Map<String, Double> = emptyMap(),
): ReadState = ReadState(readChapterIds = read, resumeChapterId = at?.chapterId, anchor = at, inProgress = inProgress)

/**
 * A [LibraryRepository] over a [FakeLibrary] that remembers what the page asked of it and can hold a save or a removal on
 * [gate] until the test opens it. A call is recorded before it waits, so the test sees that it started.
 */
internal class RecordingLibrary(
    private val inner: FakeLibrary,
) : LibraryRepository by inner {
    val added = mutableListOf<NewLibraryEntry>()
    val removed = mutableListOf<List<SeriesRef>>()
    val viewed = mutableListOf<Pair<SeriesRef, Int>>()
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun add(entry: NewLibraryEntry): Outcome<LibraryEntry> {
        added += entry
        gate?.await()
        return inner.add(entry)
    }

    override suspend fun remove(series: Collection<SeriesRef>): Outcome<Int> {
        removed += series.toList()
        gate?.await()
        return inner.remove(series)
    }

    override suspend fun noteViewed(
        series: SeriesRef,
        count: Int,
    ): Outcome<Unit> {
        viewed += series to count
        return inner.noteViewed(series, count)
    }
}

/** A [ReadMarks] over a [FakeReadMarks] that remembers the origin of each mark and can hold a write on [gate]. */
internal class GatedReadMarks(
    private val inner: FakeReadMarks,
) : ReadMarks by inner {
    val origins = mutableListOf<ReadOrigin>()
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun markRead(
        series: SeriesRef,
        chapterIds: Collection<String>,
        origin: ReadOrigin,
    ): Outcome<Int> {
        origins += origin
        gate?.await()
        return inner.markRead(series, chapterIds, origin)
    }

    override suspend fun markUnread(
        series: SeriesRef,
        chapterIds: Collection<String>,
    ): Outcome<Int> {
        gate?.await()
        return inner.markUnread(series, chapterIds)
    }

    override suspend fun markAllUnread(series: Collection<SeriesRef>): Outcome<Int> {
        gate?.await()
        return inner.markAllUnread(series)
    }
}
