package moe.boundless.feature.reader.platform

import kotlinx.coroutines.flow.first
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.preferences.DownloadPreferences
import moe.boundless.data.downloads.DownloadQueue
import moe.boundless.data.downloads.DownloadRequest
import moe.boundless.data.downloads.DownloadedChapters
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.tracking.TrackingService

/** The prefix of a page that is a file on this device: `file://` and then the absolute path, not URL encoded. */
internal const val FILE_PAGE_PREFIX = "file://"

/** The reader's [DownloadedPages] over the saved chapters: each page is a `file://` reference the platform loaders read. */
internal class DownloadedPagesFromStore(
    private val chapters: DownloadedChapters,
) : DownloadedPages {
    override suspend fun contentOf(chapter: ChapterRef): ChapterContent? {
        chapters.pagesOf(chapter)?.let { saved ->
            return ChapterContent(
                pages = saved.paths.map { FILE_PAGE_PREFIX + it },
                headers = null,
                text = null,
                scrambled = saved.scrambled,
            )
        }
        return chapters.textOf(chapter)?.let { ChapterContent(pages = emptyList(), headers = null, text = it) }
    }

    override suspend fun savedTitle(series: SeriesRef) = chapters.savedTitle(series)
}

/** Auto Delete Read Chapters: a finished chapter's download is removed. */
internal class AutoDeleteDownloads(
    private val queue: DownloadQueue,
) : AutoDeleteSink {
    override suspend fun finished(chapter: ChapterRef) {
        queue.delete(listOf(chapter))
    }
}

/** Download Ahead: the next chapters of the title queue as background downloads. */
internal class DownloadAheadQueue(
    private val queue: DownloadQueue,
    private val preferences: DownloadPreferences,
) : DownloadAhead {
    override suspend fun opened(
        series: SeriesRef,
        title: String,
        coverUrl: String?,
        upcoming: List<SourceChapter>,
    ) {
        val count = preferences.settings.first().downloadAhead
        if (count <= 0) return
        val requests = upcoming.take(count).map { chapter -> requestOf(series, title, coverUrl, chapter) }
        if (requests.isNotEmpty()) queue.autoDownload(requests)
    }
}

/** The Download Chapter button: the chapter on screen queues as a download, unless it is saved already. */
internal class DownloadNowQueue(
    private val queue: DownloadQueue,
    private val chapters: DownloadedChapters,
) : DownloadNow {
    override suspend fun queue(
        series: SeriesRef,
        title: String,
        coverUrl: String?,
        chapter: SourceChapter,
    ): DownloadNowResult {
        val ref = ChapterRef(series, chapter.id)
        if (chapters.pagesOf(ref) != null || chapters.textOf(ref) != null) return DownloadNowResult.AlreadySaved
        queue.download(listOf(requestOf(series, title, coverUrl, chapter)))
        return DownloadNowResult.Queued
    }
}

private fun requestOf(
    series: SeriesRef,
    title: String,
    coverUrl: String?,
    chapter: SourceChapter,
): DownloadRequest =
    DownloadRequest(
        ChapterRef(series, chapter.id),
        title,
        chapter.name.ifBlank {
            "Chapter ${chapter.number.toString().removeSuffix(".0")}"
        },
        coverUrl,
    )

/**
 * A finished chapter moves every tracker the title is linked to forward (never backward). The chapters a source lists are only the
 * title's total once it has finished publishing, so the count goes along, and the last one completes the tracker entry, only then;
 * catching up on a running series leaves it Reading. The push runs on the tracking service's own scope: the reader moves on to the
 * next chapter at once, where it waited on every linked tracker's requests before.
 */
internal class TrackingProgress(
    private val tracking: TrackingService,
    private val library: LibraryPages? = null,
) : TrackerSink {
    override suspend fun finished(
        series: SeriesRef,
        chapterNumber: Double,
        totalChapters: Int,
    ) {
        val status = (library?.rows(listOf(series)) as? Outcome.Success)?.value?.firstOrNull()?.sourceStatus
        tracking.chapterFinishedLater(series, chapterNumber, total(totalChapters, status))
    }

    companion object {
        /** The total that goes with a finished chapter: the chapters the source lists, and only once it says publishing ended. */
        fun total(
            listed: Int,
            status: MangaStatus?,
        ): Int? = listed.takeIf { it > 0 && status == MangaStatus.Completed }
    }
}
