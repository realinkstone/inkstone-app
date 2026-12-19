package moe.boundless.core.model.downloads

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef

/** A downloaded or downloading chapter's lifecycle (the Flutter `DownloadStatus`). [storedName] is the name a backup uses. */
public enum class DownloadStatus(
    public val storedName: String,
) {
    Queued("queued"),
    Downloading("downloading"),
    Completed("completed"),
    Failed("failed"),

    /** The chapter that was interrupted mid transfer by Pause All, as the queue page shows it. */
    Paused("paused"),
    ;

    public companion object {
        /** The status stored as [name], or [fallback] for a name this build does not know. */
        public fun of(
            name: String?,
            fallback: DownloadStatus,
        ): DownloadStatus = entries.firstOrNull { it.storedName == name } ?: fallback
    }
}

/** What queued a download. Only an automatic one is held back by Wi-Fi Only for Auto-Downloads. */
public enum class DownloadTrigger(
    public val storedName: String,
) {
    /** Every explicit tap: the chapter button, Download All Unread, Download All Missing. */
    Manual("manual"),

    /** The library update sweep and the reader's Download Ahead. */
    Automatic("automatic"),
    ;

    public companion object {
        /** The trigger stored as [name], or [fallback]. */
        public fun of(
            name: String?,
            fallback: DownloadTrigger,
        ): DownloadTrigger = entries.firstOrNull { it.storedName == name } ?: fallback
    }
}

/** Why a chapter is held back. Never stored. */
public enum class DownloadWait {
    Wifi,
    CellularApproval,

    /** A failed chapter waiting for its next automatic retry. */
    Retry,
}

/** The composite key of one chapter's download, derived the same way the Flutter app and its backups do. */
public object DownloadKey {
    /** `sourceId|mangaId|chapterId`. */
    public fun of(
        sourceId: String,
        mangaId: String,
        chapterId: String,
    ): String = "$sourceId|$mangaId|$chapterId"

    /** The key of [chapter]. */
    public fun of(chapter: ChapterRef): String = of(chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId)

    /** `sourceId:mangaId`, the key of a title among the downloads. */
    public fun ofSeries(series: SeriesRef): String = "${series.sourceId}:${series.mangaId}"
}

/**
 * One chapter's download, queued or on disk. The fields are the Flutter `DownloadRecord`'s; [scrambled] is this build's, so the
 * reader knows the saved pages need the descrambler.
 */
public data class DownloadRecord(
    val chapter: ChapterRef,
    val mangaTitle: String,
    val chapterLabel: String,
    val coverUrl: String?,
    val trigger: DownloadTrigger,
    val status: DownloadStatus = DownloadStatus.Queued,
    /** How many pages the chapter has, once its page list is known. */
    val pageCount: Int? = null,
    val downloadedPageCount: Int = 0,
    val byteSize: Long = 0L,
    val errorMessage: String? = null,
    val queuedAtEpochMillis: Long = 0L,
    val completedAtEpochMillis: Long? = null,
    /** The saved pages are the source's obfuscated bytes and are put back in order when they are drawn. */
    val scrambled: Boolean = false,
    /** Transient: why the chapter is waiting, set by the engine and never stored. */
    val wait: DownloadWait? = null,
    /** Why the chapter failed, or null for one that has not failed and for a failure from before kinds were kept. */
    val failureKind: DownloadFailureKind? = null,
    /** The automatic retry that is waiting, or the retries spent before the chapter gave up. 0 when none was made. */
    val attemptCount: Int = 0,
    /** When the waiting automatic retry is due, or null when none is waiting. */
    val nextRetryAtEpochMillis: Long? = null,
) {
    /** The key of this record. */
    val key: String get() = DownloadKey.of(chapter)

    /** How far the transfer is, 0 to 1, or null before the page count is known. */
    val progress: Float? get() = pageCount?.takeIf { it > 0 }?.let { downloadedPageCount.toFloat() / it }

    /** Whether the chapter is on disk and complete. */
    val isCompleted: Boolean get() = status == DownloadStatus.Completed

    /** Whether the chapter failed and its next automatic retry is waiting for [nextRetryAtEpochMillis]. */
    val isWaitingToRetry: Boolean get() = status == DownloadStatus.Failed && nextRetryAtEpochMillis != null

    /** Whether the chapter failed on the network, was tried again by itself until the attempts ran out, and stays failed. */
    val hasGivenUp: Boolean
        get() =
            status == DownloadStatus.Failed &&
                failureKind == DownloadFailureKind.Network &&
                nextRetryAtEpochMillis == null &&
                attemptCount > 0
}
