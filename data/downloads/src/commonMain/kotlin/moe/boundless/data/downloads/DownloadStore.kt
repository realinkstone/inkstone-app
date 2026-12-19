package moe.boundless.data.downloads

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.DownloadFailure
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus

/** One title's completed downloads, for the Downloaded Titles list. */
public data class DownloadedTitle(
    val series: SeriesRef,
    val title: String,
    val coverUrl: String?,
    val chapters: Int,
    val bytes: Long,
    val lastAtEpochMillis: Long,
)

/**
 * Every chapter download this device knows about (the Flutter `DownloadsStore`). It only holds and persists records: moving bytes
 * and writing files is the engine's, which is the one caller of the writes below. Nothing here throws: a failed read is the empty
 * answer and a failed write is logged and skipped, so a full disk never ends a screen.
 */
public interface DownloadStore {
    // Reads

    /** Queued, downloading and paused chapters in processing order, then the failed ones, for the Download Queue page. */
    public fun observeQueue(): Flow<List<DownloadRecord>>

    /** Every record of [series], in chapter id order. */
    public fun observeSeries(series: SeriesRef): Flow<List<DownloadRecord>>

    /** How many chapters of each title are completed, for the Library badge. Titles with none are absent. */
    public fun observeCompletedCounts(): Flow<Map<SeriesRef, Int>>

    /** The titles with completed chapters, newest first. */
    public fun observeTitles(): Flow<List<DownloadedTitle>>

    /** The bytes of every completed chapter. */
    public fun observeTotalBytes(): Flow<Long>

    /** Whether Pause All is on. */
    public fun observePaused(): Flow<Boolean>

    /** The record of [chapter], or null. */
    public suspend fun record(chapter: ChapterRef): DownloadRecord?

    /** The queued, downloading and paused chapters in processing order. */
    public suspend fun queue(): List<DownloadRecord>

    /** The failed chapters. */
    public suspend fun failed(): List<DownloadRecord>

    /** The completed chapters. */
    public suspend fun completed(): List<DownloadRecord>

    /** Every record, for a backup. */
    public suspend fun all(): List<DownloadRecord>

    /** Whether the reader ever downloaded a chapter of [series], even if all are deleted now. */
    public suspend fun hasEverDownloaded(series: SeriesRef): Boolean

    /** Every title ever downloaded from. */
    public suspend fun everDownloaded(): Set<SeriesRef>

    /** Whether Pause All is on now. */
    public suspend fun isPaused(): Boolean

    // Writes

    /**
     * Queues [record] at the back. A chapter that is queued, downloading, paused or completed is left alone; a failed one is
     * armed again by a manual [record] and left failed by an automatic one. Returns whether the queue changed.
     */
    public suspend fun enqueue(record: DownloadRecord): Boolean

    /** Queues, in one write, every one of [records] not tracked in any state yet, in order. Returns how many were queued. */
    public suspend fun enqueueMissing(records: List<DownloadRecord>): Int

    /** Sets the status (and the error text) of [chapter]. Does nothing for a chapter that is gone. */
    public suspend fun setStatus(
        chapter: ChapterRef,
        status: DownloadStatus,
        error: String? = null,
    )

    /** Records the page count and whether the pages are scrambled once the page list is known. */
    public suspend fun setPages(
        chapter: ChapterRef,
        pageCount: Int,
        scrambled: Boolean,
    )

    /** Records how many pages are on disk. */
    public suspend fun setProgress(
        chapter: ChapterRef,
        downloadedPages: Int,
    )

    /** Marks [chapter] completed with [bytes] on disk at [atEpochMillis] and takes it out of the queue. */
    public suspend fun complete(
        chapter: ChapterRef,
        bytes: Long,
        atEpochMillis: Long,
    )

    /**
     * Marks [chapter] failed with [message] and [bytes] on disk and takes it out of the queue. [failure] is why, and the automatic retry
     * that waits for it, kept with the failure; null is a failure with no kind, which only a tap on Retry tries again.
     */
    public suspend fun fail(
        chapter: ChapterRef,
        message: String,
        bytes: Long = 0L,
        failure: DownloadFailure? = null,
    )

    /** Arms [chapter] again at the back of the queue on the reader's word; its automatic retries start over. Returns whether it failed. */
    public suspend fun requeue(chapter: ChapterRef): Boolean

    /**
     * Arms [chapter] again at the back of the queue because its automatic retry came due. The retries it has spent stay counted and the
     * due time is cleared. Returns whether it was failed.
     */
    public suspend fun requeueForRetry(chapter: ChapterRef): Boolean

    /** Takes the automatic retry state off failed [chapter], which then reads as a plain failure. Does nothing for any other chapter. */
    public suspend fun forgetRetry(chapter: ChapterRef)

    /** Sets the processing order to [orderedKeys] (the record keys) when they are exactly the queue; otherwise nothing. */
    public suspend fun reorder(orderedKeys: List<String>)

    /** Turns Pause All on or off. */
    public suspend fun setPaused(paused: Boolean)

    /** Demotes chapters left downloading or paused by a killed process back to queued. */
    public suspend fun repairAfterLaunch()

    /** Removes the record of [chapter]. */
    public suspend fun remove(chapter: ChapterRef)

    /** Removes every record of [series]. */
    public suspend fun removeSeries(series: SeriesRef)

    /** Removes every record and the memory of titles ever downloaded from. */
    public suspend fun clear()

    /** Adds the records whose keys are not tracked yet, for a restore. Never touches the queue. Returns how many were added. */
    public suspend fun adopt(records: List<DownloadRecord>): Int
}
