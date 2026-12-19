package moe.boundless.feature.reader.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.data.downloads.SavedTitle
import moe.boundless.data.sources.runtime.SourceProgressSink

/**
 * What other slices plug into the reader. Each has a quiet default that `readerFeatureModule` binds, so the reader works
 * without them; a slice replaces one by binding its own after the feature module (Koin lets the last definition win). The
 * session calls them at the moments the Flutter reader did and never waits for a slow one past its own lane.
 */
public interface ReadingPresence {
    /** The reader is showing [session]; Discord Rich Presence on the Mac. Not called in incognito. */
    public suspend fun reading(session: ReadingSession)

    /** The page in view moved within the chapter on show. Optional; a wire with no page line ignores it. */
    public suspend fun page(session: ReadingSession) {}

    /** The reader closed or went to the background. */
    public suspend fun stopped()
}

/** Publishes what is being read to the system so another device can pick it up (Handoff). */
public interface HandoffPublisher {
    /** The reader is showing [session]. Not called in incognito. */
    public suspend fun publish(session: ReadingSession)

    /** The reader closed. */
    public suspend fun clear()
}

/** Where reading progress goes to the account, at most every 45 seconds while the reader moves. */
public interface AccountProgressSink {
    /** The reader is at [fraction] of [chapter]. */
    public suspend fun progress(
        chapter: ChapterRef,
        fraction: Double,
    )

    /** [chapter] was finished. */
    public suspend fun finished(chapter: ChapterRef)
}

/** Where a finished chapter is told to the trackers (AniList, MyAnimeList, Kitsu, MangaBaka). */
public interface TrackerSink {
    /** [chapterNumber] of a title with [totalChapters] chapters was finished. */
    public suspend fun finished(
        series: SeriesRef,
        chapterNumber: Double,
        totalChapters: Int,
    )
}

/** Deletes a downloaded chapter once it is read, when Auto Delete Read Chapters is on. */
public interface AutoDeleteSink {
    /** [chapter] was finished. */
    public suspend fun finished(chapter: ChapterRef)
}

/** Queues the chapters after the one on screen when Download Ahead is on. */
public fun interface DownloadAhead {
    /** [upcoming] are the chapters after the one that came into view, in reading order, of the title [series] named [title]. */
    public suspend fun opened(
        series: SeriesRef,
        title: String,
        coverUrl: String?,
        upcoming: List<SourceChapter>,
    )
}

/** What the Download Chapter button did. */
public enum class DownloadNowResult {
    /** The chapter was queued. */
    Queued,

    /** The chapter is saved on the device already. */
    AlreadySaved,

    /** Nothing answered, so the button does nothing. */
    Unavailable,
}

/** Queues the chapter on screen as a download, for the Download Chapter button. */
public fun interface DownloadNow {
    /** Queues [chapter] of the title [series] named [title]. */
    public suspend fun queue(
        series: SeriesRef,
        title: String,
        coverUrl: String?,
        chapter: SourceChapter,
    ): DownloadNowResult
}

/**
 * The pages of a chapter the device already holds. The Downloads slice answers with the files of a completed download as `file`
 * references; the reader asks before it asks the source (the Flutter `loadChapterPagesForBrowse`). A failure to read the files is
 * a null, never a throw, and the reader then asks the source.
 */
public fun interface DownloadedPages {
    /** The content of [chapter] from a completed download, or null when there is none. */
    public suspend fun contentOf(chapter: ChapterRef): ChapterContent?

    /** The title and chapters the device holds of [series], so a downloaded chapter opens with no connection. Null when none. */
    public suspend fun savedTitle(series: SeriesRef): SavedTitle? = null
}

/** Whether the reader may be open: parental reading hours and the safety lease. A closed gate ends the reader. */
public interface ReadingGate {
    /** True while reading is allowed. */
    public val open: StateFlow<Boolean>
}

internal object NoReadingPresence : ReadingPresence {
    override suspend fun reading(session: ReadingSession) = Unit

    override suspend fun stopped() = Unit
}

internal object NoHandoff : HandoffPublisher {
    override suspend fun publish(session: ReadingSession) = Unit

    override suspend fun clear() = Unit
}

internal object NoAccountProgress : AccountProgressSink {
    override suspend fun progress(
        chapter: ChapterRef,
        fraction: Double,
    ) = Unit

    override suspend fun finished(chapter: ChapterRef) = Unit
}

internal object NoTrackers : TrackerSink {
    override suspend fun finished(
        series: SeriesRef,
        chapterNumber: Double,
        totalChapters: Int,
    ) = Unit
}

internal object NoAutoDelete : AutoDeleteSink {
    override suspend fun finished(chapter: ChapterRef) = Unit
}

internal object NoDownloadAhead : DownloadAhead {
    override suspend fun opened(
        series: SeriesRef,
        title: String,
        coverUrl: String?,
        upcoming: List<SourceChapter>,
    ) = Unit
}

internal object NoDownloadNow : DownloadNow {
    override suspend fun queue(
        series: SeriesRef,
        title: String,
        coverUrl: String?,
        chapter: SourceChapter,
    ): DownloadNowResult = DownloadNowResult.Unavailable
}

internal object NoDownloadedPages : DownloadedPages {
    override suspend fun contentOf(chapter: ChapterRef): ChapterContent? = null
}

internal object AlwaysOpenGate : ReadingGate {
    override val open: StateFlow<Boolean> = MutableStateFlow(true)
}

/** The seams of one reader, resolved once. */
internal class ReaderSeams(
    val presence: ReadingPresence = NoReadingPresence,
    val handoff: HandoffPublisher = NoHandoff,
    val account: AccountProgressSink = NoAccountProgress,
    val source: SourceProgressSink = SourceProgressSink.None,
    val trackers: TrackerSink = NoTrackers,
    val autoDelete: AutoDeleteSink = NoAutoDelete,
    val gate: ReadingGate = AlwaysOpenGate,
    val downloads: DownloadedPages = NoDownloadedPages,
    val ahead: DownloadAhead = NoDownloadAhead,
    val now: DownloadNow = NoDownloadNow,
)
