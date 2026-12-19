package moe.boundless.data.downloads

import moe.boundless.core.model.ChapterRef

/** One chapter to download: what the queue shows for it while it waits. */
public data class DownloadRequest(
    val chapter: ChapterRef,
    val mangaTitle: String,
    val chapterLabel: String,
    val coverUrl: String? = null,
)

/**
 * What the screens that start a download ask for: the series page's chapter buttons, the reader's Download Ahead, the library
 * update sweep. The engine of `feature/downloads` implements it, so these callers never see the engine. Nothing here throws.
 */
public interface DownloadQueue {
    /**
     * Queues [requests] as a reader's own choice (the chapter button, Download All Unread) and starts them unless Download Over
     * Cellular holds them. A chapter already queued, downloading or completed is left alone; a failed one is armed again. A novel
     * chapter saves its text, a comic chapter its pages.
     */
    public suspend fun download(requests: List<DownloadRequest>)

    /**
     * Queues [requests] as background work (Download Ahead, Auto-Download New Chapters). Wi-Fi Only for Auto-Downloads can hold
     * them; [fromLibraryUpdate] narrows them by Auto-Download Scope.
     */
    public suspend fun autoDownload(
        requests: List<DownloadRequest>,
        fromLibraryUpdate: Boolean = false,
    )

    /** Stops [chapter] and removes it and any partial files. */
    public suspend fun cancel(chapter: ChapterRef)

    /** Deletes the downloaded files of [chapters] and their records. */
    public suspend fun delete(chapters: List<ChapterRef>)
}
