package moe.boundless.data.downloads

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.DownloadStatus

/** [DownloadedChapters] over the store's records and the files. */
internal class StoreDownloadedChapters(
    private val store: DownloadStore,
    private val files: DownloadFiles,
    private val dispatchers: DispatcherProvider,
) : DownloadedChapters {
    override suspend fun pagesOf(chapter: ChapterRef): SavedPages? {
        val record = store.record(chapter) ?: return null
        val count = record.pageCount
        if (record.status != DownloadStatus.Completed || count == null || count <= 0) return null
        return try {
            withContext(dispatchers.io) { files.pagePaths(chapter, count) }?.let { SavedPages(it, record.scrambled) }
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            null
        }
    }

    override suspend fun textOf(chapter: ChapterRef): String? {
        val record = store.record(chapter) ?: return null
        if (record.status != DownloadStatus.Completed) return null
        return try {
            withContext(dispatchers.io) { files.readText(chapter) }
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            null
        }
    }

    override suspend fun savedTitle(series: SeriesRef): SavedTitle? = store.savedTitle(series)
}
